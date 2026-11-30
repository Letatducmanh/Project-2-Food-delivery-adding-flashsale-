package vn.giaodoan.restaurant.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.transaction.IllegalTransactionStateException;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.menu.Dish;
import vn.giaodoan.restaurant.menu.DishStatus;
import vn.giaodoan.restaurant.outbox.DishEventWriter;
import vn.giaodoan.restaurant.outbox.OutboxEventRepository;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * US2, FR-033, FR-034 và contracts/restaurant-events.md: duyệt hoặc từ chối món ghi ĐÚNG MỘT sự kiện vào
 * {@code outbox_events} trong CÙNG giao dịch với đổi trạng thái; mọi thao tác khác và mọi thao tác thất bại không ghi gì.
 * Lỗi được chèn ở cả hai phía của giao dịch: ghi sự kiện lỗi thì món không đổi, và đổi trạng thái lỗi thì không còn sự
 * kiện.
 */
class DishEventTest extends MenuIntegrationTest {

    private static final String SIMULATED = "mô phỏng: không ghi được sự kiện";

    @MockitoSpyBean
    DishEventWriter writer;

    @MockitoSpyBean
    OutboxEventRepository outbox;

    private Restaurant restaurant;

    /**
     * Spy nằm BÊN TRONG proxy giao dịch của writer. Stub phải đặt trên đối tượng đích: gọi {@code when(proxy)} sẽ chạy
     * advice {@code MANDATORY} ngay lúc stub (không có giao dịch) trước khi tới được spy.
     */
    private DishEventWriter writerTarget() {
        return AopTestUtils.getUltimateTargetObject(writer);
    }

    private Dish pendingDish() {
        restaurant = approvedRestaurantOf(OWNER);
        return dishes().dish(restaurant.getId()).name("Bún bò Huế").create();
    }

    private Map<String, Object> onlyEvent() {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id::text AS id, aggregate_type, aggregate_id, "
                + "event_type, topic, payload::text AS payload, status, retry_count, last_error, sent_at, created_at "
                + "FROM outbox_events");
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    private JsonNode assertEventRow(Map<String, Object> row, Dish dish, String eventType) {
        assertThat(row.get("aggregate_type")).isEqualTo("Dish");
        assertThat(row.get("aggregate_id")).isEqualTo(String.valueOf(dish.getId()));
        assertThat(row.get("event_type")).isEqualTo(eventType);
        assertThat(row.get("topic")).isEqualTo("restaurant-events");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
        assertThat(row.get("sent_at")).isNull();
        JsonNode payload = JSON.readTree((String) row.get("payload"));
        assertThat(payload.get("eventId").asString()).as("id của hàng bằng eventId").isEqualTo(row.get("id"));
        assertThat(payload.get("dishId").asLong()).isEqualTo(dish.getId());
        assertThat(payload.get("restaurantId").asLong()).isEqualTo(restaurant.getId());
        assertThat(payload.get("ownerId").asLong()).isEqualTo(OWNER);
        assertThat(payload.get("dishName").asString()).isEqualTo("Bún bò Huế");
        Instant occurredAt = Instant.parse(payload.get("occurredAt").asString());
        assertThat(occurredAt).as("occurredAt bằng reviewed_at")
                .isEqualTo(instant(dishRow(dish.getId()).get("reviewed_at")));
        assertThat(instant(row.get("created_at"))).as("created_at bằng occurredAt").isEqualTo(occurredAt);
        return payload;
    }

    // ----- đúng một sự kiện -----

    @Test
    void approvingWritesExactlyOneDishApprovedRow() {
        Dish dish = pendingDish();

        assertThat(approveDish(dish.getId(), admin()).status()).isEqualTo(200);

        JsonNode payload = assertEventRow(onlyEvent(), dish, "DishApproved");
        assertThat(propertyNames(payload)).containsExactlyInAnyOrder("eventId", "dishId", "restaurantId", "ownerId",
                "dishName", "occurredAt");
    }

    @Test
    void rejectingWritesExactlyOneDishRejectedRowWithTheTrimmedReason() {
        Dish dish = pendingDish();

        assertThat(rejectDish(dish.getId(), "  Ảnh món không rõ  ", admin()).status()).isEqualTo(200);

        JsonNode payload = assertEventRow(onlyEvent(), dish, "DishRejected");
        assertThat(propertyNames(payload)).containsExactlyInAnyOrder("eventId", "dishId", "restaurantId", "ownerId",
                "dishName", "reason", "occurredAt");
        assertThat(payload.get("reason").asString()).isEqualTo("Ảnh món không rõ")
                .isEqualTo(dishRow(dish.getId()).get("review_note"));
    }

    @Test
    void thePayloadHasNoPriceDescriptionImageKeyOrPhone() {
        Dish dish = pendingDish();

        approveDish(dish.getId(), admin());

        String payload = (String) onlyEvent().get("payload");
        assertThat(payload).doesNotContain("55000").doesNotContain("Mô tả món thử").doesNotContain(dish.getImageKey())
                .doesNotContain(dishImagesDir().toString()).doesNotContain("0901234567");
    }

    @Test
    void eachDecisionWritesItsOwnEventWithAFreshId() {
        Dish first = pendingDish();
        Dish second = dishes().dish(restaurant.getId()).create();

        approveDish(first.getId(), admin());
        rejectDish(second.getId(), "Không đạt", admin());

        List<Map<String, Object>> rows = dishOutboxRows();
        assertThat(rows).extracting(r -> r.get("aggregate_id"))
                .containsExactly(String.valueOf(first.getId()), String.valueOf(second.getId()));
        assertThat(rows).extracting(r -> String.valueOf(r.get("id"))).doesNotHaveDuplicates();
        assertThat(rows).extracting(r -> r.get("event_type")).containsExactly("DishApproved", "DishRejected");
    }

    // ----- hoàn tác: cả hai cùng tồn tại hoặc cùng không -----

    private void assertRolledBackAndRetryWorks(Dish dish, Object before, Response response, boolean approve) {
        assertError(response, 500, "INTERNAL_ERROR");
        assertThat(response.text()).doesNotContain(SIMULATED).doesNotContain("DataAccess");
        assertThat(TableDump.take(jdbc)).as("không đổi gì ở restaurants, giấy tờ, outbox").isEqualTo(before);
        Map<String, Object> row = dishRow(dish.getId());
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(row.get("reviewed_at")).isNull();
        assertThat(row.get("review_note")).isNull();
        assertThat(row.get("version")).isEqualTo(0);
        assertThat(outboxCount()).isZero();

        Mockito.reset(writerTarget(), outbox);
        Response retry = approve ? approveDish(dish.getId(), admin()) : rejectDish(dish.getId(), "Không đạt", admin());
        assertThat(retry.status()).as(retry.text()).isEqualTo(200);
        assertThat(outboxCount()).isEqualTo(1);
    }

    @Test
    void ifTheEventWriterFailsOnApproveTheDishStaysPending() {
        Dish dish = pendingDish();
        var before = TableDump.take(jdbc);
        doThrow(new DataAccessResourceFailureException(SIMULATED)).when(writerTarget()).writeApproved(any(), any(), any());

        Response response = approveDish(dish.getId(), admin());

        assertRolledBackAndRetryWorks(dish, before, response, true);
    }

    @Test
    void ifTheEventWriterFailsOnRejectTheDishStaysPending() {
        Dish dish = pendingDish();
        var before = TableDump.take(jdbc);
        doThrow(new DataAccessResourceFailureException(SIMULATED)).when(writerTarget()).writeRejected(any(), any(), any(),
                any());

        Response response = rejectDish(dish.getId(), "Không đạt", admin());

        assertRolledBackAndRetryWorks(dish, before, response, false);
    }

    @Test
    void ifSavingTheOutboxRowFailsTheDishStaysPending() {
        Dish dish = pendingDish();
        var before = TableDump.take(jdbc);
        doThrow(new DataAccessResourceFailureException(SIMULATED)).when(outbox).save(any());

        Response response = approveDish(dish.getId(), admin());

        assertRolledBackAndRetryWorks(dish, before, response, true);
    }

    /**
     * Lỗi xảy ra BÊN TRONG ranh giới của writer (sau khi sự kiện đã {@code INSERT}, trước khi writer trả về): chứng minh
     * sự kiện đã chèn rollback cùng đổi trạng thái. KHÔNG phát hiện được writer chạy ở giao dịch riêng (ví dụ
     * {@code REQUIRES_NEW}), vì khi đó giao dịch riêng cũng rollback theo lỗi này. Ca lỗi xảy ra SAU khi writer đã trả về
     * do {@link #ifUpdatingTheDishFailsInTheDatabaseNoEventSurvives} (trigger PostgreSQL) đảm nhận.
     */
    @Test
    void anInsertedEventIsRolledBackWhenTheFailureHappensInsideTheWriterBoundary() {
        Dish dish = pendingDish();
        var before = TableDump.take(jdbc);
        // ghi sự kiện THẬT, ép INSERT xuống cơ sở dữ liệu, rồi mới ném lỗi: sự kiện phải biến mất cùng đổi trạng thái
        doAnswer(invocation -> {
            invocation.callRealMethod();
            outbox.flush();
            throw new DataAccessResourceFailureException(SIMULATED);
        }).when(writerTarget()).writeApproved(any(), any(), any());

        Response response = approveDish(dish.getId(), admin());

        assertRolledBackAndRetryWorks(dish, before, response, true);
    }

    @Test
    void ifUpdatingTheDishFailsInTheDatabaseNoEventSurvives() {
        Dish dish = pendingDish();
        var before = TableDump.take(jdbc);
        jdbc.execute("CREATE OR REPLACE FUNCTION test_fail_dish_update() RETURNS trigger AS $$ BEGIN "
                + "RAISE EXCEPTION 'mô phỏng: PostgreSQL từ chối cập nhật món'; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER trg_test_fail_dish_update BEFORE UPDATE ON dishes FOR EACH ROW "
                + "EXECUTE FUNCTION test_fail_dish_update()");
        Response response;
        try {
            response = approveDish(dish.getId(), admin());
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS trg_test_fail_dish_update ON dishes");
            jdbc.execute("DROP FUNCTION IF EXISTS test_fail_dish_update()");
        }

        assertRolledBackAndRetryWorks(dish, before, response, true);
    }

    @Test
    void theWriterCannotBeCalledOutsideATransaction() {
        Dish dish = pendingDish();

        assertThatThrownBy(() -> writer.writeApproved(dish, restaurant, Instant.now()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> writer.writeRejected(dish, restaurant, "Không đạt", Instant.now()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(outboxCount()).isZero();
    }

    // ----- thao tác không ghi sự kiện -----

    @Test
    void aBlockedOrFailedDecisionWritesNoEvent() {
        Dish pending = pendingDish();
        long rid = restaurant.getId();
        Dish approved = dishes().dish(rid).status(DishStatus.APPROVED).create();
        Dish deleted = dishes().dish(rid).deleted(Instant.now()).create();

        assertThat(approveDish(approved.getId(), admin()).status()).isEqualTo(409);
        assertThat(rejectDish(approved.getId(), "Không đạt", admin()).status()).isEqualTo(409);
        assertThat(rejectDish(pending.getId(), "   ", admin()).status()).isEqualTo(400);
        assertThat(approveDish(deleted.getId(), admin()).status()).isEqualTo(404);
        assertThat(approveDish(987_654_321L, admin()).status()).isEqualTo(404);
        assertThat(approveDish(pending.getId(), owner()).status()).isEqualTo(403);
        assertThat(approveDish(pending.getId(), Identity.anonymous()).status()).isEqualTo(401);

        assertThat(outboxCount()).isZero();
        verify(writerTarget(), never()).writeApproved(any(), any(), any());
        verify(writerTarget(), never()).writeRejected(any(), any(), any(), any());
    }

    @Test
    void theOwnersOwnOperationsWriteNoEvent() {
        approvedRestaurantOf(OWNER);

        createDish(owner(), RestaurantRequests.validDish());
        get(MENU_DISHES, owner());

        assertThat(outboxCount()).isZero();
    }

    @Test
    void readingTheQueueAndTheDetailWritesNoEvent() {
        Dish dish = pendingDish();

        get(ADMIN_DISHES + "/pending", admin());
        get(adminDishUrl(dish.getId()), admin());
        get(adminDishUrl(dish.getId()) + "/image", admin());

        assertThat(outboxCount()).isZero();
    }
}
