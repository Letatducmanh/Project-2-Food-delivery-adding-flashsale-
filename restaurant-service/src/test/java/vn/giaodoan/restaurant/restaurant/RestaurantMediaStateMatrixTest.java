package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TableDump;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Story 1 kịch bản 6 và 7, Story 2, FR-006, FR-007 (tính năng 007): ma trận trạng thái hồ sơ × bốn thao tác ảnh và hai
 * thao tác mô tả = 18 ca.
 * {@code PENDING} bị khóa ({@code 409 RESTAURANT_LOCKED}, không đổi gì, kể cả xóa ảnh chưa có); {@code REJECTED} và
 * {@code APPROVED} được ({@code 200}). {@code STALE_VERSION} đứng trước {@code RESTAURANT_LOCKED}; chưa có quán là
 * {@code 404}. Sau mỗi ca bị từ chối bảng và kho không đổi.
 */
class RestaurantMediaStateMatrixTest extends MerchantIntegrationTest {

    /** Bốn thao tác ảnh và hai thao tác mô tả (Phase 4, T065). */
    enum Operation {
        SET_LOGO, CLEAR_LOGO, SET_COVER, CLEAR_COVER, SET_DESCRIPTION, CLEAR_DESCRIPTION
    }

    private static final String OLD_DESCRIPTION = "Mô tả đang có";

    @Autowired
    private RestaurantImageStorage storage;

    static Stream<Arguments> matrix() {
        List<Arguments> cases = new ArrayList<>();
        for (ApprovalStatus approval : ApprovalStatus.values()) {
            for (Operation operation : Operation.values()) {
                cases.add(Arguments.of(approval, operation));
            }
        }
        return cases.stream();
    }

    private Response run(Operation operation, long version) {
        return run(operation, version, owner());
    }

    private Response run(Operation operation, long version, Identity who) {
        Multipart form = new Multipart().field("version", Long.toString(version))
                .file("image", "anh.png", "image/png", TestFiles.png());
        return switch (operation) {
            case SET_LOGO -> putMultipart(ME + "/logo", who, form);
            case CLEAR_LOGO -> delete(ME + "/logo?version=" + version, who);
            case SET_COVER -> putMultipart(ME + "/cover", who, form);
            case CLEAR_COVER -> delete(ME + "/cover?version=" + version, who);
            case SET_DESCRIPTION -> putJson(ME + "/description", who, descriptionBody(version, "Mô tả mới"));
            case CLEAR_DESCRIPTION -> putJson(ME + "/description", who, descriptionBody(version, ""));
        };
    }

    private static String descriptionBody(long version, String description) {
        return JSON.writeValueAsString(java.util.Map.of("version", version, "description", description));
    }

    private record Snapshot(Map<String, List<Map<String, Object>>> tables, List<String> files) {
    }

    private Snapshot snapshot() {
        return new Snapshot(TableDump.take(jdbc), StoreState.filesIn(dishImagesDir()));
    }

    private long withBothImages(ApprovalStatus approval) {
        return fixtures().restaurant(OWNER).approval(approval).logoImage(storage).coverImage(storage)
                .description(OLD_DESCRIPTION).create().restaurant().getId();
    }

    @ParameterizedTest(name = "{0} × {1}")
    @MethodSource("matrix")
    void eachStatusAndOperation(ApprovalStatus approval, Operation operation) {
        long id = withBothImages(approval);
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = run(operation, version);

        if (approval == ApprovalStatus.PENDING) {
            assertError(response, 409, "RESTAURANT_LOCKED");
            assertThat(snapshot()).isEqualTo(before);
        } else {
            assertThat(response.status()).as(response.text()).isEqualTo(200);
            assertThat(response.json().get("version").asLong()).isEqualTo(version + 1);
            assertThat(response.json().get("approvalStatus").asString()).isEqualTo(approval.name());
            if (operation == Operation.SET_DESCRIPTION || operation == Operation.CLEAR_DESCRIPTION) {
                JsonNode description = response.json().get("description");
                if (operation == Operation.SET_DESCRIPTION) {
                    assertThat(description.asString()).isEqualTo("Mô tả mới");
                } else {
                    assertThat(description.isNull()).isTrue();
                }
                assertThat(response.json().get("hasLogo").asBoolean()).isTrue();
                assertThat(response.json().get("hasCover").asBoolean()).isTrue();
                assertThat(StoreState.restaurantImageFiles(dishImagesDir())).hasSize(2);
            } else {
                boolean logo = operation == Operation.SET_LOGO || operation == Operation.CLEAR_LOGO;
                boolean set = operation == Operation.SET_LOGO || operation == Operation.SET_COVER;
                assertThat(response.json().get(logo ? "hasLogo" : "hasCover").asBoolean()).isEqualTo(set);
                assertThat(response.json().get(logo ? "hasCover" : "hasLogo").asBoolean()).isTrue();
                assertThat(StoreState.restaurantImageFiles(dishImagesDir())).hasSize(set ? 2 : 1);
                assertThat(restaurantRow(id).get("description")).isEqualTo(OLD_DESCRIPTION);
            }
        }
        assertThat(restaurantRow(id).get("approval_status")).isEqualTo(approval.name());
    }

    @ParameterizedTest(name = "PENDING khóa cả khi xóa {0} chưa có")
    @EnumSource(value = Operation.class, names = { "CLEAR_LOGO", "CLEAR_COVER" })
    void aPendingRestaurantIsLockedEvenWhenDeletingAnAbsentImage(Operation operation) {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.PENDING).create();
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();

        assertError(run(operation, version), 409, "RESTAURANT_LOCKED");
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest(name = "PENDING khóa cả khi gửi mô tả y hệt hoặc xóa mô tả chưa có ({0})")
    @org.junit.jupiter.params.provider.ValueSource(booleans = { true, false })
    void aPendingRestaurantIsLockedForANoOpDescription(boolean hasDescription) {
        var builder = fixtures().restaurant(OWNER).approval(ApprovalStatus.PENDING);
        if (hasDescription) {
            builder.description(OLD_DESCRIPTION);
        }
        builder.create();
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = putJson(ME + "/description", owner(),
                descriptionBody(version, hasDescription ? OLD_DESCRIPTION : ""));

        assertError(response, 409, "RESTAURANT_LOCKED");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void theSameDescriptionOnAnApprovedRestaurantDoesNotBumpTheVersion() {
        withBothImages(ApprovalStatus.APPROVED);
        long version = versionSeenBy(owner());
        Snapshot before = snapshot();

        Response response = putJson(ME + "/description", owner(), descriptionBody(version, OLD_DESCRIPTION));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(response.json().get("version").asLong()).isEqualTo(version);
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest(name = "PENDING với version cũ: STALE_VERSION trước ({0})")
    @EnumSource(Operation.class)
    void aStaleVersionComesBeforeTheLock(Operation operation) {
        withBothImages(ApprovalStatus.PENDING);
        long stale = versionSeenBy(owner()) + 1;
        Snapshot before = snapshot();

        assertError(run(operation, stale), 409, "STALE_VERSION");
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest(name = "chưa có quán: 404 ({0})")
    @EnumSource(Operation.class)
    void withoutARestaurantEveryOperationIs404(Operation operation) {
        Snapshot before = snapshot();

        Response response = run(operation, 0);

        assertError(response, 404, "RESTAURANT_NOT_FOUND");
        assertThat(response.json().get("message").asString()).isEqualTo("Bạn chưa nộp hồ sơ nhà hàng");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void aPausedApprovedRestaurantCanStillSetImages() {
        long id = fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).operating(OperatingStatus.PAUSED)
                .create().restaurant().getId();

        Response response = run(Operation.SET_COVER, versionSeenBy(owner()));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(restaurantRow(id).get("cover_image_url")).isNotNull();
        assertThat(restaurantRow(id).get("operating_status")).isEqualTo("PAUSED");
    }
}
