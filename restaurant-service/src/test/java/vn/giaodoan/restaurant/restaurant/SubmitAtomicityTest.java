package vn.giaodoan.restaurant.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;
import vn.giaodoan.restaurant.storage.DocumentStorage;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * US1, SC-003 và FR-004: nộp hồ sơ trọn vẹn hoặc không gì cả. Lỗi giữa chừng (ghi DB, ghi tệp, tệp sai, trùng chủ quán
 * đồng thời) không để lại nhà hàng, loại hình, giấy tờ, sự kiện hay tệp nào (kể cả {@code .part}) trong thư mục lưu.
 *
 * <p>Phủ: FR-004, FR-006 (hai yêu cầu đồng thời), FR-009, FR-010; SC-003. PostgreSQL thật và Tomcat thật. Lỗi được chèn
 * vào đúng chỗ bằng {@code @MockitoSpyBean} bọc quanh repository hoặc {@code DocumentStorage} thật (phần còn lại chạy
 * thật), không thay thế luồng nộp hồ sơ đang được kiểm. Kỳ vọng lấy từ spec.md (FR-004, SC-003) và
 * contracts/restaurant-api.md mục 2 (lỗi ghi tệp hoặc DB là 500 {@code INTERNAL_ERROR}, đồng thời là 409).
 */
class SubmitAtomicityTest extends RestaurantIntegrationTest {

    private static final String PATH = RestaurantRequests.SUBMIT_PATH;
    private static final long OWNER = 42L;
    private static final String SIMULATED_DB_FAILURE = "mô phỏng: mất kết nối cơ sở dữ liệu";

    @MockitoSpyBean
    RestaurantDocumentRepository documentRepository;

    @MockitoSpyBean
    RestaurantCuisineRepository cuisineRepository;

    @MockitoSpyBean
    DocumentStorage storage;

    // ----- tiện ích -----

    private Response submit(long owner, Multipart form) {
        return postMultipart(PATH, Identity.merchant(owner), form);
    }

    private void assertInternalErrorWithoutLeak(Response response) {
        assertThat(response.status()).as(response.text()).isEqualTo(500);
        assertThat(response.header("Content-Type")).startsWith("application/json");
        JsonNode body = response.json();
        assertThat(body.get("code").asString()).isEqualTo("INTERNAL_ERROR");
        assertThat(body.get("message").asString()).isNotBlank();
        assertThat(body.get("traceId").asString()).isNotBlank();
        assertThat(response.text()).doesNotContain(SIMULATED_DB_FAILURE).doesNotContain(documentsDir().toString())
                .doesNotContain("Exception");
    }

    /** Sau khi gỡ lỗi chèn, cùng chủ quán nộp lại được: chứng tỏ không còn nhà hàng nửa vời nào chặn. */
    private void assertOwnerCanSubmitAfterwards() {
        Mockito.reset(documentRepository, cuisineRepository, storage);

        Response retry = submit(OWNER, RestaurantRequests.validSubmit());

        assertThat(retry.status()).as(retry.text()).isEqualTo(201);
        StoreState state = StoreState.take(jdbc, documentsDir());
        assertThat(state.rowCounts()).containsEntry("restaurants", 1L).containsEntry("restaurant_cuisines", 2L)
                .containsEntry("restaurant_documents", 2L).containsEntry("outbox_events", 0L);
        assertThat(state.files()).hasSize(2);
    }

    // ----- (a) ghi giấy tờ thất bại -----

    @ParameterizedTest(name = "ghi giấy tờ thất bại ở lần ghi thứ {0}")
    @ValueSource(ints = { 1, 2 })
    void aDocumentWriteFailureLeavesNothingBehind(int failingCall) {
        AtomicInteger calls = new AtomicInteger();
        doAnswer(invocation -> {
            if (calls.incrementAndGet() == failingCall) {
                throw new DataAccessResourceFailureException(SIMULATED_DB_FAILURE);
            }
            return invocation.callRealMethod();
        }).when(documentRepository).save(any(RestaurantDocument.class));
        doAnswer(invocation -> {
            if (calls.incrementAndGet() == failingCall) {
                throw new DataAccessResourceFailureException(SIMULATED_DB_FAILURE);
            }
            return invocation.callRealMethod();
        }).when(documentRepository).saveAndFlush(any(RestaurantDocument.class));
        // ghi theo lô: không phân biệt được "tệp thứ hai" nên cho thất bại ngay
        doAnswer(invocation -> {
            throw new DataAccessResourceFailureException(SIMULATED_DB_FAILURE);
        }).when(documentRepository).saveAll(any());
        doAnswer(invocation -> {
            throw new DataAccessResourceFailureException(SIMULATED_DB_FAILURE);
        }).when(documentRepository).saveAllAndFlush(any());

        Response response = submit(OWNER, RestaurantRequests.validSubmit());

        assertInternalErrorWithoutLeak(response);
        StoreState.assertNothingPersisted(jdbc, documentsDir());
        assertOwnerCanSubmitAfterwards();
    }

    // ----- (b) ghi loại hình thất bại -----

    @Test
    void aCuisineWriteFailureLeavesNothingBehind() {
        for (String method : List.of("save", "saveAll", "saveAndFlush", "saveAllAndFlush")) {
            switch (method) {
                case "save" -> doAnswer(this::failDatabase).when(cuisineRepository).save(any(RestaurantCuisine.class));
                case "saveAll" -> doAnswer(this::failDatabase).when(cuisineRepository).saveAll(any());
                case "saveAndFlush" -> doAnswer(this::failDatabase).when(cuisineRepository)
                        .saveAndFlush(any(RestaurantCuisine.class));
                default -> doAnswer(this::failDatabase).when(cuisineRepository).saveAllAndFlush(any());
            }
        }

        Response response = submit(OWNER, RestaurantRequests.validSubmit());

        assertInternalErrorWithoutLeak(response);
        StoreState.assertNothingPersisted(jdbc, documentsDir());
        assertOwnerCanSubmitAfterwards();
    }

    private Object failDatabase(org.mockito.invocation.InvocationOnMock invocation) {
        throw new DataAccessResourceFailureException(SIMULATED_DB_FAILURE);
    }

    // ----- (b2) lỗi do chính PostgreSQL, không phụ thuộc cách viết mã -----

    private static final String TRIGGER = "trg_test_fail_second_document";
    private static final String TRIGGER_FUNCTION = "test_fail_second_document_insert";

    /**
     * Tạm tạo trong PostgreSQL một trigger làm lỗi ở lần chèn thứ hai vào {@code restaurant_documents} của cùng một
     * nhà hàng. Lỗi đến từ cơ sở dữ liệu nên không phụ thuộc mã dùng repository nào, gọi {@code save} hay {@code saveAll}.
     * Trigger và hàm luôn được gỡ trong khối {@code finally}.
     */
    @Test
    void aDatabaseTriggerThatFailsOnTheSecondDocumentInsertLeavesNothingBehind() {
        jdbc.execute("CREATE OR REPLACE FUNCTION " + TRIGGER_FUNCTION + "() RETURNS trigger AS $$ BEGIN "
                + "IF (SELECT COUNT(*) FROM restaurant_documents WHERE restaurant_id = NEW.restaurant_id) >= 1 THEN "
                + "RAISE EXCEPTION 'mô phỏng: lỗi chèn giấy tờ thứ hai'; END IF; RETURN NEW; END; $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER " + TRIGGER + " BEFORE INSERT ON restaurant_documents FOR EACH ROW EXECUTE FUNCTION "
                + TRIGGER_FUNCTION + "()");
        Response response;
        try {
            response = submit(OWNER, RestaurantRequests.validSubmit());

            assertInternalErrorWithoutLeak(response);
            assertThat(response.text()).doesNotContain("mô phỏng").doesNotContain(TRIGGER);
            StoreState.assertNothingPersisted(jdbc, documentsDir());
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS " + TRIGGER + " ON restaurant_documents");
            jdbc.execute("DROP FUNCTION IF EXISTS " + TRIGGER_FUNCTION + "()");
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM pg_trigger WHERE tgname = ?", Long.class, TRIGGER))
                .as("trigger tạm đã được gỡ").isZero();
        assertOwnerCanSubmitAfterwards();
    }

    // ----- (c) ghi tệp thứ hai thất bại sau khi tệp đầu đã ghi -----

    @Test
    void aFailureWritingTheSecondFileDeletesTheFirstFileAndLeavesNothingBehind() {
        AtomicInteger calls = new AtomicInteger();
        doAnswer(invocation -> {
            if (calls.incrementAndGet() == 2) {
                throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                        "Đã xảy ra lỗi, vui lòng thử lại sau");
            }
            return invocation.callRealMethod();
        }).when(storage).store(any(), any());

        Response response = submit(OWNER, RestaurantRequests.validSubmit());

        assertInternalErrorWithoutLeak(response);
        assertThat(calls.get()).as("tệp đầu đã được ghi thật trước khi tệp thứ hai thất bại").isEqualTo(2);
        StoreState.assertNothingPersisted(jdbc, documentsDir());
        assertOwnerCanSubmitAfterwards();
    }

    @Test
    void aFailureWritingTheFirstFileLeavesNothingBehind() {
        doAnswer(invocation -> {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }).when(storage).store(any(), any());

        Response response = submit(OWNER, RestaurantRequests.validSubmit());

        assertInternalErrorWithoutLeak(response);
        StoreState.assertNothingPersisted(jdbc, documentsDir());
        assertOwnerCanSubmitAfterwards();
    }

    // ----- (d) kiểm toàn bộ trước khi ghi: tệp thứ hai không hợp lệ thì không ghi gì -----

    @Test
    void aSecondFileWithTheWrongTypeMeansNoFileIsWrittenAtAll() {
        Multipart form = RestaurantRequests.validSubmit().without("foodSafetyCertificate")
                .file("foodSafetyCertificate", "gia.png", "image/png", TestFiles.textPretendingToBePdf());

        Response response = submit(OWNER, form);

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        assertThat(response.json().get("code").asString()).isEqualTo("VALIDATION_ERROR");
        verify(storage, never()).store(any(), any());
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    @Test
    void aSecondFileThatIsTooLargeMeansNoFileIsWrittenAtAll() {
        Multipart form = RestaurantRequests.validSubmit().without("foodSafetyCertificate")
                .filePadded("foodSafetyCertificate", "attp.png", "image/png", TestFiles.PNG_HEADER,
                        10 * TestFiles.MIB + 1);

        Response response = submit(OWNER, form);

        assertThat(response.status()).as(response.text()).isEqualTo(413);
        assertThat(response.json().get("code").asString()).isEqualTo("PAYLOAD_TOO_LARGE");
        verify(storage, never()).store(any(), any());
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    @Test
    void aTextFieldErrorMeansNoFileIsWrittenAtAll() {
        Response response = submit(OWNER, RestaurantRequests.validSubmit().replaceField("phone", "123"));

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        verify(storage, never()).store(any(), any());
        StoreState.assertNothingPersisted(jdbc, documentsDir());
    }

    // ----- (e) hai yêu cầu nộp đồng thời cùng chủ quán -----

    @Test
    void twoConcurrentSubmissionsByTheSameOwnerGiveOneCreatedOneConflictAndExactlyTwoFiles() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 1; round <= 5; round++) {
                long owner = 5000 + round;
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch go = new CountDownLatch(1);
                Callable<Response> task = () -> {
                    Multipart form = RestaurantRequests.validSubmit();
                    ready.countDown();
                    assertThat(go.await(10, TimeUnit.SECONDS)).isTrue();
                    return submit(owner, form);
                };
                Future<Response> first = pool.submit(task);
                Future<Response> second = pool.submit(task);
                assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
                go.countDown();

                List<Response> responses = List.of(first.get(60, TimeUnit.SECONDS), second.get(60, TimeUnit.SECONDS));

                List<Integer> statuses = new ArrayList<>(responses.stream().map(Response::status).sorted().toList());
                assertThat(statuses).as("vòng %d: %s", round, responses.stream().map(Response::text).toList())
                        .containsExactly(201, 409);
                Response conflict = responses.stream().filter(r -> r.status() == 409).findFirst().orElseThrow();
                assertThat(conflict.json().get("code").asString()).isEqualTo("RESTAURANT_ALREADY_EXISTS");
                Response created = responses.stream().filter(r -> r.status() == 201).findFirst().orElseThrow();

                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurants WHERE owner_id = ?", Long.class,
                        owner)).isEqualTo(1L);
                long restaurantId = created.json().get("id").asLong();
                List<Map<String, Object>> documents = jdbc.queryForList(
                        "SELECT file_url FROM restaurant_documents WHERE restaurant_id = ?", restaurantId);
                assertThat(documents).hasSize(2);
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurant_cuisines WHERE restaurant_id = ?",
                        Long.class, restaurantId)).isEqualTo(2L);
                // tệp của yêu cầu thua đã bị xóa: kho chỉ còn đúng các tệp mà giấy tờ của quán trỏ tới
                List<String> expectedKeys = documents.stream().map(d -> (String) d.get("file_url")).sorted().toList();
                List<String> files = StoreState.filesIn(documentsDir());
                assertThat(files).as("vòng %d", round).hasSize(2 * round);
                assertThat(files).containsAll(expectedKeys);
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM outbox_events", Long.class)).isZero();
            }
            StoreState finalState = StoreState.take(jdbc, documentsDir());
            assertThat(finalState.rowCounts()).containsEntry("restaurants", 5L).containsEntry("restaurant_documents", 10L)
                    .containsEntry("restaurant_cuisines", 10L);
            List<String> referenced = jdbc.queryForList("SELECT file_url FROM restaurant_documents", String.class);
            assertThat(finalState.files()).containsExactlyInAnyOrderElementsOf(referenced);
        } finally {
            pool.shutdownNow();
        }
    }
}
