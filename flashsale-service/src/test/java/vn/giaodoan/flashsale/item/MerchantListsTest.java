package vn.giaodoan.flashsale.item;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Danh sách của Merchant (tasks.md T042; FR-201, FR-207, FR-208, FR-212, FR-214; contracts/merchant-api.md mục 1, 3): phiên
 * mở đăng ký (chỉ {@code SCHEDULED}), đăng ký CỦA CHÍNH MÌNH kèm trạng thái phiên, đăng ký {@code PENDING} giữ nguyên khi
 * phiên đổi trạng thái, không trường nội bộ, không có đường sửa, xóa hay gỡ.
 */
class MerchantListsTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-18T00:00:00Z");

    private long scheduled;

    @BeforeEach
    void seed() {
        clock.setInstant(NOW);
        scheduled = fixtures.insertSession("Phiên sắp tới", Instant.parse("2026-12-20T05:00:00Z"),
                Instant.parse("2026-12-20T06:00:00Z"), "SCHEDULED");
    }

    // ----- phiên mở đăng ký -----

    @Test
    void onlyScheduledSessionsAreListedSortedByStartAndWithoutAdminOnlyFields() throws Exception {
        fixtures.insertSession("Sớm hơn", Instant.parse("2026-12-19T05:00:00Z"), Instant.parse("2026-12-19T06:00:00Z"),
                "SCHEDULED");
        fixtures.insertSession("Đang diễn ra", Instant.parse("2026-12-17T05:00:00Z"),
                Instant.parse("2026-12-17T06:00:00Z"), "ACTIVE");
        fixtures.insertSession("Đã kết thúc", Instant.parse("2026-12-10T05:00:00Z"),
                Instant.parse("2026-12-10T06:00:00Z"), "ENDED");
        fixtures.insertSession("Đã hủy", Instant.parse("2026-12-25T05:00:00Z"), Instant.parse("2026-12-25T06:00:00Z"),
                "CANCELLED");

        String response = mvc.perform(asMerchant(77, get("/merchant/sessions")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$.content[0].cancelReason").doesNotExist())
                .andExpect(jsonPath("$.content[0].version").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        List<String> names = JsonPath.read(response, "$.content[*].name");
        assertThat(names).containsExactly("Sớm hơn", "Phiên sắp tới");
        Map<String, Object> first = JsonPath.read(response, "$.content[0]");
        assertThat(first.keySet()).containsExactlyInAnyOrder("id", "name", "startAt", "endAt", "status", "createdAt",
                "updatedAt");
    }

    // ----- đăng ký của mình -----

    @Test
    void aMerchantSeesOnlyTheirOwnRegistrationsNewestFirstWithTheSessionStatusAndTheRejectionReason() throws Exception {
        long mine1 = fixtures.insertItem(scheduled, 901, 144, 77, 10, "PENDING");
        long mine2 = fixtures.insertItem(scheduled, 902, 144, 77, 10, "REJECTED");
        fixtures.insertItem(scheduled, 903, 150, 78, 10, "APPROVED");
        jdbc.update("UPDATE flash_sale_items SET created_at = created_at + interval '1 minute' WHERE id = ?", mine2);

        String response = mvc.perform(asMerchant(77, get("/merchant/items")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].id").value(mine2))
                .andExpect(jsonPath("$.content[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.content[0].reviewNote").value("Lý do trong test"))
                .andExpect(jsonPath("$.content[0].sessionStatus").value("SCHEDULED"))
                .andExpect(jsonPath("$.content[1].id").value(mine1))
                .andReturn().getResponse().getContentAsString();

        // không có trường nội bộ ở bản Merchant
        assertThat(response).doesNotContain("merchantId", "reviewedBy", "soldQuantity", "version");
        mvc.perform(asMerchant(78, get("/merchant/items")))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].dishId").value(903));
        mvc.perform(asMerchant(99, get("/merchant/items")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void theListFiltersBySession() throws Exception {
        long other = fixtures.insertSession("Phiên khác", Instant.parse("2026-12-22T05:00:00Z"),
                Instant.parse("2026-12-22T06:00:00Z"), "SCHEDULED");
        fixtures.insertItem(scheduled, 901, 144, 77, 10, "PENDING");
        long inOther = fixtures.insertItem(other, 901, 144, 77, 10, "PENDING");

        mvc.perform(asMerchant(77, get("/merchant/items?sessionId=" + other)))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(inOther));
        mvc.perform(asMerchant(77, get("/merchant/items?sessionId=abc")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "ENDED", "CANCELLED"})
    void aPendingRegistrationStaysPendingAndVisibleWhenTheSessionChangesStatus(String sessionStatus) throws Exception {
        long item = fixtures.insertItem(scheduled, 901, 144, 77, 10, "PENDING");
        jdbc.update("UPDATE flash_sale_sessions SET status = ?, cancel_reason = ? WHERE id = ?", sessionStatus,
                "CANCELLED".equals(sessionStatus) ? "Hủy" : null, scheduled);

        mvc.perform(asMerchant(77, get("/merchant/items")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(item))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].sessionStatus").value(sessionStatus));
        mvc.perform(asAdmin(get("/admin/sessions/" + scheduled + "/items")))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.content[0].sessionStatus").value(sessionStatus));
        assertThat(jdbc.queryForObject("SELECT status FROM flash_sale_items", String.class)).isEqualTo("PENDING");
    }

    @Test
    void listParametersAreValidated() throws Exception {
        for (String query : new String[] {"page=-1", "size=0", "size=101", "page=abc"}) {
            mvc.perform(asMerchant(77, get("/merchant/items?" + query)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            mvc.perform(asMerchant(77, get("/merchant/sessions?" + query)))
                    .andExpect(status().isBadRequest());
        }
    }

    // ----- vai trò -----

    @Test
    void onlyAMerchantMayCallTheMerchantPaths() throws Exception {
        mvc.perform(asAdmin(get("/merchant/sessions"))).andExpect(status().isForbidden());
        mvc.perform(asAdmin(get("/merchant/items"))).andExpect(status().isForbidden());
        mvc.perform(get("/merchant/items")).andExpect(status().isUnauthorized());
    }

    // ----- ca âm: không có đường sửa, xóa, gỡ (FR-207, FR-212) -----

    @Test
    void thereIsNoRouteToChangeOrDeleteARegistration() throws Exception {
        long item = fixtures.insertItem(scheduled, 901, 144, 77, 10, "PENDING");

        for (var request : List.of(put("/merchant/items/" + item), patch("/merchant/items/" + item),
                delete("/merchant/items/" + item), post("/merchant/items/" + item + "/cancel"),
                post("/merchant/items/" + item + "/remove"))) {
            mvc.perform(asMerchant(77, json(request, "{\"salePrice\":1000}")))
                    .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
        }
        mvc.perform(asMerchant(77, delete("/merchant/items")))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(404, 405));
        assertThat(jdbc.queryForObject("SELECT sale_price FROM flash_sale_items", Long.class)).isEqualTo(30_000L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM flash_sale_items", Integer.class)).isEqualTo(1);
    }

    @Test
    void aRejectedDishCannotBeRegisteredAgainInTheSameSessionButAnotherDishCan() throws Exception {
        fixtures.insertItem(scheduled, 901, 144, 77, 10, "REJECTED");
        RESTAURANT.putOpenRestaurant(144, "Quán", 77, 0).putSellableDish(901, 144, "Món bị từ chối", 45_000)
                .putSellableDish(902, 144, "Món khác", 45_000);

        mvc.perform(asMerchant(77, json(post("/merchant/items"), body("sessionId", scheduled, "dishId", 901,
                        "salePrice", 30_000, "totalQuantity", 5))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ITEM_ALREADY_REGISTERED"));
        mvc.perform(asMerchant(77, json(post("/merchant/items"), body("sessionId", scheduled, "dishId", 902,
                        "salePrice", 30_000, "totalQuantity", 5))))
                .andExpect(status().isCreated());
    }
}
