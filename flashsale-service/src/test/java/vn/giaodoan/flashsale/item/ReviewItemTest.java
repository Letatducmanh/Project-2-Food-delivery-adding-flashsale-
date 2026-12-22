package vn.giaodoan.flashsale.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.ResultActions;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Admin duyệt hoặc từ chối đăng ký và xem đăng ký của phiên (tasks.md T040; FR-209, FR-210, FR-211; contracts/admin-api.md
 * mục 5–7). Chỉ khi đăng ký {@code PENDING} VÀ phiên {@code SCHEDULED}; từ chối kèm lý do 1–500 ký tự.
 */
class ReviewItemTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    private long sessionId;
    private long itemId;

    @BeforeEach
    void seed() {
        clock.setInstant(NOW);
        sessionId = fixtures.insertSession("Phiên", Instant.parse("2026-12-20T05:00:00Z"),
                Instant.parse("2026-12-20T06:00:00Z"), "SCHEDULED");
        itemId = fixtures.insertItem(sessionId, 901, 144, 77, 100, "PENDING");
    }

    private ResultActions approve(long id) throws Exception {
        return mvc.perform(asAdmin(post("/admin/items/" + id + "/approve")));
    }

    private ResultActions reject(long id, Object reason) throws Exception {
        return mvc.perform(asAdmin(json(post("/admin/items/" + id + "/reject"), body("reason", reason))));
    }

    private String itemStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM flash_sale_items WHERE id = ?", String.class, id);
    }

    // ----- duyệt -----

    @Test
    void approveSetsApprovedAndRecordsTheAdminAndTheTime() throws Exception {
        approve(itemId)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(itemId))
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.sessionStatus").value("SCHEDULED"))
                .andExpect(jsonPath("$.reviewedBy").value(1))
                .andExpect(jsonPath("$.reviewedAt").value(NOW.toString()))
                .andExpect(jsonPath("$.merchantId").value(77))
                .andExpect(jsonPath("$.reviewNote").doesNotExist());

        Map<String, Object> row = jdbc.queryForMap("SELECT status, reviewed_by, version FROM flash_sale_items");
        assertThat(row.get("status")).isEqualTo("APPROVED");
        assertThat(row.get("reviewed_by")).isEqualTo(1L);
        assertThat(row.get("version")).isEqualTo(1);
    }

    @Test
    void approveBodyIsOptionalEvenWithAnEmptyObject() throws Exception {
        mvc.perform(asAdmin(json(post("/admin/items/" + itemId + "/approve"), "{}"))).andExpect(status().isOk());
    }

    // ----- từ chối -----

    @Test
    void rejectSetsRejectedWithTheReason() throws Exception {
        reject(itemId, "  Giá sale quá thấp  ")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.reviewNote").value("Giá sale quá thấp"))
                .andExpect(jsonPath("$.reviewedBy").value(1));

        assertThat(itemStatus(itemId)).isEqualTo("REJECTED");
    }

    @Test
    void rejectNeedsAReasonOfOneToFiveHundredCharacters() throws Exception {
        for (Object bad : new Object[] {null, "", "   ", "a".repeat(501)}) {
            reject(itemId, bad)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors[0].field").value("reason"));
        }
        reject(itemId, "a".repeat(500)).andExpect(status().isOk());
    }

    @Test
    void rejectWithoutABodyIs400() throws Exception {
        mvc.perform(asAdmin(post("/admin/items/" + itemId + "/reject")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        assertThat(itemStatus(itemId)).isEqualTo("PENDING");
    }

    // ----- trạng thái -----

    @ParameterizedTest
    @ValueSource(strings = {"APPROVED", "REJECTED", "REMOVED"})
    void anItemThatIsNotPendingIs409AlreadyReviewedWithTheCurrentStatus(String current) throws Exception {
        long other = fixtures.insertItem(sessionId, 902, 144, 77, 10, current);

        approve(other)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_ALREADY_REVIEWED"))
                .andExpect(jsonPath("$.details.currentStatus").value(current));
        reject(other, "Lý do")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_ALREADY_REVIEWED"))
                .andExpect(jsonPath("$.details.currentStatus").value(current));

        assertThat(itemStatus(other)).isEqualTo(current);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "ENDED", "CANCELLED"})
    void aSessionThatIsNotScheduledIs409SessionNotScheduled(String sessionStatus) throws Exception {
        jdbc.update("UPDATE flash_sale_sessions SET status = ?, cancel_reason = ? WHERE id = ?", sessionStatus,
                "CANCELLED".equals(sessionStatus) ? "Hủy" : null, sessionId);

        approve(itemId)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_SCHEDULED"))
                .andExpect(jsonPath("$.details.currentStatus").value(sessionStatus));
        reject(itemId, "Lý do")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_SCHEDULED"));

        assertThat(itemStatus(itemId)).isEqualTo("PENDING");
    }

    @ParameterizedTest
    @ValueSource(strings = {"999999", "abc", "1.5"})
    void anUnknownOrNonNumericItemIdIs404ItemNotFound(String id) throws Exception {
        mvc.perform(asAdmin(post("/admin/items/" + id + "/approve")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
        mvc.perform(asAdmin(json(post("/admin/items/" + id + "/reject"), body("reason", "Lý do"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    }

    @Test
    void onlyAnAdminMayReview() throws Exception {
        mvc.perform(asMerchant(77, post("/admin/items/" + itemId + "/approve")))
                .andExpect(status().isForbidden());
        mvc.perform(post("/admin/items/" + itemId + "/approve")).andExpect(status().isUnauthorized());
        assertThat(itemStatus(itemId)).isEqualTo("PENDING");
    }

    @Test
    void thereIsNoRouteToRemoveAnApprovedItemOrToReopenAReviewedOne() throws Exception {
        mvc.perform(asAdmin(post("/admin/items/" + itemId + "/remove")))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
        mvc.perform(asAdmin(delete("/admin/items/" + itemId)))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
        assertThat(itemStatus(itemId)).isEqualTo("PENDING");
    }

    // ----- danh sách đăng ký của phiên -----

    @Test
    void theSessionsRegistrationsAreListedInAnyStatusSortedByIdWithTheAdminOnlyFields() throws Exception {
        long approved = fixtures.insertItem(sessionId, 902, 144, 78, 10, "APPROVED");
        long rejected = fixtures.insertItem(sessionId, 903, 145, 79, 10, "REJECTED");

        String response = mvc.perform(asAdmin(get("/admin/sessions/" + sessionId + "/items")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].id").value(itemId))
                .andExpect(jsonPath("$.content[0].sessionStatus").value("SCHEDULED"))
                .andExpect(jsonPath("$.content[0].merchantId").value(77))
                .andExpect(jsonPath("$.content[0].discountPercent").value(40))
                .andExpect(jsonPath("$.content[2].reviewNote").value("Lý do trong test"))
                .andReturn().getResponse().getContentAsString();

        List<Integer> ids = JsonPath.read(response, "$.content[*].id");
        assertThat(ids).containsExactly((int) itemId, (int) approved, (int) rejected);
    }

    @Test
    void theListFiltersByRegistrationStatusAndIsPaged() throws Exception {
        for (int i = 0; i < 4; i++) {
            fixtures.insertItem(sessionId, 910 + i, 144, 77, 10, "APPROVED");
        }

        mvc.perform(asAdmin(get("/admin/sessions/" + sessionId + "/items?status=APPROVED&page=1&size=3")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(1));
        mvc.perform(asAdmin(get("/admin/sessions/" + sessionId + "/items?status=PENDING")))
                .andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(asAdmin(get("/admin/sessions/" + sessionId + "/items?status=NOPE")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "ENDED", "CANCELLED"})
    void theListWorksInEverySessionStatusAndCarriesTheSessionStatus(String sessionStatus) throws Exception {
        jdbc.update("UPDATE flash_sale_sessions SET status = ?, cancel_reason = ? WHERE id = ?", sessionStatus,
                "CANCELLED".equals(sessionStatus) ? "Hủy" : null, sessionId);

        mvc.perform(asAdmin(get("/admin/sessions/" + sessionId + "/items")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].sessionStatus").value(sessionStatus));
    }

    @Test
    void listingAnUnknownSessionIs404SessionNotFound() throws Exception {
        mvc.perform(asAdmin(get("/admin/sessions/999999/items")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
        mvc.perform(asAdmin(get("/admin/sessions/abc/items")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SESSION_NOT_FOUND"));
    }
}
