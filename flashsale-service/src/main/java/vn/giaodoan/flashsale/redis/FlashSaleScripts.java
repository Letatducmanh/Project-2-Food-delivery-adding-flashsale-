package vn.giaodoan.flashsale.redis;

import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Script Lua của flashsale-service: hai script nạp suất (research.md D195, contracts/redis-keys.md mục 3) và hai script của
 * đường mua ({@code RESERVE}, {@code ROLLBACK}; tính năng 014). Mỗi script là MỘT lần gọi nguyên tử: không có
 * khoảng hở giữa kiểm và ghi, kể cả khi hai bản service chạy cùng lúc. Script nạp chỉ tạo khóa CHƯA có; KHÔNG BAO GIỜ ghi
 * vào khóa đã có (đặc biệt {@code fs:stock}, kể cả khi giá trị là {@code "0"}). Hạn sống là thời điểm tuyệt đối ({@code PEXPIREAT}) nên
 * nạp lặp không trôi hạn.
 */
public final class FlashSaleScripts {

    private FlashSaleScripts() {
    }

    /**
     * {@code KEYS[1]} = {@code fs:session:{id}}; {@code ARGV[1]} = hạn tuyệt đối (mili giây epoch); {@code ARGV[2..]} = các cặp
     * trường, giá trị của hash. Trả {@code 1} nếu vừa tạo, {@code 0} nếu khóa đã có (không ghi gì).
     */
    private static final String LOAD_SESSION_LUA = """
            if redis.call('EXISTS', KEYS[1]) == 1 then
              return 0
            end
            redis.call('HSET', KEYS[1], unpack(ARGV, 2))
            redis.call('PEXPIREAT', KEYS[1], ARGV[1])
            return 1
            """;

    /**
     * {@code KEYS[1]} = {@code fs:item:{id}}, {@code KEYS[2]} = {@code fs:stock:{id}}; {@code ARGV[1]} = hạn tuyệt đối,
     * {@code ARGV[2]} = số suất ban đầu, {@code ARGV[3..]} = các cặp trường, giá trị của hash. Kiểm TỪNG khóa riêng, chỉ tạo
     * khóa chưa có. Trả {@code 0} (đã đủ, không ghi), {@code 1} (chỉ tạo hash: thiếu hash), {@code 2} (chỉ tạo stock: thiếu
     * stock), {@code 3} (tạo cả hai). {@code 1} hoặc {@code 2} là nạp dở dang đã được vá.
     */
    private static final String LOAD_ITEM_LUA = """
            local made = 0
            if redis.call('EXISTS', KEYS[1]) == 0 then
              redis.call('HSET', KEYS[1], unpack(ARGV, 3))
              redis.call('PEXPIREAT', KEYS[1], ARGV[1])
              made = made + 1
            end
            if redis.call('EXISTS', KEYS[2]) == 0 then
              redis.call('SET', KEYS[2], ARGV[2])
              redis.call('PEXPIREAT', KEYS[2], ARGV[1])
              made = made + 2
            end
            return made
            """;

    public static final RedisScript<Long> LOAD_SESSION = new DefaultRedisScript<>(LOAD_SESSION_LUA, Long.class);

    public static final RedisScript<Long> LOAD_ITEM = new DefaultRedisScript<>(LOAD_ITEM_LUA, Long.class);

    /**
     * Giữ suất (tính năng 014; contracts/redis-scripts.md mục 2, research.md D207, D208). {@code KEYS[1]} =
     * {@code fs:item:{id}}, {@code KEYS[2]} = {@code fs:stock:{id}}, {@code KEYS[3]} = {@code fs:buyers:{id}};
     * {@code ARGV[1]} = số lượng {@code q}, {@code ARGV[2]} = mã khách, {@code ARGV[3]} = giờ hiện tại (mili giây epoch, do
     * ứng dụng truyền), {@code ARGV[4]} = {@code key-ttl-after-end} đổi ra mili giây (một khoảng, không phải mốc).
     * {@code fs:session:{sessionId}} dựng trong script (Redis một nút). Trả theo thứ tự kiểm: {@code 1} thiếu khóa hoặc
     * trường, {@code 2} chưa mở, {@code 3} đã hết giờ, {@code 4} không còn {@code APPROVED}, {@code 5} vượt hạn mức,
     * {@code 6} khách đã mua, {@code 7} không đủ suất, {@code 0} đã giữ. Mọi mã khác {@code 0} không ghi gì; không bao giờ
     * tạo {@code fs:item}, {@code fs:stock}, {@code fs:session}.
     */
    private static final String RESERVE_LUA = """
            local item = redis.call('HMGET', KEYS[1], 'sessionId', 'maxPerCustomer', 'status')
            local sessionId, maxPerCustomer, status = item[1], tonumber(item[2] or ''), item[3]
            if not sessionId or not maxPerCustomer or not status then return 1 end
            local raw = redis.call('GET', KEYS[2])
            if not raw or not string.match(raw, '^%-?%d+$') then return 1 end
            local window = redis.call('HMGET', 'fs:session:' .. sessionId, 'startAt', 'endAt')
            local startAt, endAt = tonumber(window[1] or ''), tonumber(window[2] or '')
            if not startAt or not endAt then return 1 end
            local quantity, now = tonumber(ARGV[1]), tonumber(ARGV[3])
            if now < startAt then return 2 end
            if now >= endAt then return 3 end
            if status ~= 'APPROVED' then return 4 end
            if quantity > maxPerCustomer then return 5 end
            if redis.call('SISMEMBER', KEYS[3], ARGV[2]) == 1 then return 6 end
            if tonumber(raw) < quantity then return 7 end
            redis.call('DECRBY', KEYS[2], quantity)
            redis.call('SADD', KEYS[3], ARGV[2])
            local expireAt = redis.call('PEXPIRETIME', KEYS[2])
            if expireAt <= 0 then expireAt = endAt + tonumber(ARGV[4]) end
            redis.call('PEXPIREAT', KEYS[3], expireAt)
            return 0
            """;

    /**
     * Trả suất vừa giữ (FR-116, research.md D210, D212; contracts/redis-scripts.md mục 3). {@code KEYS[1]} =
     * {@code fs:stock:{id}}, {@code KEYS[2]} = {@code fs:buyers:{id}}; {@code ARGV[1]} = số lượng cần cộng lại,
     * {@code ARGV[2]} = mã khách. Khách không còn trong tập thì không cộng ({@code 0}); {@code fs:stock} đã mất thì không tạo
     * lại ({@code 2}); ngược lại cộng ({@code 1}). Chạy hai lần chỉ cộng một lần.
     */
    private static final String ROLLBACK_LUA = """
            if redis.call('SREM', KEYS[2], ARGV[2]) == 0 then return 0 end
            if redis.call('EXISTS', KEYS[1]) == 0 then return 2 end
            redis.call('INCRBY', KEYS[1], ARGV[1])
            return 1
            """;

    public static final RedisScript<Long> RESERVE = new DefaultRedisScript<>(RESERVE_LUA, Long.class);

    public static final RedisScript<Long> ROLLBACK = new DefaultRedisScript<>(ROLLBACK_LUA, Long.class);
}
