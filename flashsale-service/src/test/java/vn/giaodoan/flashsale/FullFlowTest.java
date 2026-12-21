package vn.giaodoan.flashsale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vn.giaodoan.flashsale.lifecycle.LifecycleService;
import vn.giaodoan.flashsale.lifecycle.LifecycleSummary;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Luồng trọn vẹn từ đầu đến cuối qua MockMvc, PostgreSQL 16 và Redis 8 thật, restaurant-service giả và đồng hồ chỉnh được
 * (tasks.md T070A; SC-009 tự động, SC-007, SC-012): Admin tạo phiên; Merchant đăng ký hai món; Admin duyệt một và từ chối
 * một; vào cửa sổ nạp thì {@code runOnce} nạp; tới {@code start_at} thì {@code runOnce} mở; khách (không header danh tính)
 * thấy phiên {@code ACTIVE} với món đã duyệt kèm {@code remaining} đúng; tới {@code end_at} thì {@code runOnce} đóng và
 * phiên biến mất khỏi danh sách; đúng một dòng outbox {@code FlashSaleSessionStarted}. Không {@code Thread.sleep}: giờ do đối số
 * của {@link LifecycleService#runOnce(Instant)} điều khiển; ngày dùng là năm 2030 vì hạn khóa Redis tính theo đồng hồ thật.
 */
class FullFlowTest extends FlashSaleIntegrationTest {

    private static final Instant NOW = Instant.parse("2030-01-01T00:00:00Z");
    private static final Instant START = Instant.parse("2030-01-03T05:00:00Z");
    private static final Instant END = Instant.parse("2030-01-03T06:00:00Z");
    private static final long MERCHANT = 77;
    private static final long RESTAURANT_ID = 144;

    @Autowired
    private LifecycleService lifecycle;

    private long idOf(String responseBody) {
        return ((Number) JsonPath.read(responseBody, "$.id")).longValue();
    }

    private long register(long dishId, int salePrice, int quantity, int maxPerCustomer) throws Exception {
        String response = mvc.perform(asMerchant(MERCHANT, json(post("/merchant/items"), body("sessionId", sessionId,
                        "dishId", dishId, "salePrice", salePrice, "totalQuantity", quantity,
                        "maxPerCustomer", maxPerCustomer))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return idOf(response);
    }

    private long sessionId;

    @Test
    void fromCreatingTheSessionToItsEndOnlyTheApprovedItemIsSoldAndOneEventIsWritten() throws Exception {
        clock.setInstant(NOW);
        RESTAURANT.putOpenRestaurant(RESTAURANT_ID, "Bún Chả Hàng Mành", MERCHANT, 15_000)
                .putSellableDish(901, RESTAURANT_ID, "Bún chả", 45_000)
                .putSellableDish(902, RESTAURANT_ID, "Nem rán", 30_000);

        // 1. Admin tạo phiên
        String created = mvc.perform(asAdmin(json(post("/admin/sessions"),
                        body("name", "Flash Sale trưa 12h", "startAt", START.toString(), "endAt", END.toString()))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        sessionId = idOf(created);

        // 2. Merchant đăng ký hai món; 3. Admin duyệt một, từ chối một
        long approved = register(901, 29_000, 100, 2);
        long rejected = register(902, 20_000, 50, 1);
        mvc.perform(asAdmin(post("/admin/items/" + approved + "/approve"))).andExpect(status().isOk());
        mvc.perform(asAdmin(json(post("/admin/items/" + rejected + "/reject"), body("reason", "Giá chưa phù hợp"))))
                .andExpect(status().isOk());

        // khách chưa thấy gì từ Redis, phiên SCHEDULED hiện món đã duyệt từ database, không có remaining
        mvc.perform(get("/sessions")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions.length()").value(1))
                .andExpect(jsonPath("$.sessions[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$.sessions[0].items.length()").value(1))
                .andExpect(jsonPath("$.sessions[0].items[0].itemId").value(approved))
                .andExpect(jsonPath("$.sessions[0].items[0].remaining").doesNotExist());
        assertThat(fsKeys()).isEmpty();

        // 4. ngoài cửa sổ nạp thì chưa nạp; trong cửa sổ (5 phút trước giờ bắt đầu) thì nạp
        LifecycleSummary tooEarly = lifecycle.runOnce(START.minus(Duration.ofMinutes(6)));
        assertThat(tooEarly.loaded()).isZero();
        assertThat(fsKeys()).isEmpty();
        LifecycleSummary preload = lifecycle.runOnce(START.minus(Duration.ofMinutes(4)));
        assertThat(preload.loaded()).isEqualTo(1);
        assertThat(redis.opsForValue().get("fs:stock:" + approved)).isEqualTo("100");
        assertThat(redis.hasKey("fs:stock:" + rejected)).as("món bị từ chối không được nạp").isFalse();
        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("SCHEDULED");
        assertThat(fixtures.outboxCount()).isZero();

        // 5. tới start_at thì mở, ghi đúng một dòng outbox
        LifecycleSummary open = lifecycle.runOnce(START);
        assertThat(open.opened()).isEqualTo(1);
        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("ACTIVE");
        List<Map<String, Object>> outbox = fixtures.outboxRows();
        assertThat(outbox).hasSize(1);
        assertThat(outbox.get(0)).containsEntry("event_type", "FlashSaleSessionStarted")
                .containsEntry("aggregate_id", Long.toString(sessionId)).containsEntry("status", "PENDING");

        // 6. khách (không header danh tính) thấy phiên ACTIVE với món đã duyệt kèm remaining đúng
        clock.setInstant(START.plusSeconds(1));
        mvc.perform(get("/sessions")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sessions.length()").value(1))
                .andExpect(jsonPath("$.sessions[0].sessionId").value(sessionId))
                .andExpect(jsonPath("$.sessions[0].status").value("ACTIVE"))
                .andExpect(jsonPath("$.sessions[0].itemsAvailable").value(true))
                .andExpect(jsonPath("$.sessions[0].items.length()").value(1))
                .andExpect(jsonPath("$.sessions[0].items[0].itemId").value(approved))
                .andExpect(jsonPath("$.sessions[0].items[0].dishId").value(901))
                .andExpect(jsonPath("$.sessions[0].items[0].restaurantId").value(RESTAURANT_ID))
                .andExpect(jsonPath("$.sessions[0].items[0].salePrice").value(29_000))
                .andExpect(jsonPath("$.sessions[0].items[0].discountPercent").value(35))
                .andExpect(jsonPath("$.sessions[0].items[0].remaining").value(100));
        redis.opsForValue().set("fs:stock:" + approved, "42"); // một phần suất đã bán (việc của spec 014)
        mvc.perform(get("/sessions")).andExpect(jsonPath("$.sessions[0].items[0].remaining").value(42));

        // một lượt quét nữa giữa phiên không đổi gì, không ghi thêm outbox
        assertThat(lifecycle.runOnce(START.plus(Duration.ofMinutes(30))).hadWork()).isFalse();
        assertThat(fixtures.outboxCount()).isEqualTo(1);

        // 7. tới end_at thì đóng; danh sách khách không còn phiên; không đụng khóa Redis, vẫn đúng một dòng outbox
        LifecycleSummary close = lifecycle.runOnce(END);
        assertThat(close.closed()).isEqualTo(1);
        assertThat(fixtures.sessionStatus(sessionId)).isEqualTo("ENDED");
        clock.setInstant(END.plusSeconds(1));
        mvc.perform(get("/sessions")).andExpect(status().isOk()).andExpect(jsonPath("$.sessions").isEmpty());
        assertThat(redis.opsForValue().get("fs:stock:" + approved)).isEqualTo("42");
        assertThat(fixtures.outboxCount()).isEqualTo(1);
    }
}
