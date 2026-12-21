package vn.giaodoan.flashsale.redis;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * Đọc số suất còn lại của đường công khai (research.md D200): MỘT lệnh {@code MGET} cho mọi {@code fs:stock:{itemId}}. Hạn chờ
 * là {@code spring.data.redis.timeout} (500 ms). Lỗi Redis hay quá hạn không ném ra: trả "không khả dụng" để đường công khai
 * vẫn trả {@code 200} (FR-308). Chỉ ĐỌC, không bao giờ ghi.
 */
@Component
public class FlashSaleRedisReader {

    private static final Logger log = LoggerFactory.getLogger(FlashSaleRedisReader.class);

    private final StringRedisTemplate redis;

    public FlashSaleRedisReader(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /**
     * Giá trị thô của {@code fs:stock} theo mã đăng ký; giá trị {@code null} nghĩa là khóa không tồn tại (món chưa nạp hoặc bị
     * bỏ qua lúc nạp). {@link Optional#empty()} khi Redis lỗi hoặc quá hạn chờ.
     */
    public Optional<Map<Long, String>> readStocks(List<Long> itemIds) {
        Map<Long, String> values = new HashMap<>();
        if (itemIds.isEmpty()) {
            return Optional.of(values);
        }
        try {
            List<String> raw = redis.opsForValue().multiGet(itemIds.stream().map(FlashSaleKeys::stock).toList());
            if (raw == null || raw.size() != itemIds.size()) {
                log.warn("Đường công khai: MGET fs:stock trả về số giá trị không khớp, coi như Redis không khả dụng");
                return Optional.empty();
            }
            for (int i = 0; i < itemIds.size(); i++) {
                values.put(itemIds.get(i), raw.get(i));
            }
            return Optional.of(values);
        } catch (DataAccessException ex) {
            // Chỉ tên lớp ngoại lệ: thông điệp của thư viện có thể chứa địa chỉ nội bộ
            log.warn("Đường công khai: không đọc được Redis ({}); phiên ACTIVE trả itemsAvailable=false",
                    ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
