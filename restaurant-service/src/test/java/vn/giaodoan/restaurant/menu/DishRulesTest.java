package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import vn.giaodoan.restaurant.menu.DishRules.AdminAction;
import vn.giaodoan.restaurant.menu.DishRules.AdminOutcome;
import vn.giaodoan.restaurant.menu.DishRules.OwnerAction;
import vn.giaodoan.restaurant.menu.DishRules.OwnerOutcome;

/**
 * Ma trận trạng thái của món (data-model.md mục 5, FR-018 đến FR-025, FR-028 đến FR-031) và các chuyển trạng thái của
 * {@link Dish}: thuần túy, không Spring, không cơ sở dữ liệu. Mỗi ô của hai bảng ma trận là một ca.
 */
class DishRulesTest {

    private static final Instant T0 = Instant.parse("2026-11-25T01:00:00Z");
    private static final Instant T1 = Instant.parse("2026-11-25T02:00:00Z");
    private static final Instant T2 = Instant.parse("2026-11-25T03:00:00Z");

    // ===== ma trận của chủ quán (khi giá trị gửi lên KHÁC giá trị đang lưu) =====

    static Stream<Arguments> ownerMatrixWhenChanged() {
        return Stream.of(
                // sửa tên, mô tả, ảnh (FR-018)
                Arguments.of(OwnerAction.EDIT_CONTENT, DishStatus.PENDING, OwnerOutcome.LOCKED),
                Arguments.of(OwnerAction.EDIT_CONTENT, DishStatus.APPROVED, OwnerOutcome.RESUBMIT),
                Arguments.of(OwnerAction.EDIT_CONTENT, DishStatus.REJECTED, OwnerOutcome.RESUBMIT),
                Arguments.of(OwnerAction.EDIT_CONTENT, DishStatus.REMOVED, OwnerOutcome.REMOVED),
                // đổi giá (FR-023): đã duyệt đổi ngay, bị từ chối là gửi lại
                Arguments.of(OwnerAction.CHANGE_PRICE, DishStatus.PENDING, OwnerOutcome.LOCKED),
                Arguments.of(OwnerAction.CHANGE_PRICE, DishStatus.APPROVED, OwnerOutcome.APPLY),
                Arguments.of(OwnerAction.CHANGE_PRICE, DishStatus.REJECTED, OwnerOutcome.RESUBMIT),
                Arguments.of(OwnerAction.CHANGE_PRICE, DishStatus.REMOVED, OwnerOutcome.REMOVED),
                // đổi danh mục (FR-020): giữ trạng thái duyệt
                Arguments.of(OwnerAction.CHANGE_CATEGORY, DishStatus.PENDING, OwnerOutcome.LOCKED),
                Arguments.of(OwnerAction.CHANGE_CATEGORY, DishStatus.APPROVED, OwnerOutcome.APPLY),
                Arguments.of(OwnerAction.CHANGE_CATEGORY, DishStatus.REJECTED, OwnerOutcome.APPLY),
                Arguments.of(OwnerAction.CHANGE_CATEGORY, DishStatus.REMOVED, OwnerOutcome.REMOVED),
                // còn/hết món (FR-024): đổi ngay, vẫn bị từ chối nếu đang bị từ chối
                Arguments.of(OwnerAction.SET_AVAILABILITY, DishStatus.PENDING, OwnerOutcome.LOCKED),
                Arguments.of(OwnerAction.SET_AVAILABILITY, DishStatus.APPROVED, OwnerOutcome.APPLY),
                Arguments.of(OwnerAction.SET_AVAILABILITY, DishStatus.REJECTED, OwnerOutcome.APPLY),
                Arguments.of(OwnerAction.SET_AVAILABILITY, DishStatus.REMOVED, OwnerOutcome.REMOVED));
    }

    @ParameterizedTest(name = "{0} khi {1} (có thay đổi) → {2}")
    @MethodSource("ownerMatrixWhenChanged")
    void ownerMatrixWhenTheValueChanges(OwnerAction action, DishStatus status, OwnerOutcome expected) {
        assertThat(DishRules.owner(action, status, true)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} khi {1} (không đổi) → UNCHANGED, trừ PENDING và REMOVED")
    @MethodSource("ownerMatrixWhenChanged")
    void aValueEqualToTheStoredOneChangesNothingExceptWhereTheStateAlreadyBlocksIt(OwnerAction action,
            DishStatus status, OwnerOutcome ignored) {
        OwnerOutcome expected = switch (status) {
            case PENDING -> OwnerOutcome.LOCKED;
            case REMOVED -> OwnerOutcome.REMOVED;
            case APPROVED, REJECTED -> OwnerOutcome.UNCHANGED;
        };
        // D32: giá trị y hệt thì 200 giữ nguyên, kể cả món REJECTED đổi đúng giá hiện tại (không gửi lại)
        assertThat(DishRules.owner(action, status, false)).isEqualTo(expected);
    }

    @ParameterizedTest
    @EnumSource(DishStatus.class)
    void deletingIsAllowedInEveryStateWhateverChanged(DishStatus status) {
        assertThat(DishRules.owner(OwnerAction.DELETE, status, true)).isEqualTo(OwnerOutcome.APPLY);
        assertThat(DishRules.owner(OwnerAction.DELETE, status, false)).isEqualTo(OwnerOutcome.APPLY);
    }

    // ===== ma trận của Admin =====

    static Stream<Arguments> adminMatrix() {
        return Stream.of(
                Arguments.of(AdminAction.APPROVE, DishStatus.PENDING, AdminOutcome.APPLY),
                Arguments.of(AdminAction.APPROVE, DishStatus.APPROVED, AdminOutcome.ALREADY_PROCESSED),
                Arguments.of(AdminAction.APPROVE, DishStatus.REJECTED, AdminOutcome.ALREADY_PROCESSED),
                Arguments.of(AdminAction.APPROVE, DishStatus.REMOVED, AdminOutcome.ALREADY_PROCESSED),
                Arguments.of(AdminAction.REJECT, DishStatus.PENDING, AdminOutcome.APPLY),
                Arguments.of(AdminAction.REJECT, DishStatus.APPROVED, AdminOutcome.ALREADY_PROCESSED),
                Arguments.of(AdminAction.REJECT, DishStatus.REJECTED, AdminOutcome.ALREADY_PROCESSED),
                Arguments.of(AdminAction.REJECT, DishStatus.REMOVED, AdminOutcome.ALREADY_PROCESSED),
                Arguments.of(AdminAction.REMOVE, DishStatus.PENDING, AdminOutcome.STATE_INVALID),
                Arguments.of(AdminAction.REMOVE, DishStatus.APPROVED, AdminOutcome.APPLY),
                Arguments.of(AdminAction.REMOVE, DishStatus.REJECTED, AdminOutcome.STATE_INVALID),
                Arguments.of(AdminAction.REMOVE, DishStatus.REMOVED, AdminOutcome.ALREADY_PROCESSED));
    }

    @ParameterizedTest(name = "Admin {0} khi {1} → {2}")
    @MethodSource("adminMatrix")
    void adminMatrix(AdminAction action, DishStatus status, AdminOutcome expected) {
        assertThat(DishRules.admin(action, status)).isEqualTo(expected);
    }

    // ===== hiển thị với khách (FR-032) =====

    @ParameterizedTest
    @EnumSource(DishStatus.class)
    void onlyAnApprovedDishThatIsNotDeletedIsVisibleToCustomers(DishStatus status) {
        assertThat(DishRules.visibleToCustomers(status, null)).isEqualTo(status == DishStatus.APPROVED);
        assertThat(DishRules.visibleToCustomers(status, T1)).isFalse();
    }

    // ===== chuyển trạng thái của Dish =====

    private static Dish newDish() {
        return Dish.submitNew(7L, 3L, "Bún bò Huế", "Nước dùng đậm", "11111111-1111-1111-1111-111111111111.png", 55_000,
                T0);
    }

    @Test
    void submitNewSetsPendingAvailableAndUsesOneInstantForAllThreeTimestamps() {
        Dish dish = newDish();

        assertThat(dish.getApprovalStatus()).isEqualTo(DishStatus.PENDING);
        assertThat(dish.isAvailable()).isTrue();
        assertThat(dish.isResubmitted()).isFalse();
        assertThat(dish.getCreatedAt()).isEqualTo(T0);
        assertThat(dish.getUpdatedAt()).isEqualTo(T0);
        assertThat(dish.getSubmittedAt()).isEqualTo(T0);
        assertThat(dish.getRestaurantId()).isEqualTo(7L);
        assertThat(dish.getCategoryId()).isEqualTo(3L);
        assertThat(dish.getPrice()).isEqualTo(55_000L);
        assertThat(dish.getReviewNote()).isNull();
        assertThat(dish.getDeletedAt()).isNull();
    }

    @Test
    void approveClearsTheOldReasonAndRecordsTheAdminAndTime() {
        Dish dish = newDish();
        dish.reject(1L, "Ảnh không rõ", T1);

        dish.approve(9L, T2);

        assertThat(dish.getApprovalStatus()).isEqualTo(DishStatus.APPROVED);
        assertThat(dish.getReviewNote()).isNull();
        assertThat(dish.getReviewedBy()).isEqualTo(9L);
        assertThat(dish.getReviewedAt()).isEqualTo(T2);
        assertThat(dish.getSubmittedAt()).isEqualTo(T0);
    }

    @Test
    void rejectStoresTheReasonTheAdminAndTime() {
        Dish dish = newDish();

        dish.reject(9L, "Ảnh không rõ", T1);

        assertThat(dish.getApprovalStatus()).isEqualTo(DishStatus.REJECTED);
        assertThat(dish.getReviewNote()).isEqualTo("Ảnh không rõ");
        assertThat(dish.getReviewedBy()).isEqualTo(9L);
        assertThat(dish.getReviewedAt()).isEqualTo(T1);
    }

    @Test
    void removeStoresTheReasonAndKeepsSubmissionData() {
        Dish dish = newDish();
        dish.approve(9L, T1);

        dish.remove(9L, "Vi phạm nguồn gốc", T2);

        assertThat(dish.getApprovalStatus()).isEqualTo(DishStatus.REMOVED);
        assertThat(dish.getReviewNote()).isEqualTo("Vi phạm nguồn gốc");
        assertThat(dish.getSubmittedAt()).isEqualTo(T0);
        assertThat(dish.isResubmitted()).isFalse();
    }

    @Test
    void resubmitGoesBackToPendingClearsTheReviewAndMarksItAsResubmitted() {
        Dish dish = newDish();
        dish.reject(9L, "Ảnh không rõ", T1);

        dish.resubmit(T2);

        assertThat(dish.getApprovalStatus()).isEqualTo(DishStatus.PENDING);
        assertThat(dish.getReviewNote()).isNull();
        assertThat(dish.getReviewedBy()).isNull();
        assertThat(dish.getReviewedAt()).isNull();
        assertThat(dish.getSubmittedAt()).isEqualTo(T2);
        assertThat(dish.isResubmitted()).isTrue();
    }

    @Test
    void resubmittedNeverGoesBackToFalse() {
        Dish dish = newDish();
        dish.reject(9L, "Lý do", T1);
        dish.resubmit(T2);
        dish.approve(9L, T2.plusSeconds(1));
        dish.remove(9L, "Lý do khác", T2.plusSeconds(2));

        assertThat(dish.isResubmitted()).isTrue();
    }

    @Test
    void softDeleteSetsTheTimeAndKeepsTheRest() {
        Dish dish = newDish();

        dish.softDelete(T1);

        assertThat(dish.getDeletedAt()).isEqualTo(T1);
        assertThat(dish.getApprovalStatus()).isEqualTo(DishStatus.PENDING);
        assertThat(dish.getName()).isEqualTo("Bún bò Huế");
    }
}
