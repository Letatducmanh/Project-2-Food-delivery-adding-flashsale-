package vn.giaodoan.restaurant.publicview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.support.PublicResponseAssertions;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 3 kịch bản 1 đến 6, SC-003, SC-004 (tính năng 007, Phase 5): khách không đăng nhập thấy đúng cờ ảnh và mô tả ở
 * danh sách (P1) và chi tiết (P3), và đúng ảnh ở hai đường ảnh công khai. Ảnh và mô tả luôn được đặt QUA API của chủ quán
 * (không dựng tay). Quán chưa có gì vẫn hiện bình thường; quán {@code PENDING}, {@code REJECTED} không hiện; vòng đời từ
 * chối → đặt ảnh → gửi lại → duyệt; quán tạm ngưng vẫn hiện ảnh; bộ lọc P1 và thực đơn (P4) không bị ảnh hưởng. Mọi phản
 * hồi được quét bằng {@link PublicResponseAssertions#assertNoInternalFields}.
 */
class PublicRestaurantMediaVisibilityTest extends PublicWriteTestBase {

    private static final String DESCRIPTION = "Quán phở gia truyền.\nMở cửa từ sáng & <đậm đà>.";
    private static final String NOT_FOUND = "Không tìm thấy ảnh quán";

    private static Identity merchant(long ownerId) {
        return Identity.merchant(ownerId);
    }

    private long version(long ownerId) {
        return versionSeenBy(merchant(ownerId));
    }

    private void setImage(long ownerId, String slot, byte[] image, String contentType) {
        Response response = putMultipart(ME + "/" + slot, merchant(ownerId), new Multipart()
                .field("version", Long.toString(version(ownerId))).file("image", "anh", contentType, image));
        assertThat(response.status()).as(response.text()).isEqualTo(200);
    }

    private void setDescription(long ownerId, String description) {
        Response response = putJson(ME + "/description", merchant(ownerId),
                json(Map.of("version", version(ownerId), "description", description)));
        assertThat(response.status()).as(response.text()).isEqualTo(200);
    }

    /** Logo JPEG, ảnh bìa PNG và mô tả, đặt qua API chủ quán. */
    private void dressUp(long ownerId) {
        setImage(ownerId, "logo", TestFiles.jpeg(), "image/jpeg");
        setImage(ownerId, "cover", TestFiles.png(), "image/png");
        setDescription(ownerId, DESCRIPTION);
    }

    private long approved(long ownerId, String name, OperatingStatus operating) {
        return fixtures().restaurant(ownerId).name(name).approval(ApprovalStatus.APPROVED).operating(operating)
                .deliveryFee(15_000).cuisines(2).create().restaurant().getId();
    }

    private long rejectedWithApprovedDocuments(long ownerId, String name) {
        return fixtures().restaurant(ownerId).name(name).approval(ApprovalStatus.REJECTED)
                .license(DocumentStatus.APPROVED).safetyCertificate(DocumentStatus.APPROVED).create().restaurant()
                .getId();
    }

    private JsonNode ok(String path) {
        Response response = get(path, Identity.anonymous());
        assertThat(response.status()).as(path + " " + response.text()).isEqualTo(200);
        JsonNode json = response.json();
        PublicResponseAssertions.assertNoInternalFields(json);
        assertThat(response.text()).doesNotContain("0901234567", "restaurants/", ".jpg", ".png");
        return json;
    }

    private static List<Long> ids(JsonNode page) {
        List<Long> ids = new ArrayList<>();
        page.get("content").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private static JsonNode item(JsonNode page, long id) {
        for (JsonNode item : page.get("content")) {
            if (item.get("id").asLong() == id) {
                return item;
            }
        }
        throw new AssertionError("Không thấy quán " + id + " trong " + page);
    }

    private Response image(long id, String slot) {
        return get("/restaurants/" + id + "/" + slot, Identity.anonymous());
    }

    private void assertImage(long id, String slot, byte[] expected, String contentType) {
        Response response = image(id, slot);
        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.header("Content-Type")).isEqualTo(contentType);
        assertThat(response.body()).isEqualTo(expected);
    }

    private void assertImageHidden(long id, String slot) {
        Response response = image(id, slot);
        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(response.json().get("message").asString()).isEqualTo(NOT_FOUND);
        assertThat(response.json().propertyNames()).containsExactlyInAnyOrder("code", "message", "timestamp",
                "traceId");
    }

    private void assertDetailHidden(long id) {
        assertThat(get("/restaurants/" + id, Identity.anonymous()).status()).isEqualTo(404);
    }

    // ===== quán APPROVED có đủ ảnh và mô tả =====

    @Test
    void anApprovedRestaurantShowsItsFlagsDescriptionAndImagesAfterTheOwnerSetsThem() {
        long id = approved(OWNER, "Phở Thìn", OperatingStatus.OPEN);
        dressUp(OWNER);

        assertThat(item(ok("/restaurants"), id).get("hasLogo").asBoolean()).isTrue();
        JsonNode detail = ok("/restaurants/" + id);
        assertThat(detail.get("hasLogo").asBoolean()).isTrue();
        assertThat(detail.get("hasCover").asBoolean()).isTrue();
        assertThat(detail.get("description").asString()).isEqualTo(DESCRIPTION);
        assertImage(id, "logo", TestFiles.jpeg(), "image/jpeg");
        assertImage(id, "cover", TestFiles.png(), "image/png");
    }

    // ===== quán APPROVED chưa có gì =====

    @Test
    void anApprovedRestaurantWithoutMediaStillShowsNormally() {
        long id = approved(OWNER, "Quán trơn", OperatingStatus.OPEN);

        JsonNode listItem = item(ok("/restaurants"), id);
        assertThat(listItem.get("name").asString()).isEqualTo("Quán trơn");
        assertThat(listItem.get("hasLogo").asBoolean()).isFalse();
        JsonNode detail = ok("/restaurants/" + id);
        assertThat(detail.get("hasLogo").asBoolean()).isFalse();
        assertThat(detail.get("hasCover").asBoolean()).isFalse();
        assertThat(detail.has("description")).isTrue();
        assertThat(detail.get("description").isNull()).as("null, không phải chuỗi rỗng").isTrue();
        assertImageHidden(id, "logo");
        assertImageHidden(id, "cover");
    }

    @Test
    void clearingEverythingThroughTheApiReturnsToTheEmptyState() {
        long id = approved(OWNER, "Quán xóa hết", OperatingStatus.OPEN);
        dressUp(OWNER);

        assertThat(delete(ME + "/logo?version=" + version(OWNER), owner()).status()).isEqualTo(200);
        assertThat(delete(ME + "/cover?version=" + version(OWNER), owner()).status()).isEqualTo(200);
        setDescription(OWNER, "   ");

        JsonNode detail = ok("/restaurants/" + id);
        assertThat(detail.get("hasLogo").asBoolean()).isFalse();
        assertThat(detail.get("hasCover").asBoolean()).isFalse();
        assertThat(detail.get("description").isNull()).isTrue();
        assertImageHidden(id, "logo");
        assertImageHidden(id, "cover");
    }

    // ===== quán PENDING, REJECTED =====

    @Test
    void pendingAndRejectedRestaurantsWithMediaStayHidden() {
        long visible = approved(OWNER, "Quán đã duyệt", OperatingStatus.OPEN);
        long rejected = rejectedWithApprovedDocuments(51, "Quán bị từ chối");
        dressUp(51);
        long pending = rejectedWithApprovedDocuments(52, "Quán chờ duyệt");
        dressUp(52);
        assertThat(resubmit(merchant(52), version(52)).status()).isEqualTo(200);
        assertThat(restaurantRow(pending).get("approval_status")).isEqualTo("PENDING");

        assertThat(ids(ok("/restaurants"))).containsExactly(visible);
        for (long hidden : List.of(rejected, pending)) {
            assertDetailHidden(hidden);
            assertImageHidden(hidden, "logo");
            assertImageHidden(hidden, "cover");
        }
        Response first = image(rejected, "logo");
        Response second = image(pending, "cover");
        assertThat(first.json().get("message")).isEqualTo(second.json().get("message"));
        assertThat(first.header("Content-Type")).isEqualTo(second.header("Content-Type"));
    }

    // ===== vòng đời =====

    @Test
    void aRejectedRestaurantThatSetsMediaShowsThemOnceResubmittedAndApproved() {
        long id = rejectedWithApprovedDocuments(OWNER, "Quán làm lại hồ sơ");
        dressUp(OWNER);
        assertDetailHidden(id);
        assertImageHidden(id, "logo");

        assertThat(resubmit(owner(), version(OWNER)).status()).isEqualTo(200);
        assertDetailHidden(id);
        assertImageHidden(id, "cover");
        Response approved = approveRestaurant(id, admin());
        assertThat(approved.status()).as(approved.text()).isEqualTo(200);

        assertThat(item(ok("/restaurants"), id).get("hasLogo").asBoolean()).isTrue();
        JsonNode detail = ok("/restaurants/" + id);
        assertThat(detail.get("hasCover").asBoolean()).isTrue();
        assertThat(detail.get("description").asString()).isEqualTo(DESCRIPTION);
        assertImage(id, "logo", TestFiles.jpeg(), "image/jpeg");
        assertImage(id, "cover", TestFiles.png(), "image/png");
    }

    @Test
    void aPausedApprovedRestaurantStillShowsItsMedia() {
        long id = approved(OWNER, "Quán tạm nghỉ", OperatingStatus.OPEN);
        dressUp(OWNER);
        Response paused = putJson(ME + "/operating-status", owner(), json(Map.of("status", "PAUSED")));
        assertThat(paused.status()).as(paused.text()).isEqualTo(200);

        JsonNode listItem = item(ok("/restaurants"), id);
        assertThat(listItem.get("operatingStatus").asString()).isEqualTo("PAUSED");
        assertThat(listItem.get("hasLogo").asBoolean()).isTrue();
        JsonNode detail = ok("/restaurants/" + id);
        assertThat(detail.get("hasCover").asBoolean()).isTrue();
        assertThat(detail.get("description").asString()).isEqualTo(DESCRIPTION);
        assertImage(id, "logo", TestFiles.jpeg(), "image/jpeg");
        assertImage(id, "cover", TestFiles.png(), "image/png");
    }

    // ===== bộ lọc P1 và thực đơn P4 =====

    @Test
    void listFiltersOrderingPagingAndTotalsAreTheSameWithAndWithoutMedia() {
        long withMedia = approved(OWNER, "Phở có ảnh", OperatingStatus.OPEN);
        long without = approved(43, "Phở không ảnh", OperatingStatus.OPEN);
        long third = approved(44, "Phở thứ ba", OperatingStatus.OPEN);
        for (long id : List.of(withMedia, without, third)) {
            dishes().dish(id).name("Phở bò").price(30_000).status(DishStatus.APPROVED).create();
        }
        List<String> paths = List.of("/restaurants", "/restaurants?q=pho", "/restaurants?cuisine=bun-pho-mien",
                "/restaurants?minPrice=20000&maxPrice=40000",
                "/restaurants?q=pho&cuisine=bun-pho-mien&minPrice=20000&maxPrice=40000", "/restaurants?size=2&page=0",
                "/restaurants?size=2&page=1");
        List<List<Long>> idsBefore = new ArrayList<>();
        List<Long> totalsBefore = new ArrayList<>();
        for (String path : paths) {
            JsonNode page = ok(path);
            idsBefore.add(ids(page));
            totalsBefore.add(page.get("totalElements").asLong());
        }

        dressUp(OWNER);

        for (int i = 0; i < paths.size(); i++) {
            JsonNode page = ok(paths.get(i));
            assertThat(ids(page)).as("thứ tự %s", paths.get(i)).isEqualTo(idsBefore.get(i));
            assertThat(page.get("totalElements").asLong()).as("tổng %s", paths.get(i)).isEqualTo(totalsBefore.get(i));
            for (JsonNode item : page.get("content")) {
                assertThat(item.get("hasLogo").asBoolean()).as("%s quán %s", paths.get(i), item.get("id"))
                        .isEqualTo(item.get("id").asLong() == withMedia);
            }
        }
        assertThat(totalsBefore.get(0)).isEqualTo(3);
    }

    @Test
    void theMenuDoesNotChangeWhenMediaAreSet() {
        long id = approved(OWNER, "Quán có thực đơn", OperatingStatus.OPEN);
        dishes().dish(id).name("Cơm tấm").price(40_000).status(DishStatus.APPROVED).create();
        String before = get("/restaurants/" + id + "/menu", Identity.anonymous()).text();
        ok("/restaurants/" + id + "/menu");

        dressUp(OWNER);

        String after = get("/restaurants/" + id + "/menu", Identity.anonymous()).text();
        assertThat(after).isEqualTo(before);
        assertThat(after).doesNotContain("hasLogo", "hasCover", DESCRIPTION);
    }
}
