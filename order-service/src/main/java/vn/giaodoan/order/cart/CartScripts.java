package vn.giaodoan.order.cart;

import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Script Lua của giỏ hàng (research.md D92). Mỗi script chạy nguyên tử trên HASH {@code KEYS[1] = cart:{customerId}}:
 * trường {@code restaurant} = mã quán, mỗi dòng một trường {@code {dishId}|{ghi chú}} = số lượng. Script kiểm luật rồi
 * đặt lại hạn giỏ ({@code EXPIRE}); kết quả là một chuỗi trạng thái:
 * {@code OK}, {@code CONFLICT:<mã quán hiện tại>}, {@code QUANTITY_EXCEEDED}, {@code FULL}, {@code LINE_NOT_FOUND}.
 * Xóa dòng cuối thì xóa cả khóa (giỏ trống không còn quán).
 */
final class CartScripts {

    static final String OK = "OK";
    static final String CONFLICT_PREFIX = "CONFLICT:";
    static final String QUANTITY_EXCEEDED = "QUANTITY_EXCEEDED";
    static final String FULL = "FULL";
    static final String LINE_NOT_FOUND = "LINE_NOT_FOUND";

    /**
     * Thêm món. ARGV: mã quán, trường của dòng, số lượng, thay giỏ ({@code 1}/{@code 0}), số dòng tối đa, số lượng tối
     * đa, hạn giỏ (giây). Quán khác: thay giỏ thì xóa giỏ cũ rồi thêm, không thì {@code CONFLICT}. Dòng sẵn có: cộng số
     * lượng. Dòng mới: kiểm số dòng.
     */
    static final RedisScript<String> ADD = new DefaultRedisScript<>("""
            local key = KEYS[1]
            local current = redis.call('HGET', key, 'restaurant')
            if current and current ~= ARGV[1] then
              if ARGV[4] == '1' then
                redis.call('DEL', key)
              else
                return 'CONFLICT:' .. current
              end
            end
            local existing = redis.call('HGET', key, ARGV[2])
            if existing then
              local total = tonumber(existing) + tonumber(ARGV[3])
              if total > tonumber(ARGV[6]) then
                return 'QUANTITY_EXCEEDED'
              end
              redis.call('HSET', key, ARGV[2], total)
            else
              local lines = redis.call('HLEN', key)
              if redis.call('HEXISTS', key, 'restaurant') == 1 then
                lines = lines - 1
              end
              if lines >= tonumber(ARGV[5]) then
                return 'FULL'
              end
              redis.call('HSET', key, ARGV[2], ARGV[3], 'restaurant', ARGV[1])
            end
            redis.call('EXPIRE', key, ARGV[7])
            return 'OK'
            """, String.class);

    /**
     * Đổi số lượng và/hoặc ghi chú của một dòng. ARGV: trường hiện tại, có đổi số lượng ({@code 1}/{@code 0}), số lượng
     * mới, có đổi ghi chú ({@code 1}/{@code 0}), trường mới, số lượng tối đa, hạn giỏ (giây). Trường mới trùng một dòng
     * khác (cùng món, vì trường có mã món) thì gộp hai dòng.
     */
    static final RedisScript<String> UPDATE = new DefaultRedisScript<>("""
            local key = KEYS[1]
            local current = redis.call('HGET', key, ARGV[1])
            if not current then
              return 'LINE_NOT_FOUND'
            end
            local quantity = tonumber(current)
            if ARGV[2] == '1' then
              quantity = tonumber(ARGV[3])
            end
            local target = ARGV[1]
            if ARGV[4] == '1' then
              target = ARGV[5]
            end
            if target ~= ARGV[1] then
              local other = redis.call('HGET', key, target)
              if other then
                quantity = tonumber(other) + quantity
                if quantity > tonumber(ARGV[6]) then
                  return 'QUANTITY_EXCEEDED'
                end
              end
              redis.call('HDEL', key, ARGV[1])
            end
            redis.call('HSET', key, target, quantity)
            redis.call('EXPIRE', key, ARGV[7])
            return 'OK'
            """, String.class);

    /** Xóa một dòng. ARGV: trường của dòng, hạn giỏ (giây). Không còn dòng nào thì xóa cả khóa. */
    static final RedisScript<String> REMOVE_LINE = new DefaultRedisScript<>("""
            local key = KEYS[1]
            if redis.call('HDEL', key, ARGV[1]) == 0 then
              return 'LINE_NOT_FOUND'
            end
            if redis.call('HLEN', key) <= 1 then
              redis.call('DEL', key)
              return 'OK'
            end
            redis.call('EXPIRE', key, ARGV[2])
            return 'OK'
            """, String.class);

    /**
     * Loại nhiều dòng (khi đặt hàng gặp món không còn bán). ARGV: hạn giỏ (giây), rồi các trường cần xóa; trường không có
     * thì bỏ qua. Không còn dòng nào thì xóa cả khóa.
     */
    static final RedisScript<String> REMOVE_LINES = new DefaultRedisScript<>("""
            local key = KEYS[1]
            if redis.call('EXISTS', key) == 0 then
              return 'OK'
            end
            for i = 2, #ARGV do
              redis.call('HDEL', key, ARGV[i])
            end
            if redis.call('HLEN', key) <= 1 then
              redis.call('DEL', key)
              return 'OK'
            end
            redis.call('EXPIRE', key, ARGV[1])
            return 'OK'
            """, String.class);

    private CartScripts() {
    }
}
