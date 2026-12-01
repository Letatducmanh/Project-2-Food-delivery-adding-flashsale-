package vn.giaodoan.restaurant.publicview;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.giaodoan.restaurant.restaurant.CuisineView;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;

/**
 * Đọc quán cho đường công khai bằng SQL (specs/006-khach-xem-quan/data-model.md mục 5.1; research.md D49). Chỉ đọc các
 * cột khách được thấy.
 */
@Repository
class PublicRestaurantQuery {

    private static final String FROM_VISIBLE = " FROM restaurants r WHERE " + PublicSql.RESTAURANT_VISIBLE;

    private static final String COUNT = "SELECT count(*)" + FROM_VISIBLE;

    private static final String PAGE =
            "SELECT r.id, r.name, r.rating_avg, r.rating_count, r.delivery_fee, r.operating_status" + FROM_VISIBLE
                    + " ORDER BY " + PublicSql.OPEN_FIRST + ", r.rating_avg DESC, r.rating_count DESC, r.id"
                    + " LIMIT :size OFFSET :offset";

    private final NamedParameterJdbcTemplate jdbc;

    PublicRestaurantQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Một trang quán và tổng số quán khớp. */
    record Slice(List<PublicRestaurantItem> items, long totalElements) {
    }

    private record Row(long id, String name, BigDecimal ratingAvg, int ratingCount, long deliveryFee,
            OperatingStatus operatingStatus) {
    }

    /**
     * Danh sách quán theo thứ tự mặc định (FR-007). Ba câu lệnh với trang có dữ liệu (đếm, lấy trang, loại hình của cả
     * trang), hai câu với trang rỗng.
     */
    Slice list(PublicSearchParams params) {
        MapSqlParameterSource values = new MapSqlParameterSource()
                .addValue("size", params.size())
                .addValue("offset", params.offset());
        long total = jdbc.queryForObject(COUNT, values, Long.class);
        List<Row> rows = jdbc.query(PAGE, values, (row, number) -> new Row(row.getLong("id"), row.getString("name"),
                row.getBigDecimal("rating_avg"), row.getInt("rating_count"), row.getLong("delivery_fee"),
                OperatingStatus.valueOf(row.getString("operating_status"))));
        Map<Long, List<CuisineView>> cuisines = PublicSql.cuisinesOf(jdbc, rows.stream().map(Row::id).toList());
        List<PublicRestaurantItem> items = rows.stream()
                .map(row -> new PublicRestaurantItem(row.id(), row.name(),
                        cuisines.getOrDefault(row.id(), List.of()), row.ratingAvg(), row.ratingCount(),
                        row.deliveryFee(), row.operatingStatus()))
                .toList();
        return new Slice(items, total);
    }
}
