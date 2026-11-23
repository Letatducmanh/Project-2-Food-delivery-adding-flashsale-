package vn.giaodoan.restaurant.document;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;

/**
 * Mã giấy tờ trên đường dẫn sai kiểu (không phải số): {@code MethodArgumentTypeMismatchException} phải thành
 * {@code 400 VALIDATION_ERROR} theo định dạng lỗi chuẩn (FR-041, contracts/restaurant-api.md mục 17), không phải 500, và
 * thân lỗi không phản chiếu giá trị người gọi gửi hay thông điệp kỹ thuật.
 */
class DocumentIdFormatTest extends RestaurantIntegrationTest {

    @Test
    void aNonNumericDocumentIdIs400ValidationErrorAtDocumentIdWithoutEchoingTheValue() {
        fixtures().restaurant(42).create();

        Response response = get("/restaurants/me/documents/abc/file", Identity.merchant(42));

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("timestamp").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        assertThat(body.get("errors")).hasSize(1);
        assertThat(body.get("errors").get(0).get("field").asString()).isEqualTo("documentId");
        assertThat(body.get("errors").get(0).get("message").asString()).isNotBlank();
        // traceId là UUID ngẫu nhiên có thể tự chứa "abc": kiểm trên thân đã bỏ traceId
        ObjectNode withoutTraceId = (ObjectNode) response.json();
        withoutTraceId.remove("traceId");
        assertThat(withoutTraceId.toString()).doesNotContain("abc").doesNotContain("MethodArgumentTypeMismatch")
                .doesNotContain("java.lang");
    }

    @Test
    void aDocumentIdTooBigForALongIsAlso400() {
        fixtures().restaurant(42).create();

        Response response = get("/restaurants/me/documents/99999999999999999999/file", Identity.merchant(42));

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        assertThat(response.json().get("errors").get(0).get("field").asString()).isEqualTo("documentId");
        assertThat(response.text()).doesNotContain("99999999999999999999");
    }
}
