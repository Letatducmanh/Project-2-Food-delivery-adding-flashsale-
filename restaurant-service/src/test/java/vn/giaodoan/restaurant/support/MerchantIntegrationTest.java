package vn.giaodoan.restaurant.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import tools.jackson.databind.JsonNode;

/**
 * Lớp cơ sở cho test các đường của chủ quán ở Phase 6 trở đi (sửa hồ sơ, gửi lại, nộp giấy tờ): gọi đường dẫn, dựng thân
 * yêu cầu hợp lệ, đọc DB và kho tệp. Kế thừa {@link AdminIntegrationTest} để dùng {@code assertError},
 * {@code assertDocumentInvariant}, {@code outboxCount} và các đường Admin (hàng chờ, từ chối hồ sơ). Mọi giá trị kỳ vọng
 * nằm trong từng lớp test, không nằm ở đây.
 */
public abstract class MerchantIntegrationTest extends AdminIntegrationTest {

    protected static final long OWNER = 42L;
    protected static final String ME = "/restaurants/me";
    protected static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");

    protected static Identity owner() {
        return Identity.merchant(OWNER);
    }

    // ----- gọi đường -----

    /** Thân {@code PUT /restaurants/me} hợp lệ, đủ mọi trường, hai loại hình {@code [2, 1]}. */
    protected static Map<String, Object> updateBody(long version, String name) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", version);
        body.put("name", name);
        body.put("phone", "0912 345 678");
        body.put("street", "99 Lê Lợi");
        body.put("ward", "Phường Bến Nghé");
        body.put("province", "TP. Hồ Chí Minh");
        body.put("deliveryFee", 20000);
        body.put("cuisineIds", List.of(2, 1));
        return body;
    }

    protected Response put(Identity who, Map<String, Object> body) {
        return putJson(ME, who, JSON.writeValueAsString(body));
    }

    protected Response resubmit(Identity who, long version) {
        return postJson(ME + "/resubmit", who, "{\"version\":" + version + "}");
    }

    protected Response upload(Identity who, String docType, RestaurantRequests.Multipart form) {
        return postMultipart(RestaurantRequests.documentPath(docType), who, form);
    }

    protected Response uploadPdf(Identity who, String docType) {
        return upload(who, docType, RestaurantRequests.upload("moi.pdf", "application/pdf", TestFiles.pdf()));
    }

    /** {@code PUT} không thân và không {@code Content-Type} (thân thiếu hẳn). */
    protected Response putWithoutBody(String path, Identity who) {
        java.net.http.HttpRequest.Builder builder = java.net.http.HttpRequest.newBuilder(uri(path))
                .timeout(java.time.Duration.ofSeconds(30))
                .PUT(java.net.http.HttpRequest.BodyPublishers.noBody());
        who.applyTo(builder);
        return send(builder.build());
    }

    /** {@code GET /restaurants/me} và khẳng định 200. */
    protected JsonNode myView(Identity who) {
        Response response = get(ME, who);
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    /** Số phiên bản mà chủ quán đang thấy ở {@code GET /restaurants/me} (cách client thật lấy {@code version}). */
    protected long versionSeenBy(Identity who) {
        return myView(who).get("version").asLong();
    }

    /** Hàng chờ của Admin ({@code GET /admin/restaurants/pending}), khẳng định 200. */
    protected JsonNode adminQueue() {
        Response response = get("/admin/restaurants/pending", admin());
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        return response.json();
    }

    protected static List<Long> queueIds(JsonNode page) {
        List<Long> ids = new java.util.ArrayList<>();
        for (JsonNode item : page.get("content")) {
            ids.add(item.get("id").asLong());
        }
        return ids;
    }

    // ----- đọc DB -----

    /** Thời điểm của cột {@code TIMESTAMPTZ} đọc bằng {@code JdbcTemplate} (kiểu trả về tùy trình điều khiển). */
    protected static Instant instant(Object column) {
        if (column instanceof java.sql.Timestamp timestamp) {
            return timestamp.toInstant();
        }
        if (column instanceof java.time.OffsetDateTime offset) {
            return offset.toInstant();
        }
        throw new IllegalArgumentException("Không phải cột thời gian: " + column);
    }

    protected Map<String, Object> restaurantRow(long id) {
        return jdbc.queryForMap("SELECT * FROM restaurants WHERE id = ?", id);
    }

    /** Mã loại hình của quán theo thứ tự {@code position}. */
    protected List<Integer> cuisineIdsOf(long restaurantId) {
        return jdbc.queryForList(
                "SELECT cuisine_type_id FROM restaurant_cuisines WHERE restaurant_id = ? ORDER BY position",
                Integer.class, restaurantId);
    }

    protected List<Integer> positionsOf(long restaurantId) {
        return jdbc.queryForList("SELECT position FROM restaurant_cuisines WHERE restaurant_id = ? ORDER BY position",
                Integer.class, restaurantId);
    }

    /** Khẳng định loại hình của quán đúng {@code expected} theo thứ tự, {@code position} là 1, 2 liên tiếp. */
    protected void assertCuisines(long restaurantId, List<Integer> expected) {
        assertThat(cuisineIdsOf(restaurantId)).as("restaurant_cuisines theo position").isEqualTo(expected);
        assertThat(positionsOf(restaurantId)).as("position")
                .isEqualTo(IntStream.rangeClosed(1, expected.size()).boxed().toList());
    }

    /** Trạng thái các dòng giấy của một loại, theo thứ tự tạo ({@code id}). */
    protected List<String> statusesOf(long restaurantId, String docType) {
        return jdbc.queryForList(
                "SELECT status FROM restaurant_documents WHERE restaurant_id = ? AND doc_type = ? ORDER BY id",
                String.class, restaurantId, docType);
    }

    protected List<String> fileKeysOf(long restaurantId) {
        return jdbc.queryForList("SELECT file_url FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id",
                String.class, restaurantId);
    }

    protected Map<String, Object> documentRow(long documentId) {
        return jdbc.queryForMap("SELECT * FROM restaurant_documents WHERE id = ?", documentId);
    }

    // ----- kho tệp -----

    /** Không có tệp {@code .part} nào sót trong kho. */
    protected void assertNoPartFiles() {
        assertThat(StoreState.filesIn(documentsDir())).as("tệp .part sót").noneMatch(name -> name.endsWith(".part"));
    }

    /** Mọi tệp trong kho đều có đúng một dòng giấy tờ (kể cả {@code SUPERSEDED}) trỏ tới, và ngược lại: không tệp mồ côi. */
    protected void assertStoreMatchesRows() {
        List<String> referenced = jdbc.queryForList("SELECT file_url FROM restaurant_documents", String.class);
        assertThat(StoreState.filesIn(documentsDir())).as("tệp trong kho so với file_url của mọi dòng giấy")
                .containsExactlyInAnyOrderElementsOf(referenced);
        assertNoPartFiles();
    }
}
