package vn.giaodoan.restaurant.cache;

import org.springframework.data.redis.core.script.RedisScript;

/**
 * Hai script Lua của đệm đường đọc công khai (data-model.md mục 3.1; spec FR-022a). Redis chạy mỗi script như một thao
 * tác nguyên tử.
 */
final class CacheScripts {

    /**
     * Làm mất hiệu lực. {@code KEYS = [gen, detail, menu]}: tăng số thế hệ <b>trước</b>, rồi xóa các khóa dữ liệu.
     * Trả 1.
     */
    static final RedisScript<Long> INVALIDATE = RedisScript.of("""
            redis.call('INCR', KEYS[1])
            for i = 2, #KEYS do redis.call('DEL', KEYS[i]) end
            return 1
            """, Long.class);

    /**
     * Nạp có điều kiện. {@code KEYS = [gen, data]}, {@code ARGV = [genĐãĐọc, giáTrị, ttlMili]}: chỉ ghi khi số thế hệ
     * (vắng là {@code 0}) vẫn bằng giá trị đã đọc trước khi đọc database. Trả 1 khi ghi, 0 khi bị từ chối.
     */
    static final RedisScript<Long> POPULATE = RedisScript.of("""
            if (redis.call('GET', KEYS[1]) or '0') == ARGV[1] then
              redis.call('SET', KEYS[2], ARGV[2], 'PX', ARGV[3])
              return 1
            end
            return 0
            """, Long.class);

    private CacheScripts() {
    }
}
