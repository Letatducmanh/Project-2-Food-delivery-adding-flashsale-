package vn.giaodoan.order.order;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import vn.giaodoan.order.cart.CartStoreUnavailableException;
import vn.giaodoan.order.config.OrderProperties;

/**
 * Mã đơn hiển thị {@code DH} + {@code yyMMdd} + 4 số (research.md D86). Ngày lấy theo múi giờ
 * {@code app.order.code-zone} (mặc định giờ Việt Nam); bộ đếm là khóa Redis {@code order:code-seq:{yyMMdd}}: {@code INCR}
 * rồi {@code EXPIRE ... NX} 172 800 giây (đặt hạn một lần, khoảng 48 giờ), trong một script nên nguyên tử. Lấy mã trước
 * giao dịch ghi đơn; mã trùng (bộ đếm bị đặt lùi) do {@code uq_orders_code} chặn và lớp gọi thử lại.
 */
@Component
public class OrderCodeGenerator {

    static final long MAX_PER_DAY = 9999;
    static final long KEY_TTL_SECONDS = 172_800;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyMMdd");
    private static final RedisScript<Long> NEXT = new DefaultRedisScript<>("""
            local value = redis.call('INCR', KEYS[1])
            redis.call('EXPIRE', KEYS[1], ARGV[1], 'NX')
            return value
            """, Long.class);

    private final StringRedisTemplate redis;
    private final Clock clock;
    private final OrderProperties properties;

    OrderCodeGenerator(StringRedisTemplate redis, Clock clock, OrderProperties properties) {
        this.redis = redis;
        this.clock = clock;
        this.properties = properties;
    }

    /**
     * Mã kế tiếp của ngày hiện tại.
     *
     * @throws OrderCodeExhaustedException đã quá {@value #MAX_PER_DAY} mã trong ngày
     * @throws CartStoreUnavailableException Redis lỗi
     */
    public String next() {
        String day = LocalDate.ofInstant(clock.instant(), properties.codeZone()).format(DAY);
        Long value;
        try {
            value = redis.execute(NEXT, List.of("order:code-seq:" + day), Long.toString(KEY_TTL_SECONDS));
        } catch (DataAccessException ex) {
            throw new CartStoreUnavailableException();
        }
        if (value == null || value > MAX_PER_DAY) {
            throw new OrderCodeExhaustedException();
        }
        return "DH" + day + String.format("%04d", value);
    }
}
