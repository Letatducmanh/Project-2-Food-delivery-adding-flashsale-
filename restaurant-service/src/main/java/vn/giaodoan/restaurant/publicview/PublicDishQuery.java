package vn.giaodoan.restaurant.publicview;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;

/**
 * Tìm món cho đường công khai bằng SQL (specs/006-khach-xem-quan/data-model.md mục 5.2; research.md D49, D50). Món chỉ
 * hiện khi đã duyệt, chưa xóa mềm và quán đã duyệt; món hết vẫn hiện. Một lượt gọi chạy đúng ba câu lệnh (chuẩn hóa từ
 * khóa, đếm, lấy trang), không đổi theo số kết quả.
 */
@Repository
class PublicDishQuery {

    private static final String FROM_VISIBLE = " FROM dishes d JOIN restaurants r ON r.id = d.restaurant_id WHERE "
            + PublicSql.RESTAURANT_VISIBLE + " AND " + PublicSql.DISH_VISIBLE + " AND d.search_text LIKE :like";

    private static final String PAGE_COLUMNS = "SELECT d.id, d.name, d.price, d.is_available, r.id AS restaurant_id,"
            + " r.name AS restaurant_name, r.operating_status, r.delivery_fee";

    private static final String ORDER_AND_PAGE = " ORDER BY CASE WHEN d.search_text = :key THEN 0"
            + " WHEN d.search_text LIKE :prefix THEN 1 ELSE 2 END, " + PublicSql.OPEN_FIRST
            + ", d.id LIMIT :size OFFSET :offset";

    private final NamedParameterJdbcTemplate jdbc;

    PublicDishQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Một trang món và tổng số món khớp. */
    record Slice(List<PublicDishItem> items, long totalElements) {

        static final Slice EMPTY = new Slice(List.of(), 0);
    }

    /**
     * Món khớp {@code params.keyword()} (bắt buộc có) và loại hình đã chọn. Từ khóa rỗng sau khi database chuẩn hóa thì
     * trả trang rỗng, không chạy truy vấn nào nữa.
     */
    Slice search(PublicSearchParams params) {
        Optional<SearchKeyword.MatchPattern> pattern = SearchKeyword.pattern(params.keyword(),
                text -> PublicSql.searchText(jdbc, text));
        if (pattern.isEmpty()) {
            return Slice.EMPTY;
        }
        MapSqlParameterSource values = new MapSqlParameterSource()
                .addValue("like", pattern.get().like())
                .addValue("key", pattern.get().key())
                .addValue("prefix", pattern.get().prefix())
                .addValue("size", params.size())
                .addValue("offset", params.offset());
        String where = FROM_VISIBLE;
        if (params.cuisineId() != null) {
            values.addValue("cuisineId", params.cuisineId());
            where += PublicSql.CUISINE_FILTER;
        }
        if (params.hasPriceFilter()) {
            PublicSql.addPriceValues(values, params);
            where += PublicSql.PRICE_RANGE;
        }
        long total = jdbc.queryForObject("SELECT count(*)" + where, values, Long.class);
        List<PublicDishItem> items = jdbc.query(PAGE_COLUMNS + where + ORDER_AND_PAGE, values,
                (row, number) -> new PublicDishItem(row.getLong("id"), row.getString("name"), row.getLong("price"),
                        row.getBoolean("is_available"),
                        new PublicDishItem.DishRestaurant(row.getLong("restaurant_id"),
                                row.getString("restaurant_name"),
                                OperatingStatus.valueOf(row.getString("operating_status")),
                                row.getLong("delivery_fee"))));
        return new Slice(items, total);
    }
}
