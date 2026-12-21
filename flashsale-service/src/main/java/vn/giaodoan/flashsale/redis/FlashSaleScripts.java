package vn.giaodoan.flashsale.redis;

import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Hai script Lua nạp suất (research.md D195, contracts/redis-keys.md mục 3). Mỗi script là MỘT lần gọi nguyên tử: không có
 * khoảng hở giữa kiểm và ghi, kể cả khi hai bản service nạp cùng lúc. Chỉ tạo khóa CHƯA có; KHÔNG BAO GIỜ ghi vào khóa đã có
 * (đặc biệt {@code fs:stock}, kể cả khi giá trị là {@code "0"}). Hạn sống là thời điểm tuyệt đối ({@code PEXPIREAT}) nên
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
}
