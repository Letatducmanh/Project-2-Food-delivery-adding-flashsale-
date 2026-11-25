package vn.giaodoan.restaurant.support;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Ảnh chụp toàn bộ nội dung các bảng nghiệp vụ ({@code restaurants}, {@code restaurant_cuisines},
 * {@code restaurant_documents}, {@code outbox_events}), mỗi dòng là một bản đồ cột → giá trị. So hai ảnh chụp bằng nhau
 * nghĩa là "không đổi dữ liệu nào" (kể cả {@code updated_at} và {@code version}), dùng cho các ca bị từ chối.
 */
public final class TableDump {

    private TableDump() {
    }

    public static Map<String, List<Map<String, Object>>> take(JdbcTemplate jdbc) {
        Map<String, List<Map<String, Object>>> dump = new LinkedHashMap<>();
        dump.put("restaurants", jdbc.queryForList("SELECT * FROM restaurants ORDER BY id"));
        dump.put("restaurant_cuisines",
                jdbc.queryForList("SELECT * FROM restaurant_cuisines ORDER BY restaurant_id, position"));
        dump.put("restaurant_documents", jdbc.queryForList("SELECT * FROM restaurant_documents ORDER BY id"));
        dump.put("outbox_events", jdbc.queryForList("SELECT * FROM outbox_events ORDER BY created_at, id"));
        return dump;
    }
}
