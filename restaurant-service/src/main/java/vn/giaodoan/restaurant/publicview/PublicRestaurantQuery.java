package vn.giaodoan.restaurant.publicview;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.giaodoan.restaurant.restaurant.CuisineView;
import vn.giaodoan.restaurant.restaurant.ImageSlot;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;

/**
 * Đọc quán cho đường công khai bằng SQL (specs/006-khach-xem-quan/data-model.md mục 5.1; research.md D49). Chỉ đọc các
 * cột khách được thấy.
 */
@Repository
class PublicRestaurantQuery {

    private static final String FROM_VISIBLE = " FROM restaurants r WHERE " + PublicSql.RESTAURANT_VISIBLE;

    private static final String KEYWORD_FILTER = " AND r.search_text LIKE :like";

    /** Bậc khớp: tên trùng khít từ khóa, bắt đầu bằng, chứa (data-model.md mục 5.1). */
    private static final String RANK_ORDER = " ORDER BY CASE WHEN r.search_text = :key THEN 0"
            + " WHEN r.search_text LIKE :prefix THEN 1 ELSE 2 END, " + PublicSql.OPEN_FIRST
            + ", r.rating_avg DESC, r.rating_count DESC, r.id LIMIT :size OFFSET :offset";

    private static final String ACTIVE_CUISINE = "SELECT id FROM cuisine_types WHERE slug = :slug AND is_active";

    private static final String PAGE_COLUMNS =
            "SELECT r.id, r.name, r.rating_avg, r.rating_count, r.delivery_fee, r.operating_status,"
                    + " (r.logo_url IS NOT NULL) AS has_logo";

    private static final String ORDER_AND_PAGE = " ORDER BY " + PublicSql.OPEN_FIRST
            + ", r.rating_avg DESC, r.rating_count DESC, r.id LIMIT :size OFFSET :offset";

    private static final String DETAIL =
            "SELECT r.id, r.name, r.street, r.ward, r.province, r.rating_avg, r.rating_count, r.delivery_fee,"
                    + " r.operating_status, (r.logo_url IS NOT NULL) AS has_logo,"
                    + " (r.cover_image_url IS NOT NULL) AS has_cover, r.description, ct.id AS cuisine_id, ct.name AS cuisine_name, ct.slug, ct.icon,"
                    + " rc.position"
                    + " FROM restaurants r"
                    + " LEFT JOIN restaurant_cuisines rc ON rc.restaurant_id = r.id"
                    + " LEFT JOIN cuisine_types ct ON ct.id = rc.cuisine_type_id"
                    + " WHERE r.id = :id AND " + PublicSql.RESTAURANT_VISIBLE
                    + " ORDER BY rc.position";

    private static final String VISIBLE_RESTAURANT =
            "SELECT EXISTS (SELECT 1" + FROM_VISIBLE + " AND r.id = :id)";

    /**
     * Đi từ {@code dishes} nên danh mục không có món hiển thị tự vắng; món không danh mục đứng cuối. Danh mục và món lấy
     * trong cùng một câu nên không lệch nhau khi có ghi đồng thời.
     */
    private static final String MENU =
            "SELECT c.id AS category_id, c.name AS category_name, d.id, d.name, d.description, d.price,"
                    + " d.is_available"
                    + " FROM dishes d LEFT JOIN menu_categories c ON c.id = d.category_id"
                    + " WHERE d.restaurant_id = :id AND " + PublicSql.DISH_VISIBLE
                    + " ORDER BY (c.id IS NULL), c.display_order, c.id, d.display_order, d.id";

    /**
     * Khóa tệp ảnh của quán cho đường ảnh công khai (tính năng 007, D69): một câu theo khóa chính. Điều kiện
     * {@code approval_status = 'APPROVED'} viết HẰNG ở đây, không nhận từ tham số; cột ảnh lấy từ {@link ImageSlot#column()}
     * (hằng trong mã).
     */
    private static final String IMAGE_KEY_FROM = " FROM restaurants r WHERE r.id = :id AND r.approval_status = 'APPROVED'";

    private final NamedParameterJdbcTemplate jdbc;

    PublicRestaurantQuery(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Mã của loại hình đang dùng có {@code slug} này; rỗng khi không có hoặc đã ngừng dùng. */
    Optional<Short> activeCuisineId(String slug) {
        return jdbc.query(ACTIVE_CUISINE, new MapSqlParameterSource("slug", slug),
                (row, number) -> row.getShort("id")).stream().findFirst();
    }

    /** Một trang quán và tổng số quán khớp. */
    record Slice(List<PublicRestaurantItem> items, long totalElements) {
    }

    private record Row(long id, String name, BigDecimal ratingAvg, int ratingCount, long deliveryFee,
            OperatingStatus operatingStatus, boolean hasLogo) {
    }

    /**
     * Danh sách quán theo thứ tự mặc định (FR-007), hoặc theo bậc khớp rồi thứ tự mặc định khi có từ khóa. Ba câu lệnh
     * với trang có dữ liệu (đếm, lấy trang, loại hình của cả trang), hai câu với trang rỗng; từ khóa thêm một câu chuẩn
     * hóa. Từ khóa rỗng sau khi database chuẩn hóa thì trả trang rỗng, không chạy truy vấn nào nữa.
     */
    Slice list(PublicSearchParams params) {
        MapSqlParameterSource values = new MapSqlParameterSource()
                .addValue("size", params.size())
                .addValue("offset", params.offset());
        String where = FROM_VISIBLE;
        String order = ORDER_AND_PAGE;
        if (params.keyword() != null) {
            Optional<SearchKeyword.MatchPattern> pattern = SearchKeyword.pattern(params.keyword(),
                    text -> PublicSql.searchText(jdbc, text));
            if (pattern.isEmpty()) {
                return new Slice(List.of(), 0);
            }
            values.addValue("like", pattern.get().like())
                    .addValue("key", pattern.get().key())
                    .addValue("prefix", pattern.get().prefix());
            where += KEYWORD_FILTER;
            order = RANK_ORDER;
        }
        if (params.cuisineId() != null) {
            values.addValue("cuisineId", params.cuisineId());
            where += PublicSql.CUISINE_FILTER;
        }
        if (params.hasPriceFilter()) {
            PublicSql.addPriceValues(values, params);
            where += PublicSql.RESTAURANT_PRICE_FILTER;
        }
        long total = jdbc.queryForObject("SELECT count(*)" + where, values, Long.class);
        List<Row> rows = jdbc.query(PAGE_COLUMNS + where + order, values,
                (row, number) -> new Row(row.getLong("id"), row.getString("name"), row.getBigDecimal("rating_avg"),
                        row.getInt("rating_count"), row.getLong("delivery_fee"),
                        OperatingStatus.valueOf(row.getString("operating_status")), row.getBoolean("has_logo")));
        Map<Long, List<CuisineView>> cuisines = PublicSql.cuisinesOf(jdbc, rows.stream().map(Row::id).toList());
        List<PublicRestaurantItem> items = rows.stream()
                .map(row -> new PublicRestaurantItem(row.id(), row.name(),
                        cuisines.getOrDefault(row.id(), List.of()), row.ratingAvg(), row.ratingCount(),
                        row.deliveryFee(), row.operatingStatus(), row.hasLogo()))
                .toList();
        return new Slice(items, total);
    }

    /** Chi tiết một quán đã duyệt bằng <b>một</b> câu lệnh; rỗng khi không có quán hoặc quán không được hiển thị. */
    Optional<PublicRestaurantDetail> detail(long id) {
        List<CuisineView> cuisines = new ArrayList<>();
        List<PublicRestaurantDetail> found = new ArrayList<>(1);
        jdbc.query(DETAIL, new MapSqlParameterSource("id", id), row -> {
            if (found.isEmpty()) {
                found.add(new PublicRestaurantDetail(row.getLong("id"), row.getString("name"),
                        row.getString("street"), row.getString("ward"), row.getString("province"), cuisines,
                        row.getBigDecimal("rating_avg"), row.getInt("rating_count"), row.getLong("delivery_fee"),
                        OperatingStatus.valueOf(row.getString("operating_status")), row.getBoolean("has_logo"),
                        row.getBoolean("has_cover"), row.getString("description")));
            }
            if (row.getObject("cuisine_id") != null) {
                cuisines.add(new CuisineView(row.getShort("cuisine_id"), row.getString("cuisine_name"),
                        row.getString("slug"), row.getString("icon"), row.getShort("position")));
            }
        });
        return found.stream().findFirst();
    }

    /**
     * Thực đơn của một quán đã duyệt bằng hai câu lệnh (kiểm quán, lấy thực đơn); rỗng khi không có quán hoặc quán không
     * được hiển thị. Quán đã duyệt không quay lại trạng thái khác nên hai câu không cần chung giao dịch (D49).
     */
    Optional<PublicMenu> menu(long restaurantId) {
        MapSqlParameterSource values = new MapSqlParameterSource("id", restaurantId);
        if (!jdbc.queryForObject(VISIBLE_RESTAURANT, values, Boolean.class)) {
            return Optional.empty();
        }
        List<PublicMenu.MenuGroup> groups = new ArrayList<>();
        jdbc.query(MENU, values, row -> {
            Long categoryId = row.getObject("category_id", Long.class);
            if (groups.isEmpty() || !Objects.equals(groups.get(groups.size() - 1).id(), categoryId)) {
                groups.add(new PublicMenu.MenuGroup(categoryId, row.getString("category_name"), new ArrayList<>()));
            }
            groups.get(groups.size() - 1).dishes().add(new PublicMenu.MenuDish(row.getLong("id"), row.getString("name"),
                    row.getString("description"), row.getLong("price"), row.getBoolean("is_available")));
        });
        return Optional.of(new PublicMenu(restaurantId, groups));
    }

    /**
     * Khóa tệp logo hoặc ảnh bìa của quán {@code APPROVED}; rỗng khi không có quán, quán chưa duyệt hay bị từ chối, hoặc
     * quán chưa có ảnh đó (mọi trường hợp như nhau với người gọi).
     */
    Optional<String> imageKey(long restaurantId, ImageSlot slot) {
        return jdbc.query("SELECT r." + slot.column() + " AS image_key" + IMAGE_KEY_FROM,
                new MapSqlParameterSource("id", restaurantId), (row, number) -> row.getString("image_key")).stream()
                .filter(Objects::nonNull).findFirst();
    }
}
