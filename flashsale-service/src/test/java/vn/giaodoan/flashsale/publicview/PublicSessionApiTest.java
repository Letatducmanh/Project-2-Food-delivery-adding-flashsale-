package vn.giaodoan.flashsale.publicview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import vn.giaodoan.flashsale.lifecycle.LifecycleTestBase;

/**
 * Đường công khai {@code GET /sessions} (tasks.md T068; UC05; FR-004, FR-308–FR-310, SC-007, SC-010; research.md D200;
 * contracts/public-api.md). Không cần {@code X-User-*}. Phiên {@code ACTIVE} (mọi phiên) rồi {@code SCHEDULED} (gần nhất, tối
 * đa {@code scheduled-limit} = 10); phiên {@code SCHEDULED} lấy món từ database, không đọc Redis và không có
 * {@code remaining}; phiên {@code ACTIVE} chỉ liệt kê món đã nạp (có {@code fs:stock}). Ngày dùng là năm 2030: phiên được mở
 * bằng {@code LifecycleService.runOnce(Instant)} nên khóa Redis có hạn tuyệt đối ở tương lai thật.
 */
class PublicSessionApiTest extends LifecycleTestBase {

    private static final Set<String> SESSION_FIELDS =
            Set.of("sessionId", "name", "startAt", "endAt", "status", "itemsAvailable", "items");
    private static final Set<String> ITEM_FIELDS_ACTIVE = Set.of("itemId", "restaurantId", "restaurantName", "dishId",
            "dishName", "imageUrl", "originalPrice", "salePrice", "discountPercent", "maxPerCustomer", "remaining");
    private static final Set<String> ITEM_FIELDS_SCHEDULED = Set.of("itemId", "restaurantId", "restaurantName", "dishId",
            "dishName", "imageUrl", "originalPrice", "salePrice", "discountPercent", "maxPerCustomer");
    private static final List<String> FORBIDDEN = List.of("merchantId", "createdBy", "reviewedBy", "reviewNote",
            "cancelReason", "version", "soldQuantity", "createdAt", "updatedAt");

    private String publicBody() throws Exception {
        return mvc.perform(get("/sessions")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> sessionsOf(String body) {
        return (List<Map<String, Object>>) JSON.readValue(body, Map.class).get("sessions");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> itemsOf(Map<String, Object> session) {
        return (List<Map<String, Object>>) session.get("items");
    }

    private static List<Long> idsOf(List<Map<String, Object>> sessions, String key) {
        return sessions.stream().map(s -> ((Number) s.get(key)).longValue()).toList();
    }

    /** Phiên {@code status} bắt đầu {@code 2030-01-NN} (một giờ, không chồng với phiên nào khác). */
    private long sessionOn(String status, int day, int hour) {
        Instant start = Instant.parse(String.format("2030-01-%02dT%02d:00:00Z", day, hour));
        return fixtures.insertSession("Phiên " + status + " " + day + "/" + hour, start, start.plusSeconds(1800), status);
    }

    /** Đăng ký của món {@code dishId} vào phiên {@code session} ở trạng thái {@code itemStatus}; trả mã đăng ký. */
    private long itemIn(long session, long dishId, String itemStatus) {
        RESTAURANT.putSellableDish(dishId, RESTAURANT_ID, "Món " + dishId, 50_000);
        return fixtures.insertItem(session, dishId, RESTAURANT_ID, MERCHANT, 10, itemStatus);
    }

    /** Mở phiên mặc định (đã có sẵn một đăng ký đã duyệt hoặc chưa) bằng lượt quét tại giờ bắt đầu. */
    private void openTheBaseSession() {
        lifecycle.runOnce(START);
        assertThat(statusOf(sessionId)).isEqualTo("ACTIVE");
    }

    // ----- phiên nào, thứ tự nào -----

    @Test
    void returnsEveryActiveSessionThenTheNearestScheduledOnesUpToTheLimitSortedByStart() throws Exception {
        // nạp vào lộn xộn (mã không theo thứ tự giờ) để chứng minh có sắp theo startAt
        long active2 = sessionOn("ACTIVE", 2, 3);
        long active1 = sessionOn("ACTIVE", 2, 1);
        sessionOn("ENDED", 2, 20);
        sessionOn("CANCELLED", 2, 22);
        List<Long> scheduled = new ArrayList<>();
        for (int i = 12; i >= 1; i--) {
            // 12 phiên tương lai (ngày 5..16) cộng phiên mặc định ngày 3: 13 phiên SCHEDULED, chỉ 10 sớm nhất được trả
            scheduled.add(sessionOn("SCHEDULED", 4 + i, 8));
        }

        List<Map<String, Object>> sessions = sessionsOf(publicBody());

        assertThat(sessions).hasSize(12);
        assertThat(idsOf(sessions, "sessionId").subList(0, 2)).containsExactly(active1, active2);
        assertThat(sessions.subList(0, 2)).extracting(s -> s.get("status")).containsOnly("ACTIVE");
        assertThat(sessions.subList(2, 12)).extracting(s -> s.get("status")).containsOnly("SCHEDULED");
        // phiên mặc định (ngày 3) rồi chín phiên sớm nhất trong số 12 phiên thêm (ngày 5..13)
        List<Long> expectedScheduled = new ArrayList<>();
        expectedScheduled.add(sessionId);
        List<Long> byStartAscending = new ArrayList<>(scheduled);
        java.util.Collections.reverse(byStartAscending);
        expectedScheduled.addAll(byStartAscending.subList(0, 9));
        assertThat(idsOf(sessions, "sessionId").subList(2, 12)).containsExactlyElementsOf(expectedScheduled);
        assertThat(sessions).extracting(s -> s.get("status")).doesNotContain("ENDED", "CANCELLED");
    }

    @Test
    void emptyDatabaseGivesAnEmptyListNotAnError() throws Exception {
        jdbc.update("DELETE FROM flash_sale_sessions");

        mvc.perform(get("/sessions")).andExpect(status().isOk()).andExpect(jsonPath("$.sessions").isEmpty())
                .andExpect(jsonPath("$.serverTime").value("2030-01-01T00:00:00Z"));
    }

    // ----- phiên SCHEDULED: từ database, không đọc Redis -----

    @Test
    void aScheduledSessionListsEveryApprovedRegistrationFromTheDatabaseWithoutRemainingEvenIfRedisIsDown()
            throws Exception {
        long second = itemIn(sessionId, 902, "APPROVED");
        long first = itemIn(sessionId, 901, "APPROVED");
        itemIn(sessionId, 903, "PENDING");
        itemIn(sessionId, 904, "REJECTED");
        itemIn(sessionId, 905, "REMOVED");
        jdbc.update("UPDATE flash_sale_items SET dish_image_url = ? WHERE id = ?",
                "/api/restaurant-service/dishes/901/image", first);
        pauseRedis();

        List<Map<String, Object>> sessions = sessionsOf(publicBody());

        assertThat(sessions).hasSize(1);
        Map<String, Object> session = sessions.get(0);
        assertThat(session).containsEntry("status", "SCHEDULED").containsEntry("itemsAvailable", true);
        List<Map<String, Object>> items = itemsOf(session);
        assertThat(items).extracting(i -> ((Number) i.get("itemId")).longValue())
                .as("chỉ APPROVED, sắp theo mã tăng dần").containsExactly(Math.min(first, second), Math.max(first, second));
        for (Map<String, Object> item : items) {
            assertThat(item.keySet()).isEqualTo(ITEM_FIELDS_SCHEDULED);
            assertThat(item).doesNotContainKey("remaining");
        }
        Map<String, Object> firstItem = items.stream()
                .filter(i -> ((Number) i.get("itemId")).longValue() == first).findFirst().orElseThrow();
        assertThat(firstItem).containsEntry("imageUrl", "/api/restaurant-service/dishes/901/image")
                .containsEntry("dishId", 901).containsEntry("restaurantId", (int) RESTAURANT_ID)
                .containsEntry("originalPrice", 50_000).containsEntry("salePrice", 30_000)
                .containsEntry("discountPercent", 40).containsEntry("maxPerCustomer", 1);
    }

    @Test
    void discountPercentIsTheFloorOfTheReduction() throws Exception {
        long item = itemIn(sessionId, 901, "APPROVED");
        // (50000 - 33333) * 100 / 50000 = 33.334, phần nguyên là 33 (không làm tròn lên)
        jdbc.update("UPDATE flash_sale_items SET sale_price = 33333 WHERE id = ?", item);

        assertThat(itemsOf(sessionsOf(publicBody()).get(0)).get(0)).containsEntry("discountPercent", 33);
    }

    // ----- phiên ACTIVE: chỉ món đã nạp -----

    @Test
    void anActiveSessionListsOnlyTheItemsLoadedIntoRedisWithTheirRemainingSlots() throws Exception {
        long loaded1 = approvedItem(901, 10);
        long loaded2 = approvedItem(902, 7);
        long skipped = approvedItem(903, 5);
        RESTAURANT.removeDish(903); // món đã bị xóa ở restaurant-service: bị bỏ qua lúc nạp, đăng ký vẫn APPROVED
        itemIn(sessionId, 904, "PENDING");
        openTheBaseSession();
        assertThat(redis.hasKey("fs:stock:" + skipped)).isFalse();

        List<Map<String, Object>> sessions = sessionsOf(publicBody());

        assertThat(sessions).hasSize(1);
        Map<String, Object> active = sessions.get(0);
        assertThat(active).containsEntry("status", "ACTIVE").containsEntry("itemsAvailable", true);
        assertThat(itemsOf(active)).extracting(i -> ((Number) i.get("itemId")).longValue())
                .containsExactly(loaded1, loaded2);
        assertThat(itemsOf(active)).extracting(i -> i.get("remaining")).containsExactly(10, 7);
        for (Map<String, Object> item : itemsOf(active)) {
            assertThat(item.keySet()).isEqualTo(ITEM_FIELDS_ACTIVE);
        }
    }

    @Test
    void remainingFollowsRedisAndZeroOrNegativeStillListsTheItemAsZero() throws Exception {
        long item1 = approvedItem(901, 10);
        long item2 = approvedItem(902, 10);
        long item3 = approvedItem(903, 10);
        openTheBaseSession();
        redis.opsForValue().set("fs:stock:" + item1, "3");
        redis.opsForValue().set("fs:stock:" + item2, "0");
        redis.opsForValue().set("fs:stock:" + item3, "-4");

        List<Map<String, Object>> items = itemsOf(sessionsOf(publicBody()).get(0));

        assertThat(items).extracting(i -> ((Number) i.get("itemId")).longValue()).containsExactly(item1, item2, item3);
        assertThat(items).extracting(i -> i.get("remaining")).as("0 vẫn liệt kê, âm quy về 0")
                .containsExactly(3, 0, 0);
    }

    // ----- hình dạng phản hồi -----

    @Test
    void serverTimeIsIsoUtcAndTheResponseIsNeverCached() throws Exception {
        clock.setInstant(Instant.parse("2030-01-01T04:59:58Z"));

        mvc.perform(get("/sessions")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.serverTime").value("2030-01-01T04:59:58Z"));
    }

    @Test
    void theBodyHasNoForbiddenFieldAndExposesOnlyThePublicIds() throws Exception {
        approvedItem(901, 10);
        itemIn(sessionId, 902, "PENDING");
        jdbc.update("UPDATE flash_sale_items SET review_note = 'ghi chú nội bộ', reviewed_by = 1 WHERE session_id = ?",
                sessionId);
        long later = sessionOn("SCHEDULED", 6, 8);
        itemIn(later, 905, "APPROVED");
        long cancelled = sessionOn("CANCELLED", 7, 8);
        openTheBaseSession(); // phiên mặc định ACTIVE, phiên `later` SCHEDULED

        String body = publicBody();

        for (String field : FORBIDDEN) {
            assertThat(body).as("không có trường %s", field).doesNotContain("\"" + field + "\"");
        }
        assertThat(body).doesNotContain("ghi chú nội bộ").doesNotContain("Hủy trong test");
        List<Map<String, Object>> sessions = sessionsOf(body);
        assertThat(sessions).hasSize(2);
        for (Map<String, Object> session : sessions) {
            assertThat(session.keySet()).isEqualTo(SESSION_FIELDS);
            for (Map<String, Object> item : itemsOf(session)) {
                assertThat(item).containsKeys("itemId", "restaurantId", "dishId").doesNotContainKey("status");
            }
        }
        assertThat(idsOf(sessions, "sessionId")).doesNotContain(cancelled);
    }

    // ----- chỉ đọc -----

    @Test
    void theRequestWritesNothingToRedis() throws Exception {
        approvedItem(901, 10);
        approvedItem(902, 10);
        openTheBaseSession();
        Map<String, String> before = redisSnapshot();
        assertThat(before).isNotEmpty();

        publicBody();
        publicBody();

        assertThat(redisSnapshot()).isEqualTo(before);
    }

    /** Mã khóa {@code fs:*} → nội dung tuần tự hóa (lệnh {@code DUMP}) và thời gian còn sống; để so trước và sau. */
    private Map<String, String> redisSnapshot() {
        Map<String, String> snapshot = new TreeMap<>();
        for (String key : fsKeys()) {
            snapshot.put(key, Base64.getEncoder().encodeToString(redis.dump(key)) + "|" + expireTimeMillis(key));
        }
        return snapshot;
    }

    // ----- phương thức và đường dẫn -----

    @Test
    void headIsValidAndTheOtherMethodsGet405() throws Exception {
        mvc.perform(head("/sessions")).andExpect(status().isOk());
        mvc.perform(post("/sessions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(put("/sessions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(delete("/sessions")).andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
        mvc.perform(patch("/sessions").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed()).andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    void aSessionIdInThePathIsNotARoute() throws Exception {
        mvc.perform(get("/sessions/1")).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void identityHeadersAreNeitherRequiredNorRead() throws Exception {
        mvc.perform(get("/sessions").header("X-User-Id", "không-phải-số").header("X-User-Roles", "?"))
                .andExpect(status().isOk());
        mvc.perform(get("/sessions")).andExpect(status().isOk());
    }
}
