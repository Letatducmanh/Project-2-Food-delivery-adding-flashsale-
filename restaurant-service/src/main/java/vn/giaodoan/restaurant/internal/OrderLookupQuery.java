package vn.giaodoan.restaurant.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đọc món và quán cho order-service (tính năng 008, research.md D83): MỘT câu lệnh {@code dishes} nối {@code restaurants},
 * đọc thẳng database trong giao dịch chỉ đọc, KHÔNG dùng đệm Redis của 006 (giá và trạng thái phải mới nhất lúc đặt hàng).
 * Món xóa mềm vẫn được trả; món không tồn tại thì vắng mặt.
 */
@Repository
public class OrderLookupQuery {

    private static final String SQL = "SELECT d.id, d.restaurant_id, d.name, d.price, d.approval_status,"
            + " d.deleted_at IS NOT NULL AS deleted, d.is_available,"
            + " (d.image_url IS NOT NULL AND d.image_url <> '') AS has_image,"
            + " r.name AS restaurant_name, r.owner_id, r.approval_status AS restaurant_approval_status,"
            + " r.operating_status, r.delivery_fee"
            + " FROM dishes d JOIN restaurants r ON r.id = d.restaurant_id"
            + " WHERE d.id IN (:ids)"
            + " ORDER BY d.id";

    private final NamedParameterJdbcTemplate jdbc;

    OrderLookupQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Món có mã trong {@code dishIds} (đã gộp trùng, 1–31 mã) và các quán của chúng, mỗi quán một lần. */
    @Transactional(readOnly = true)
    public OrderLookupResponse find(Collection<Long> dishIds) {
        List<OrderLookupResponse.DishItem> dishes = new ArrayList<>();
        Map<Long, OrderLookupResponse.RestaurantItem> restaurants = new LinkedHashMap<>();
        jdbc.query(SQL, new MapSqlParameterSource("ids", dishIds), row -> {
            long restaurantId = row.getLong("restaurant_id");
            dishes.add(new OrderLookupResponse.DishItem(row.getLong("id"), restaurantId, row.getString("name"),
                    row.getLong("price"), row.getString("approval_status"), row.getBoolean("deleted"),
                    row.getBoolean("is_available"), row.getBoolean("has_image")));
            if (!restaurants.containsKey(restaurantId)) {
                restaurants.put(restaurantId, new OrderLookupResponse.RestaurantItem(restaurantId,
                        row.getString("restaurant_name"), row.getLong("owner_id"),
                        row.getString("restaurant_approval_status"), row.getString("operating_status"),
                        row.getLong("delivery_fee")));
            }
        });
        return new OrderLookupResponse(List.copyOf(dishes), List.copyOf(restaurants.values()));
    }
}
