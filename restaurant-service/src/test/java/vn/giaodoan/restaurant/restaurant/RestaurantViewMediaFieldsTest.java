package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;

/**
 * Ba trường mới của {@code RestaurantView} (tính năng 007, D75): {@code description}, {@code hasLogo}, {@code hasCover},
 * thêm Ở CUỐI sau {@code documents}. Mười bảy trường cũ giữ nguyên tên và thứ tự. Cùng ba trường xuất hiện ở mọi phản hồi
 * dùng {@code RestaurantView}: xem hồ sơ, sửa, đổi trạng thái mở cửa, gửi lại, Admin xem, duyệt, từ chối. Không lộ khóa
 * tệp hay đường dẫn.
 */
class RestaurantViewMediaFieldsTest extends MerchantIntegrationTest {

    private static final List<String> OLD_FIELDS = List.of("id", "version", "ownerId", "name", "phone", "street", "ward",
            "province", "deliveryFee", "approvalStatus", "reviewNote", "reviewedBy", "reviewedAt", "operatingStatus",
            "submittedAt", "cuisines", "documents");
    private static final List<String> NEW_FIELDS = List.of("description", "hasLogo", "hasCover");
    private static final String LOGO_KEY = "11111111-1111-1111-1111-111111111111.jpg";
    private static final String COVER_KEY = "22222222-2222-2222-2222-222222222222.png";
    private static final String DESCRIPTION = "Quán phở gia truyền.\nMở cửa từ sáng.";

    private static List<String> orderOf(JsonNode view) {
        return new ArrayList<>(view.propertyNames());
    }

    private static void assertShape(JsonNode view) {
        List<String> all = new ArrayList<>(OLD_FIELDS);
        all.addAll(NEW_FIELDS);
        assertThat(orderOf(view)).as("17 trường cũ giữ thứ tự, ba trường mới ở cuối").isEqualTo(all);
    }

    private static void assertNoLeak(String body) {
        assertThat(body).doesNotContain("logoKey", "coverKey", "logoUrl", "coverImageUrl", "logo_url",
                "cover_image_url", LOGO_KEY, COVER_KEY, "/data/", "restaurants/");
    }

    @Test
    void theViewEndsWithDescriptionHasLogoHasCoverInThatOrder() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN).create();

        assertShape(myView(owner()));
    }

    @Test
    void aRestaurantWithoutMediaHasNullDescriptionAndBothFlagsFalse() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN).create();

        JsonNode view = myView(owner());

        assertThat(view.has("description")).as("trường có mặt dù là null").isTrue();
        assertThat(view.get("description").isNull()).isTrue();
        assertThat(view.get("hasLogo").asBoolean()).isFalse();
        assertThat(view.get("hasCover").asBoolean()).isFalse();
    }

    @Test
    void aRestaurantWithMediaShowsTheTextAndBothFlagsTrue() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN)
                .description(DESCRIPTION).logoKey(LOGO_KEY).coverKey(COVER_KEY).create();

        Response response = get(ME, owner());

        assertThat(response.status()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(view.get("description").asString()).isEqualTo(DESCRIPTION);
        assertThat(view.get("hasLogo").asBoolean()).isTrue();
        assertThat(view.get("hasCover").asBoolean()).isTrue();
        assertNoLeak(response.text());
    }

    @Test
    void onlyTheLogoSetGivesHasLogoTrueAndHasCoverFalse() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN)
                .logoKey(LOGO_KEY).create();

        JsonNode view = myView(owner());

        assertThat(view.get("hasLogo").asBoolean()).isTrue();
        assertThat(view.get("hasCover").asBoolean()).isFalse();
    }

    @Test
    void thePendingAndRejectedViewsCarryTheSameThreeFields() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.PENDING).description(DESCRIPTION).logoKey(LOGO_KEY)
                .create();
        JsonNode pending = myView(owner());
        assertShape(pending);
        assertThat(pending.get("hasLogo").asBoolean()).isTrue();
        assertThat(pending.get("hasCover").asBoolean()).isFalse();
        assertThat(pending.get("description").asString()).isEqualTo(DESCRIPTION);
    }

    @Test
    void theUpdateResponseCarriesTheThreeFields() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN)
                .description(DESCRIPTION).coverKey(COVER_KEY).create();

        Response response = put(owner(), updateBody(versionSeenBy(owner()), "Quán đổi tên"));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertShape(response.json());
        assertThat(response.json().get("description").asString()).isEqualTo(DESCRIPTION);
        assertThat(response.json().get("hasCover").asBoolean()).isTrue();
        assertThat(response.json().get("hasLogo").asBoolean()).isFalse();
        assertNoLeak(response.text());
    }

    @Test
    void theOperatingStatusResponseCarriesTheThreeFields() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.OPEN)
                .description(DESCRIPTION).logoKey(LOGO_KEY).create();

        Response response = putJson(ME + "/operating-status", owner(), "{\"status\":\"PAUSED\"}");

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertShape(response.json());
        assertThat(response.json().get("hasLogo").asBoolean()).isTrue();
        assertThat(response.json().get("description").asString()).isEqualTo(DESCRIPTION);
        assertNoLeak(response.text());
    }

    @Test
    void theResubmitResponseCarriesTheThreeFields() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.REJECTED).description(DESCRIPTION).coverKey(COVER_KEY)
                .license(DocumentStatus.PENDING).safetyCertificate(DocumentStatus.PENDING).create();

        Response response = resubmit(owner(), versionSeenBy(owner()));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertShape(response.json());
        assertThat(response.json().get("hasCover").asBoolean()).isTrue();
        assertThat(response.json().get("description").asString()).isEqualTo(DESCRIPTION);
        assertNoLeak(response.text());
    }

    @Test
    void theAdminDetailApproveAndRejectResponsesCarryTheThreeFields() {
        long toView = fixtures().restaurant(OWNER).approval(ApprovalStatus.PENDING).description(DESCRIPTION)
                .logoKey(LOGO_KEY).coverKey(COVER_KEY).create().restaurant().getId();
        long toApprove = fixtures().restaurant(OWNER + 1).approval(ApprovalStatus.PENDING).description(DESCRIPTION)
                .logoKey(LOGO_KEY).license(DocumentStatus.APPROVED).safetyCertificate(DocumentStatus.APPROVED)
                .create().restaurant().getId();
        long toReject = fixtures().restaurant(OWNER + 2).approval(ApprovalStatus.PENDING).coverKey(COVER_KEY).create()
                .restaurant().getId();

        Response detail = get(restaurantPath(toView), admin());
        assertThat(detail.status()).as(detail.text()).isEqualTo(200);
        assertShape(detail.json());
        assertThat(detail.json().get("hasLogo").asBoolean()).isTrue();
        assertThat(detail.json().get("hasCover").asBoolean()).isTrue();
        assertThat(detail.json().get("description").asString()).isEqualTo(DESCRIPTION);
        assertNoLeak(detail.text());

        Response approved = approveRestaurant(toApprove, admin());
        assertThat(approved.status()).as(approved.text()).isEqualTo(200);
        assertShape(approved.json());
        assertThat(approved.json().get("hasLogo").asBoolean()).isTrue();
        assertThat(approved.json().get("hasCover").asBoolean()).isFalse();
        assertThat(approved.json().get("description").asString()).isEqualTo(DESCRIPTION);

        Response rejected = rejectRestaurant(toReject, reasonJson("Thiếu giấy tờ"), admin());
        assertThat(rejected.status()).as(rejected.text()).isEqualTo(200);
        assertShape(rejected.json());
        assertThat(rejected.json().get("hasCover").asBoolean()).isTrue();
        assertThat(rejected.json().get("hasLogo").asBoolean()).isFalse();
        assertThat(rejected.json().get("description").isNull()).isTrue();
    }

    @Test
    void toStringDoesNotShowTheDescription() {
        RestaurantView view = new RestaurantView(1L, 0, 42L, "Quán", "0901234567", "12 Nguyễn Trãi", "Phường", "TP", 0L,
                ApprovalStatus.APPROVED, null, null, null, OperatingStatus.OPEN, "2026-11-21T09:00:00Z", List.of(),
                List.of(), "Mô tả bí mật của quán", true, true);

        assertThat(view.toString()).doesNotContain("Mô tả bí mật của quán").doesNotContain("description")
                .doesNotContain("hasLogo").doesNotContain("hasCover");
        assertThat(view.toString()).isEqualTo("RestaurantView[id=1, version=0, ownerId=42, approvalStatus=APPROVED, "
                + "operatingStatus=OPEN]");
    }
}
