package vn.giaodoan.restaurant.publicview;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.giaodoan.restaurant.restaurant.CuisineView;

/**
 * Mảnh SQL dùng chung của đường đọc công khai (data-model.md mục 5; research.md D49). Điều kiện hiển thị viết
 * <b>hằng</b> trong SQL (không truyền tham số) để chỉ mục có điều kiện được dùng. Bí danh: {@code r} là
 * {@code restaurants}, {@code d} là {@code dishes}.
 */
final class PublicSql {

    /** Quán khách được thấy (FR-002). */
    static final String RESTAURANT_VISIBLE = "r.approval_status = 'APPROVED'";

    /** Món khách được thấy (FR-003). */
    static final String DISH_VISIBLE = "d.approval_status = 'APPROVED' AND d.deleted_at IS NULL";

    /** Khóa sắp xếp: quán đang mở đứng trước quán tạm ngưng (FR-007). */
    static final String OPEN_FIRST = "CASE WHEN r.operating_status = 'OPEN' THEN 0 ELSE 1 END";

    private static final String CUISINES_OF_RESTAURANTS = """
            SELECT rc.restaurant_id, ct.id, ct.name, ct.slug, ct.icon, rc.position
            FROM restaurant_cuisines rc JOIN cuisine_types ct ON ct.id = rc.cuisine_type_id
            WHERE rc.restaurant_id IN (:ids)
            ORDER BY rc.restaurant_id, rc.position
            """;

    private PublicSql() {
    }

    /**
     * Loại hình của nhiều quán bằng <b>một</b> câu lệnh (không N+1), mỗi danh sách theo {@code position}. Quán không có
     * loại hình thì vắng trong bản đồ.
     */
    static Map<Long, List<CuisineView>> cuisinesOf(NamedParameterJdbcTemplate jdbc, Collection<Long> restaurantIds) {
        Map<Long, List<CuisineView>> result = new LinkedHashMap<>();
        if (restaurantIds.isEmpty()) {
            return result;
        }
        jdbc.query(CUISINES_OF_RESTAURANTS, new MapSqlParameterSource("ids", restaurantIds), row -> {
            result.computeIfAbsent(row.getLong("restaurant_id"), id -> new ArrayList<>())
                    .add(new CuisineView(row.getShort("id"), row.getString("name"), row.getString("slug"),
                            row.getString("icon"), row.getShort("position")));
        });
        return result;
    }
}
