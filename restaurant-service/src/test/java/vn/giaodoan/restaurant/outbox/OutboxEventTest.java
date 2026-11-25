package vn.giaodoan.restaurant.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static vn.giaodoan.restaurant.document.DocumentStatus.APPROVED;
import static vn.giaodoan.restaurant.document.DocumentStatus.PENDING;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.util.ReflectionUtils;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.AdminIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantFixtures.Created;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.TableDump;

/**
 * SC-004 và contracts/restaurant-events.md: sự kiện {@code RestaurantApproved} / {@code RestaurantRejected} chỉ được ghi
 * vào {@code outbox_events}, cùng giao dịch với đổi trạng thái hồ sơ, và không ở bất kỳ chỗ nào khác.
 *
 * <p>Phủ: FR-037 (duyệt ghi đúng một {@code RestaurantApproved} cùng giao dịch), FR-038 (từ chối ghi đúng một
 * {@code RestaurantRejected}; mọi thao tác khác không ghi sự kiện), FR-039 (không phát lên Kafka: không {@code @Scheduled},
 * không {@code spring-kafka}); SC-004 (100% duyệt hoặc từ chối thành công có đúng một sự kiện, 100% thao tác thất bại hoặc bị
 * chặn không có sự kiện, kể cả khi ghi sự kiện lỗi thì hồ sơ không đổi). Lỗi chèn vào {@code OutboxEventRepository}
 * bằng {@code @MockitoSpyBean} bọc quanh repository thật (phần còn lại chạy thật). Kỳ vọng lấy từ
 * contracts/restaurant-events.md mục 1 đến 4 và spec.md.
 */
class OutboxEventTest extends AdminIntegrationTest {

    private static final Instant T0 = Instant.parse("2026-11-21T09:00:00Z");
    private static final String SIMULATED_FAILURE = "mô phỏng: không ghi được sự kiện";

    @MockitoSpyBean
    OutboxEventRepository outbox;

    @Autowired
    ApplicationContext context;

    private Created readyToApprove(long owner) {
        return fixtures().restaurant(owner).name("Quán Bún Bò Cô Ba").createdAt(T0).license(APPROVED)
                .safetyCertificate(APPROVED).create();
    }

    private List<Map<String, Object>> events() {
        return jdbc.queryForList("SELECT id::text AS id, aggregate_type, aggregate_id, event_type, topic, "
                + "payload::text AS payload, status, retry_count, last_error, sent_at, created_at "
                + "FROM outbox_events ORDER BY created_at, id");
    }

    private Instant reviewedAt(long restaurantId) {
        return jdbc.queryForObject("SELECT reviewed_at FROM restaurants WHERE id = ?", OffsetDateTime.class,
                restaurantId).toInstant();
    }

    private void failEveryOutboxWrite() {
        doAnswer(invocation -> {
            throw new DataAccessResourceFailureException(SIMULATED_FAILURE);
        }).when(outbox).save(any());
        doAnswer(invocation -> {
            throw new DataAccessResourceFailureException(SIMULATED_FAILURE);
        }).when(outbox).saveAndFlush(any());
        doAnswer(invocation -> {
            throw new DataAccessResourceFailureException(SIMULATED_FAILURE);
        }).when(outbox).saveAll(any());
        doAnswer(invocation -> {
            throw new DataAccessResourceFailureException(SIMULATED_FAILURE);
        }).when(outbox).saveAllAndFlush(any());
    }

    // ----- duyệt: RestaurantApproved -----

    @Test
    void approvingWritesExactlyOneRestaurantApprovedRowWithTheDocumentedColumns() {
        long id = readyToApprove(42).restaurant().getId();
        Instant before = Instant.now().minusSeconds(10);

        Response response = approveRestaurant(id, admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        List<Map<String, Object>> rows = events();
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("aggregate_type")).isEqualTo("Restaurant");
        assertThat(row.get("aggregate_id")).isEqualTo(String.valueOf(id));
        assertThat(row.get("event_type")).isEqualTo("RestaurantApproved");
        assertThat(row.get("topic")).isEqualTo("restaurant-events");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
        assertThat(row.get("sent_at")).isNull();
        assertThat(((java.sql.Timestamp) row.get("created_at")).toInstant()).isAfter(before)
                .isBefore(Instant.now().plusSeconds(10));
    }

    @Test
    void theApprovedPayloadHasExactlyTheDocumentedFields() {
        Created created = readyToApprove(42);
        long id = created.restaurant().getId();

        assertThat(approveRestaurant(id, admin()).status()).isEqualTo(200);

        Map<String, Object> row = events().get(0);
        JsonNode payload = JSON.readTree((String) row.get("payload"));
        assertThat(propertyNames(payload)).isEqualTo(Set.of("eventId", "restaurantId", "ownerId", "restaurantName",
                "occurredAt"));
        assertThat(payload.get("eventId").asString()).as("eventId bằng id của hàng").isEqualTo(row.get("id"));
        assertThat(payload.get("restaurantId").asLong()).isEqualTo(id);
        assertThat(payload.get("ownerId").asLong()).isEqualTo(42);
        assertThat(payload.get("restaurantName").asString()).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(Instant.parse(payload.get("occurredAt").asString())).as("occurredAt bằng reviewed_at")
                .isEqualTo(reviewedAt(id));
    }

    // ----- từ chối: RestaurantRejected -----

    @Test
    void rejectingWritesExactlyOneRestaurantRejectedRowWithTheReason() {
        long id = readyToApprove(42).restaurant().getId();

        Response response = rejectRestaurant(id, reasonJson("  Địa chỉ không khớp giấy phép  "), admin());

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        List<Map<String, Object>> rows = events();
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("aggregate_type")).isEqualTo("Restaurant");
        assertThat(row.get("aggregate_id")).isEqualTo(String.valueOf(id));
        assertThat(row.get("event_type")).isEqualTo("RestaurantRejected");
        assertThat(row.get("topic")).isEqualTo("restaurant-events");
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(((Number) row.get("retry_count")).intValue()).isZero();
        assertThat(row.get("last_error")).isNull();
        assertThat(row.get("sent_at")).isNull();
        JsonNode payload = JSON.readTree((String) row.get("payload"));
        assertThat(propertyNames(payload)).isEqualTo(Set.of("eventId", "restaurantId", "ownerId", "restaurantName",
                "reason", "occurredAt"));
        assertThat(payload.get("eventId").asString()).isEqualTo(row.get("id"));
        assertThat(payload.get("restaurantId").asLong()).isEqualTo(id);
        assertThat(payload.get("ownerId").asLong()).isEqualTo(42);
        assertThat(payload.get("restaurantName").asString()).isEqualTo("Quán Bún Bò Cô Ba");
        assertThat(payload.get("reason").asString()).as("lý do đã bỏ khoảng trắng hai đầu")
                .isEqualTo("Địa chỉ không khớp giấy phép");
        assertThat(Instant.parse(payload.get("occurredAt").asString())).isEqualTo(reviewedAt(id));
    }

    @Test
    void eachSuccessfulDecisionWritesItsOwnEventWithAFreshId() {
        long approved = readyToApprove(42).restaurant().getId();
        long rejected = fixtures().restaurant(43).createdAt(T0).create().restaurant().getId();

        assertThat(approveRestaurant(approved, admin()).status()).isEqualTo(200);
        assertThat(rejectRestaurant(rejected, reasonJson("Không đạt"), admin()).status()).isEqualTo(200);

        List<Map<String, Object>> rows = events();
        assertThat(rows).hasSize(2);
        assertThat(rows.stream().map(r -> (String) r.get("id"))).doesNotHaveDuplicates();
        assertThat(rows.stream().filter(r -> r.get("event_type").equals("RestaurantApproved")).map(
                r -> (String) r.get("aggregate_id"))).containsExactly(String.valueOf(approved));
        assertThat(rows.stream().filter(r -> r.get("event_type").equals("RestaurantRejected")).map(
                r -> (String) r.get("aggregate_id"))).containsExactly(String.valueOf(rejected));
    }

    @Test
    void payloadsCarryNoPhoneStreetFilePathOrDocumentContent() {
        Created approved = readyToApprove(42);
        long rejectedId = fixtures().restaurant(43).createdAt(T0).create().restaurant().getId();

        assertThat(approveRestaurant(approved.restaurant().getId(), admin()).status()).isEqualTo(200);
        assertThat(rejectRestaurant(rejectedId, reasonJson("Không đạt"), admin()).status()).isEqualTo(200);
        assertThat(events()).as("có hai sự kiện để kiểm").hasSize(2);

        for (Map<String, Object> row : events()) {
            String payload = (String) row.get("payload");
            assertThat(payload).doesNotContain("0901234567").doesNotContain("Nguyễn Trãi").doesNotContain("Bến Thành")
                    .doesNotContain("phone").doesNotContain("street").doesNotContain("file").doesNotContain("pdf")
                    .doesNotContain(documentsDir().toString()).doesNotContain("%PDF");
            for (RestaurantDocument document : approved.documents()) {
                assertThat(payload).doesNotContain(document.getStorageKey()).doesNotContain(document.getOriginalName());
            }
        }
    }

    // ----- hoàn tác: cả hai cùng tồn tại hoặc cùng không -----

    @Test
    void ifWritingTheApprovedEventFailsTheRestaurantStaysPendingAndNothingIsStored() {
        Created created = readyToApprove(42);
        long id = created.restaurant().getId();
        var before = TableDump.take(jdbc);
        failEveryOutboxWrite();

        Response response = approveRestaurant(id, admin());

        assertError(response, 500, "INTERNAL_ERROR");
        assertThat(response.text()).doesNotContain(SIMULATED_FAILURE).doesNotContain("DataAccess");
        assertThat(TableDump.take(jdbc)).as("hồ sơ không đổi, không sự kiện").isEqualTo(before);
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM restaurants WHERE id = ?", id);
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(row.get("reviewed_at")).isNull();
        assertThat(row.get("review_note")).isNull();
        assertThat(outboxCount()).isZero();

        // gỡ lỗi chèn: duyệt lại được và có đúng một sự kiện
        Mockito.reset(outbox);
        Response retry = approveRestaurant(id, admin());
        assertThat(retry.status()).as(retry.text()).isEqualTo(200);
        assertThat(outboxCount()).isEqualTo(1);
    }

    @Test
    void ifWritingTheRejectedEventFailsTheRestaurantStaysPendingAndNothingIsStored() {
        long id = readyToApprove(42).restaurant().getId();
        var before = TableDump.take(jdbc);
        failEveryOutboxWrite();

        Response response = rejectRestaurant(id, reasonJson("Không đạt"), admin());

        assertError(response, 500, "INTERNAL_ERROR");
        assertThat(response.text()).doesNotContain(SIMULATED_FAILURE).doesNotContain("DataAccess");
        assertThat(TableDump.take(jdbc)).as("hồ sơ không đổi, không sự kiện").isEqualTo(before);
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM restaurants WHERE id = ?", id);
        assertThat(row.get("approval_status")).isEqualTo("PENDING");
        assertThat(row.get("reviewed_by")).isNull();
        assertThat(row.get("reviewed_at")).isNull();
        assertThat(row.get("review_note")).isNull();

        Mockito.reset(outbox);
        Response retry = rejectRestaurant(id, reasonJson("Không đạt"), admin());
        assertThat(retry.status()).as(retry.text()).isEqualTo(200);
        assertThat(outboxCount()).isEqualTo(1);
    }

    // ----- thao tác thất bại hoặc bị chặn không sinh sự kiện -----

    @Test
    void everyBlockedOrFailedDecisionWritesNoEvent() {
        Created ready = readyToApprove(42);
        long readyId = ready.restaurant().getId();
        long notReady = fixtures().restaurant(43).createdAt(T0).create().restaurant().getId();
        long alreadyApproved = fixtures().restaurant(44).approval(ApprovalStatus.APPROVED).create().restaurant()
                .getId();
        var before = TableDump.take(jdbc);

        // 400: lý do sai
        assertThat(rejectRestaurant(readyId, "{}", admin()).status()).isEqualTo(400);
        assertThat(rejectRestaurant(readyId, reasonJson("   "), admin()).status()).isEqualTo(400);
        // 403: sai vai trò
        assertThat(approveRestaurant(readyId, Identity.merchant(42)).status()).isEqualTo(403);
        assertThat(rejectRestaurant(readyId, reasonJson("Không đạt"), Identity.customer(9)).status()).isEqualTo(403);
        // 401: thiếu danh tính
        assertThat(approveRestaurant(readyId, Identity.anonymous()).status()).isEqualTo(401);
        // 404: không có quán
        assertThat(approveRestaurant(987_654_321L, admin()).status()).isEqualTo(404);
        // 409: giấy chưa đạt, hồ sơ đã xử lý
        assertThat(approveRestaurant(notReady, admin()).status()).isEqualTo(409);
        assertThat(approveRestaurant(alreadyApproved, admin()).status()).isEqualTo(409);
        assertThat(rejectRestaurant(alreadyApproved, reasonJson("Không đạt"), admin()).status()).isEqualTo(409);

        assertThat(outboxCount()).isZero();
        assertThat(TableDump.take(jdbc)).as("không đổi dữ liệu nào").isEqualTo(before);
    }

    // ----- các thao tác khác không sinh sự kiện -----

    @Test
    void submittingARestaurantWritesNoEvent() {
        Response response = postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(42),
                RestaurantRequests.validSubmit());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(outboxCount()).isZero();
    }

    @Test
    void processingDocumentsWritesNoEvent() {
        Created created = fixtures().restaurant(42).createdAt(T0).create();
        long id = created.restaurant().getId();
        RestaurantDocument license = created.document(DocumentType.BUSINESS_LICENSE, PENDING);
        RestaurantDocument certificate = created.document(DocumentType.FOOD_SAFETY_CERTIFICATE, PENDING);

        assertThat(approveDocument(id, license.getId(), admin()).status()).isEqualTo(200);
        assertThat(rejectDocument(id, certificate.getId(), reasonJson("Ảnh mờ"), admin()).status()).isEqualTo(200);

        assertThat(outboxCount()).isZero();
    }

    // ----- không phát lên Kafka (FR-039) -----

    @Test
    void thereIsNoKafkaOnTheClasspathAndNoKafkaBeanInTheContext() {
        assertThatThrownBy(() -> Class.forName("org.springframework.kafka.core.KafkaTemplate"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThat(context.containsBean("kafkaTemplate")).isFalse();
        List<String> kafkaBeans = new ArrayList<>();
        for (String name : context.getBeanDefinitionNames()) {
            Class<?> type = context.getType(name);
            if (name.toLowerCase().contains("kafka") || (type != null && type.getName().toLowerCase().contains("kafka"))) {
                kafkaBeans.add(name);
            }
        }
        assertThat(kafkaBeans).as("bean liên quan Kafka").isEmpty();
    }

    @Test
    void nothingIsScheduledSoNoJobPublishesTheOutbox() {
        assertThat(context.getBeanNamesForType(ScheduledAnnotationBeanPostProcessor.class))
                .as("không bật @EnableScheduling").isEmpty();
        List<String> scheduled = new ArrayList<>();
        for (String name : context.getBeanDefinitionNames()) {
            Class<?> type = context.getType(name);
            if (type == null || !type.getName().startsWith("vn.giaodoan")) {
                continue;
            }
            ReflectionUtils.doWithMethods(type, method -> scheduled.add(type.getSimpleName() + "." + method.getName()),
                    method -> AnnotatedElementUtils.hasAnnotation(method, Scheduled.class));
        }
        assertThat(scheduled).as("phương thức @Scheduled của service").isEmpty();
    }
}
