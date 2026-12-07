package vn.giaodoan.restaurant.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import tools.jackson.databind.JsonNode;

/**
 * Lớp cơ sở cho test các đường của Admin ({@code /admin/restaurants/**}, contracts/restaurant-api.md mục 9 đến 16):
 * đường dẫn, gọi duyệt/từ chối, và khẳng định thân lỗi chuẩn. Mã Admin dùng trong test là {@link #ADMIN_ID}, khác
 * {@code reviewedBy = 1} mà {@code RestaurantFixtures} đặt sẵn, nên {@code reviewedBy} trả về chứng tỏ lấy từ
 * {@code X-User-Id} của người gọi.
 */
public abstract class AdminIntegrationTest extends RestaurantIntegrationTest {

    protected static final long ADMIN_ID = 77L;

    protected static final Set<String> RESTAURANT_VIEW_FIELDS = Set.of("id", "version", "ownerId", "name", "phone",
            "street", "ward", "province", "deliveryFee", "approvalStatus", "reviewNote", "reviewedBy", "reviewedAt",
            "operatingStatus", "submittedAt", "cuisines", "documents", "description", "hasLogo", "hasCover");
    protected static final Set<String> DOCUMENT_VIEW_FIELDS = Set.of("id", "docType", "fileName", "contentType",
            "fileSizeBytes", "status", "reviewNote", "reviewedBy", "reviewedAt", "uploadedAt");

    protected static Identity admin() {
        return Identity.admin(ADMIN_ID);
    }

    protected static String restaurantPath(long restaurantId) {
        return "/admin/restaurants/" + restaurantId;
    }

    protected static String documentPath(long restaurantId, long documentId) {
        return restaurantPath(restaurantId) + "/documents/" + documentId;
    }

    protected Response approveRestaurant(long restaurantId, Identity who) {
        return post(restaurantPath(restaurantId) + "/approve", who);
    }

    protected Response rejectRestaurant(long restaurantId, String reasonJson, Identity who) {
        return postJson(restaurantPath(restaurantId) + "/reject", who, reasonJson);
    }

    protected Response approveDocument(long restaurantId, long documentId, Identity who) {
        return post(documentPath(restaurantId, documentId) + "/approve", who);
    }

    protected Response rejectDocument(long restaurantId, long documentId, String reasonJson, Identity who) {
        return postJson(documentPath(restaurantId, documentId) + "/reject", who, reasonJson);
    }

    /** {@code {"reason": "..."}} với giá trị được thoát JSON đúng. */
    protected static String reasonJson(String reason) {
        return JSON.writeValueAsString(Map.of("reason", reason));
    }

    protected static Set<String> propertyNames(JsonNode node) {
        return new LinkedHashSet<>(node.propertyNames());
    }

    protected static Set<String> errorFields(JsonNode body) {
        Set<String> fields = new LinkedHashSet<>();
        for (JsonNode error : body.path("errors")) {
            assertThat(error.get("message").asString()).as("thông báo lỗi theo trường").isNotBlank();
            fields.add(error.get("field").asString());
        }
        return fields;
    }

    /** Khẳng định thân lỗi chuẩn (mục 17); không truyền {@code fields} thì khẳng định không có {@code errors[]}. */
    protected void assertError(Response response, int status, String code, String... fields) {
        assertThat(response.status()).as(response.text()).isEqualTo(status);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo(code);
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("timestamp").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        if (fields.length == 0) {
            assertThat(body.has("errors")).as("không có errors[]").isFalse();
        } else {
            assertThat(errorFields(body)).containsExactlyInAnyOrder(fields);
        }
    }

    protected long outboxCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events", Long.class);
    }

    /** Bất biến FR-014b: mỗi nhà hàng, mỗi loại giấy có tối đa một APPROVED và tối đa một PENDING/REJECTED. */
    protected void assertDocumentInvariant(long restaurantId) {
        List<Map<String, Object>> violations = jdbc.queryForList(
                "SELECT doc_type, "
                        + "COUNT(*) FILTER (WHERE status = 'APPROVED') AS approved, "
                        + "COUNT(*) FILTER (WHERE status IN ('PENDING', 'REJECTED')) AS open "
                        + "FROM restaurant_documents WHERE restaurant_id = ? GROUP BY doc_type "
                        + "HAVING COUNT(*) FILTER (WHERE status = 'APPROVED') > 1 "
                        + "OR COUNT(*) FILTER (WHERE status IN ('PENDING', 'REJECTED')) > 1",
                restaurantId);
        assertThat(violations).as("vi phạm bất biến giấy (FR-014b) của quán %d", restaurantId).isEmpty();
    }
}
