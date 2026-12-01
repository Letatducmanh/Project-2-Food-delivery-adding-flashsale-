package vn.giaodoan.restaurant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.invocation.InvocationOnMock;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.support.MerchantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Log và phản hồi không rò dữ liệu nhạy cảm (T088; FR-011, FR-012, FR-037; quy tắc "không ghi thân yêu cầu, đường dẫn kho,
 * nội dung tệp" của specs/004-nha-hang). Mức log {@code org.springframework.web} và {@code vn.giaodoan.restaurant} được đặt
 * DEBUG trong từng ca và khôi phục sau ca; một appender gắn ở logger gốc bắt MỌI bản ghi. Mọi phản hồi của luồng được ghi
 * lại. Sau luồng, {@link #assertNoLeaks()} quét TẤT CẢ bản ghi log (nội dung, chuỗi ngoại lệ đầy đủ) và TẤT CẢ phản hồi
 * (header lẫn thân) tìm:
 * <ol>
 *   <li>đường dẫn tuyệt đối của kho tệp (dạng {@code \}, dạng {@code /}, dạng {@code \\} trong JSON, và tên thư mục tạm của
 *       test), và khóa lưu {@code <UUID>.<đuôi>} của mọi dòng giấy;</li>
 *   <li>nội dung tệp: một chuỗi ASCII đặc trưng được nhúng trong mọi tệp thử, tìm cả dạng chữ, dạng hex và dạng base64 (đủ
 *       ba vị trí căn hàng 0, 1, 2 byte của khối 3 byte, cả base64 chuẩn lẫn an toàn URL);</li>
 *   <li>tên tệp gốc: không có trong log, không có trong thân lỗi, không có trong {@code file_url} lưu ở DB, không có trong
 *       tên tệp của kho; chỉ được có ở {@code fileName} của {@code DocumentView} trong phản hồi hợp lệ cho chính chủ quán và
 *       Admin (test kiểm cả phần hợp lệ này);</li>
 *   <li>số điện thoại và địa chỉ đường của quán (log chỉ được in dạng đã che; thân LỖI cũng không lặp lại; phản hồi hợp lệ
 *       của chính chủ được trả hai giá trị này nên không bị quét ở phản hồi hợp lệ), và nội dung lý do từ chối;</li>
 *   <li>thân phản hồi LỖI (400, 404, 409, 413, 500) không có tên lớp Java, dấu vết ngăn xếp hay SQL, và {@code traceId} là
 *       UUID (không mang nội dung nội bộ).</li>
 * </ol>
 * Thân tệp tải về (200) chứa nội dung tệp một cách hợp lệ nên chỉ quét header của nó.
 *
 * <p>Chống xanh giả. (a) Mỗi ca khẳng định appender thật sự bắt được các bản ghi {@code DEBUG} của
 * {@code org.springframework.web} (tối thiểu {@value #MIN_WEB_DEBUG_PER_REQUEST} bản mỗi yêu cầu). Mã chính của service
 * hiện không tự ghi bản ghi DEBUG nào (chỉ {@code WARN} và {@code ERROR} ở các đường lỗi), nên với logger
 * {@code vn.giaodoan.restaurant} test khẳng định: các luồng lỗi 500 bắt được ít nhất một bản ghi của logger này, và một
 * bản ghi DEBUG do chính test phát ra từ logger {@code vn.giaodoan.restaurant} cũng được bắt (mức DEBUG đã được đặt đúng).
 * (b) Mọi chuỗi cần vắng mặt dài và đặc trưng; thân JSON được bỏ {@code traceId} và {@code timestamp} trước khi quét nên
 * không trùng một phần UUID. (c) Mỗi dấu hiệu rò có ca đối chứng dương dùng đúng hàm quét của luồng thật, và hai ca đối
 * chứng chạy cả {@link #assertNoLeaks()} với một bản ghi log và một phản hồi giả bị rò.
 *
 * <p>Kỳ vọng "không lộ" lấy từ spec.md (FR-011, FR-012) và các quy tắc của feature: log không ghi nội dung {@code reason},
 * thân yêu cầu hay đường dẫn kho; lỗi 500 chỉ có thông báo chung. Lỗi hệ thống tệp do {@code GlobalExceptionHandler}
 * (T018/T019) và {@code DocumentStorage} (T020), việc tải tệp do {@code DocumentDownloadService} (T049), việc nộp do
 * {@code MerchantRestaurantService} (T047) và {@code DocumentUploadService} (T068) bảo đảm.
 */
class RestaurantLogLeakTest extends MerchantIntegrationTest {

    static final int MIN_WEB_DEBUG_PER_REQUEST = 3;

    private static final String FILE_MARKER = "ZZ-NOI-DUNG-TEP-KHONG-DUOC-LO-ZZ";
    private static final String LICENSE_NAME = "Giay-phep-NGUYEN-VAN-ZZQ.pdf";
    private static final String CERT_NAME = "Chung-nhan-ATTP-NGUYEN-VAN-ZZQ.png";
    private static final String NAME_STEM = "NGUYEN-VAN-ZZQ";
    private static final String PHONE_COMPACT = "0987654321";
    private static final String PHONE_SPACED = "0987 654 321";
    private static final String STREET = "So 77 Hem Kin ZZQ-DUONG-RIENG";
    private static final String REASON = "LY-DO-RIENG-KHONG-DUOC-GHI-LOG-ZZQ";
    private static final String APP_LOGGER = "vn.giaodoan.restaurant";
    private static final String WEB_LOGGER = "org.springframework.web";

    @MockitoSpyBean
    RestaurantDocumentRepository documentRepository;

    // ----- bắt log -----

    /** Appender an toàn khi nhiều luồng Tomcat ghi cùng lúc test đọc. */
    private static final class Capture extends AppenderBase<ILoggingEvent> {

        final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();

        @Override
        protected void append(ILoggingEvent event) {
            events.add(event);
        }
    }

    private Logger rootLogger;
    private Capture capture;
    private final Map<String, Level> originalLevels = new LinkedHashMap<>();
    private final List<Seen> seen = new ArrayList<>();

    @BeforeEach
    void captureLogs() {
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        capture = new Capture();
        capture.setContext(rootLogger.getLoggerContext());
        capture.start();
        rootLogger.addAppender(capture);
        for (String name : List.of(WEB_LOGGER, APP_LOGGER)) {
            Logger logger = (Logger) LoggerFactory.getLogger(name);
            originalLevels.put(name, logger.getLevel());
            logger.setLevel(Level.DEBUG);
        }
    }

    @AfterEach
    void releaseLogs() {
        rootLogger.detachAppender(capture);
        capture.stop();
        originalLevels.forEach((name, level) -> ((Logger) LoggerFactory.getLogger(name)).setLevel(level));
    }

    // ----- ghi lại phản hồi -----

    private record Seen(String label, Response response, boolean fileBody) {
    }

    private int requests;

    private Response track(String label, Response response) {
        requests++;
        seen.add(new Seen(label, response, false));
        return response;
    }

    /** Phản hồi mà thân là chính byte của tệp (chỉ quét header). */
    private Response trackFile(String label, Response response) {
        requests++;
        seen.add(new Seen(label, response, true));
        return response;
    }

    private Response expect(String label, int status, Response response) {
        track(label, response);
        assertThat(response.status()).as("%s: %s", label, response.text()).isEqualTo(status);
        return response;
    }

    private Response expectError(String label, int status, String code, Response response) {
        expect(label, status, response);
        assertThat(response.json().get("code").asString()).as(label).isEqualTo(code);
        return response;
    }

    // ----- dữ liệu thử -----

    private static byte[] pdfWithMarker() {
        return ("%PDF-1.4\n" + FILE_MARKER + "\n%%EOF").getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] pngWithMarker() {
        byte[] marker = FILE_MARKER.getBytes(StandardCharsets.US_ASCII);
        byte[] data = new byte[TestFiles.PNG_HEADER.length + marker.length];
        System.arraycopy(TestFiles.PNG_HEADER, 0, data, 0, TestFiles.PNG_HEADER.length);
        System.arraycopy(marker, 0, data, TestFiles.PNG_HEADER.length, marker.length);
        return data;
    }

    private static byte[] pdfHeaderWithMarker() {
        return ("%PDF-1.4\n" + FILE_MARKER + "\n").getBytes(StandardCharsets.US_ASCII);
    }

    private static Multipart leakySubmit() {
        return new Multipart()
                .field("name", "Quán Thử Rò Rỉ")
                .field("phone", PHONE_SPACED)
                .field("street", STREET)
                .field("ward", "Phường Rò Rỉ")
                .field("province", "TP. Hồ Chí Minh")
                .field("cuisineIds", "2")
                .field("cuisineIds", "1")
                .file("businessLicense", LICENSE_NAME, "application/pdf", pdfWithMarker())
                .file("foodSafetyCertificate", CERT_NAME, "image/png", pngWithMarker());
    }

    private static Multipart leakyUpload() {
        return RestaurantRequests.upload(LICENSE_NAME, "application/pdf", pdfWithMarker());
    }

    private static String updateJson(String name) {
        return updateJson(1, name);
    }

    private static String updateJson(long version, String name) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", version);
        body.put("name", name);
        body.put("phone", PHONE_SPACED);
        body.put("street", STREET);
        body.put("ward", "Phường Rò Rỉ");
        body.put("province", "TP. Hồ Chí Minh");
        body.put("deliveryFee", 20000);
        body.put("cuisineIds", List.of(2, 1));
        return JSON.writeValueAsString(body);
    }

    private long submitApplication() {
        Response response = expect("nộp hồ sơ", 201,
                postMultipart(RestaurantRequests.SUBMIT_PATH, owner(), leakySubmit()));
        return response.json().get("id").asLong();
    }

    private List<Long> documentIds(long restaurantId) {
        return jdbc.queryForList("SELECT id FROM restaurant_documents WHERE restaurant_id = ? ORDER BY id", Long.class,
                restaurantId);
    }

    private void approveEverything(long restaurantId) {
        for (long documentId : documentIds(restaurantId)) {
            expect("Admin duyệt giấy " + documentId, 200, approveDocument(restaurantId, documentId, admin()));
        }
        expect("Admin duyệt hồ sơ", 200, approveRestaurant(restaurantId, admin()));
    }

    private Object failDatabase(InvocationOnMock invocation) {
        throw new DataAccessResourceFailureException("mô phỏng: mất kết nối cơ sở dữ liệu");
    }

    // ===== mẫu cần vắng mặt =====

    private record Needle(String kind, String text) {
    }

    private static void add(List<Needle> into, String kind, String... texts) {
        for (String text : new LinkedHashSet<>(List.of(texts))) {
            into.add(new Needle(kind, text));
        }
    }

    private static List<Needle> pathNeedles() {
        String dir = documentsDir().toString();
        List<Needle> needles = new ArrayList<>();
        add(needles, "đường dẫn kho", dir, dir.replace('\\', '/'), dir.replace("\\", "\\\\"),
                documentsDir().getFileName().toString());
        return needles;
    }

    private static String hex(byte[] data, boolean upper) {
        StringBuilder out = new StringBuilder();
        for (byte b : data) {
            out.append(String.format(upper ? "%02X" : "%02x", b));
        }
        return out.toString();
    }

    /** Dạng base64 của {@code text} khi nằm ở vị trí căn hàng 0, 1, 2 byte trong khối 3 byte, bỏ phần phụ thuộc byte kề. */
    private static List<String> base64Forms(String text) {
        List<String> forms = new ArrayList<>();
        byte[] marker = text.getBytes(StandardCharsets.US_ASCII);
        for (int shift = 0; shift <= 2; shift++) {
            byte[] data = new byte[shift + marker.length];
            java.util.Arrays.fill(data, 0, shift, (byte) 'x');
            System.arraycopy(marker, 0, data, shift, marker.length);
            int drop = shift == 0 ? 0 : shift == 1 ? 2 : 3;
            for (Base64.Encoder encoder : List.of(Base64.getEncoder(), Base64.getUrlEncoder())) {
                String encoded = encoder.withoutPadding().encodeToString(data);
                forms.add(encoded.substring(drop, encoded.length() - 2));
            }
        }
        return forms;
    }

    private static List<Needle> contentNeedles() {
        List<Needle> needles = new ArrayList<>();
        add(needles, "nội dung tệp (chữ)", FILE_MARKER);
        byte[] marker = FILE_MARKER.getBytes(StandardCharsets.US_ASCII);
        add(needles, "nội dung tệp (hex)", hex(marker, false), hex(marker, true));
        add(needles, "nội dung tệp (base64)", base64Forms(FILE_MARKER).toArray(String[]::new));
        return needles;
    }

    private static List<Needle> nameNeedles() {
        List<Needle> needles = new ArrayList<>();
        add(needles, "tên tệp gốc", LICENSE_NAME, CERT_NAME, NAME_STEM);
        return needles;
    }

    private static List<Needle> personalNeedles() {
        List<Needle> needles = new ArrayList<>();
        add(needles, "số điện thoại", PHONE_COMPACT, PHONE_SPACED);
        add(needles, "địa chỉ đường", STREET);
        return needles;
    }

    private static List<Needle> reasonNeedles() {
        List<Needle> needles = new ArrayList<>();
        add(needles, "lý do từ chối", REASON);
        return needles;
    }

    private static List<Needle> keyNeedles(List<String> keys) {
        List<Needle> needles = new ArrayList<>();
        for (String key : keys) {
            add(needles, "khóa lưu tệp", key);
        }
        return needles;
    }

    private static final List<String> INTERNAL_NAMES = List.of("Exception", "org.springframework", "org.hibernate",
            "java.", "jakarta.", "at vn.giaodoan", "vn.giaodoan.restaurant", "Caused by");

    private static final List<Pattern> SQL = List.of(
            Pattern.compile("(?is)\\b(select|insert|update|delete)\\b.{0,200}?\\b(from|into|set|values|where)\\b"),
            Pattern.compile("(?i)constraint"),
            Pattern.compile("ERROR:"));

    private static void scan(List<String> found, String where, String text, List<Needle> needles) {
        for (Needle needle : needles) {
            int at = text.indexOf(needle.text());
            if (at >= 0) {
                String around = text.substring(Math.max(0, at - 70), Math.min(text.length(),
                        at + needle.text().length() + 70)).replace('\n', ' ');
                found.add(where + ": lộ " + needle.kind() + " [" + needle.text() + "] trong «…" + around + "…»");
            }
        }
    }

    /** Quét một bản ghi log: không đường dẫn kho, nội dung tệp, tên tệp gốc, số điện thoại, địa chỉ, lý do, khóa lưu. */
    private static List<String> leaksInLog(String where, String text, List<String> keys) {
        List<String> found = new ArrayList<>();
        scan(found, where, text, pathNeedles());
        scan(found, where, text, contentNeedles());
        scan(found, where, text, nameNeedles());
        scan(found, where, text, personalNeedles());
        scan(found, where, text, reasonNeedles());
        scan(found, where, text, keyNeedles(keys));
        return found;
    }

    /**
     * Quét header hoặc thân của một phản hồi. Phản hồi hợp lệ được mang tên tệp gốc (fileName), số điện thoại, địa chỉ và lý do
     * (dữ liệu của chính chủ hoặc Admin) nên chỉ bị quét đường dẫn kho, nội dung tệp và khóa lưu; phản hồi LỖI bị quét tất cả
     * và thêm tên lớp Java, dấu vết ngăn xếp, SQL.
     */
    private static List<String> leaksInResponse(String where, String text, boolean error, List<String> keys) {
        List<String> found = new ArrayList<>();
        scan(found, where, text, pathNeedles());
        scan(found, where, text, contentNeedles());
        scan(found, where, text, keyNeedles(keys));
        if (error) {
            scan(found, where, text, nameNeedles());
            scan(found, where, text, personalNeedles());
            scan(found, where, text, reasonNeedles());
            for (String name : INTERNAL_NAMES) {
                if (text.contains(name)) {
                    found.add(where + ": lộ tên lớp hoặc dấu vết ngăn xếp [" + name + "]");
                }
            }
            for (Pattern pattern : SQL) {
                if (pattern.matcher(text).find()) {
                    found.add(where + ": lộ SQL [" + pattern.pattern() + "]");
                }
            }
        }
        return found;
    }

    private static String headersText(Response response) {
        StringBuilder out = new StringBuilder();
        response.headers().map().forEach((name, values) -> out.append(name).append(": ").append(values).append('\n'));
        return out.toString();
    }

    /** Thân JSON bỏ {@code traceId} và {@code timestamp} (UUID ngẫu nhiên có thể trùng một phần chuỗi thử). */
    private static String bodyText(Response response) {
        String raw = response.text();
        try {
            JsonNode node = JSON.readTree(response.body());
            if (node instanceof ObjectNode object) {
                ObjectNode copy = object.deepCopy();
                copy.remove("traceId");
                copy.remove("timestamp");
                return copy.toString();
            }
        } catch (RuntimeException notJson) {
            // thân không phải JSON: quét nguyên văn
        }
        return raw;
    }

    private static String text(ILoggingEvent event) {
        StringBuilder out = new StringBuilder(event.getFormattedMessage());
        if (event.getThrowableProxy() != null) {
            out.append('\n').append(ThrowableProxyUtil.asString(event.getThrowableProxy()));
        }
        out.append('\n').append(event.getMDCPropertyMap());
        return out.toString();
    }

    // ===== quét toàn bộ luồng =====

    private List<ILoggingEvent> events() {
        return List.copyOf(capture.events);
    }

    private long count(String loggerPrefix, Level level) {
        return events().stream().filter(e -> e.getLoggerName().startsWith(loggerPrefix))
                .filter(e -> level == null || e.getLevel() == level).count();
    }

    /** Chống xanh giả (a): appender thật sự bắt được các bản ghi DEBUG của {@code org.springframework.web} trong luồng. */
    private void assertCaptureIsLive() {
        long web = count(WEB_LOGGER, Level.DEBUG);
        assertThat(web).as("số bản ghi DEBUG của %s bắt được cho %d yêu cầu", WEB_LOGGER, requests)
                .isGreaterThanOrEqualTo((long) MIN_WEB_DEBUG_PER_REQUEST * requests);
    }

    private void assertNoLeaks() {
        assertCaptureIsLive();
        List<String> keys = jdbc.queryForList("SELECT file_url FROM restaurant_documents", String.class);
        List<String> problems = new ArrayList<>();

        for (ILoggingEvent event : events()) {
            problems.addAll(leaksInLog("log " + event.getLevel() + " " + event.getLoggerName(), text(event), keys));
        }
        for (Seen item : seen) {
            boolean error = item.response().status() >= 400;
            problems.addAll(leaksInResponse(item.label() + " (header)", headersText(item.response()), error, keys));
            if (!item.fileBody()) {
                problems.addAll(leaksInResponse(item.label() + " (thân)", bodyText(item.response()), error, keys));
            }
            if (error) {
                String traceId = item.response().json().path("traceId").asString("");
                assertThat(isUuid(traceId)).as("%s: traceId của lỗi là UUID, không mang nội dung nội bộ", item.label())
                        .isTrue();
            }
        }
        // tên tệp gốc không nằm trong file_url đã lưu ở DB và không nằm trong tên tệp của kho
        for (String key : keys) {
            scan(problems, "file_url", key, nameNeedles());
        }
        for (String file : StoreState.filesIn(documentsDir())) {
            scan(problems, "tên tệp trong kho", file, nameNeedles());
        }
        assertThat(problems).as("rò rỉ trong log và phản hồi").isEmpty();
    }

    private static boolean isUuid(String value) {
        try {
            UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // ===== luồng hợp lệ =====

    @Test
    void submittingTheApplicationWithTwoFilesLeaksNothing() throws IOException {
        long id = submitApplication();

        // phần hợp lệ: tên tệp gốc chỉ nằm ở fileName của DocumentView và ở cột file_name, không ở file_url hay kho
        Response mine = track("xem hồ sơ của chủ quán", get(ME, owner()));
        List<String> names = new ArrayList<>();
        for (JsonNode document : mine.json().get("documents")) {
            names.add(document.get("fileName").asString());
        }
        assertThat(names).as("fileName trong phản hồi hợp lệ cho chủ quán").containsExactlyInAnyOrder(LICENSE_NAME,
                CERT_NAME);
        assertThat(jdbc.queryForList("SELECT file_name FROM restaurant_documents WHERE restaurant_id = ?", String.class,
                id)).containsExactlyInAnyOrder(LICENSE_NAME, CERT_NAME);
        // mỗi tệp trong kho thật sự mang chuỗi đặc trưng (chứng tỏ phép quét có thứ để bắt)
        assertThat(StoreState.filesIn(documentsDir())).hasSize(2);
        for (String file : StoreState.filesIn(documentsDir())) {
            assertThat(new String(Files.readAllBytes(documentsDir().resolve(file)), StandardCharsets.ISO_8859_1))
                    .contains(FILE_MARKER);
        }
        assertNoLeaks();
    }

    @Test
    void downloadingTheDocumentsAsOwnerAndAsAdminLeaksNothing() throws IOException {
        long id = submitApplication();

        for (long documentId : documentIds(id)) {
            String key = jdbc.queryForObject("SELECT file_url FROM restaurant_documents WHERE id = ?", String.class,
                    documentId);
            byte[] stored = Files.readAllBytes(documentsDir().resolve(key));
            Response asOwner = trackFile("chủ quán tải giấy " + documentId, get(
                    ME + "/documents/" + documentId + "/file", owner()));
            Response asAdmin = trackFile("Admin tải giấy " + documentId, get(
                    documentPath(id, documentId) + "/file", admin()));
            assertThat(asOwner.status()).isEqualTo(200);
            assertThat(asAdmin.status()).isEqualTo(200);
            assertThat(asOwner.body()).isEqualTo(stored);
            assertThat(asAdmin.body()).isEqualTo(stored);
        }
        // phần hợp lệ: Admin xem chi tiết hồ sơ thấy fileName
        Response detail = track("Admin xem chi tiết", get(restaurantPath(id), admin()));
        List<String> names = new ArrayList<>();
        for (JsonNode document : detail.json().get("documents")) {
            names.add(document.get("fileName").asString());
        }
        assertThat(names).as("fileName trong phản hồi hợp lệ cho Admin").containsExactlyInAnyOrder(LICENSE_NAME,
                CERT_NAME);
        assertNoLeaks();
    }

    @Test
    void anAdminApprovingTheDocumentsAndTheApplicationLeaksNothing() {
        long id = submitApplication();

        approveEverything(id);

        assertThat(restaurantRow(id).get("approval_status")).isEqualTo("APPROVED");
        assertNoLeaks();
    }

    @Test
    void anAdminRejectingADocumentAndTheApplicationLeaksNothing() {
        long id = submitApplication();
        long documentId = documentIds(id).get(0);

        Response rejectedDocument = expect("Admin từ chối giấy", 200,
                rejectDocument(id, documentId, reasonJson(REASON), admin()));
        Response rejectedRestaurant = expect("Admin từ chối hồ sơ", 200,
                rejectRestaurant(id, reasonJson(REASON), admin()));

        // phần hợp lệ: lý do chỉ trả về cho người có quyền, ở reviewNote
        assertThat(rejectedDocument.json().get("reviewNote").asString()).isEqualTo(REASON);
        assertThat(rejectedRestaurant.json().get("reviewNote").asString()).isEqualTo(REASON);
        assertNoLeaks();
    }

    @Test
    void anApprovedRestaurantUploadingANewDocumentLeaksNothing() {
        long id = submitApplication();
        approveEverything(id);

        Response created = expect("nộp giấy mới của quán đã duyệt", 201,
                upload(owner(), "BUSINESS_LICENSE", leakyUpload()));
        expect("Admin xem giấy mới chờ xem", 200, get("/admin/restaurants/pending-documents", admin()));
        expect("Admin duyệt giấy mới", 200, approveDocument(id, created.json().get("id").asLong(), admin()));

        assertThat(created.json().get("fileName").asString()).as("fileName hợp lệ cho chủ quán").isEqualTo(LICENSE_NAME);
        assertNoLeaks();
    }

    // ===== luồng lỗi =====

    @Test
    void badRequestResponsesLeakNothing() {
        long id = submitApplication();

        expectError("nộp hồ sơ thiếu tên", 400, "VALIDATION_ERROR",
                postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(7777), leakySubmit().without("name")));
        expectError("tệp không phải PDF dù khai PDF", 400, "VALIDATION_ERROR",
                upload(owner(), "BUSINESS_LICENSE", RestaurantRequests.upload(LICENSE_NAME, "application/pdf",
                        FILE_MARKER.getBytes(StandardCharsets.US_ASCII))));
        expectError("docType sai", 400, "VALIDATION_ERROR", upload(owner(), "KHONG_CO", leakyUpload()));
        expectError("sửa hồ sơ sai tên", 400, "VALIDATION_ERROR", putJson(ME, owner(), updateJson("")));
        expectError("thân JSON hỏng chứa số điện thoại", 400, "VALIDATION_ERROR",
                putJson(ME, owner(), "{\"version\":1,\"phone\":\"" + PHONE_SPACED + "\",\"street\":\"" + STREET + "\","));
        expectError("lý do từ chối để trống", 400, "VALIDATION_ERROR",
                rejectRestaurant(id, reasonJson(""), admin()));

        assertNoLeaks();
    }

    @Test
    void notFoundResponsesLeakNothing() {
        long id = submitApplication();
        Identity stranger = Identity.merchant(4242);

        expectError("chủ quán chưa có hồ sơ xem hồ sơ", 404, "RESTAURANT_NOT_FOUND", get(ME, stranger));
        expectError("chủ quán chưa có hồ sơ sửa hồ sơ", 404, "RESTAURANT_NOT_FOUND",
                putJson(ME, stranger, updateJson("Quán Mới")));
        expectError("chủ quán chưa có hồ sơ nộp giấy", 404, "RESTAURANT_NOT_FOUND",
                upload(stranger, "BUSINESS_LICENSE", leakyUpload()));
        expectError("tải giấy không có", 404, "DOCUMENT_NOT_FOUND", get(ME + "/documents/99999999/file", owner()));
        expectError("tải giấy của người khác", 404, "DOCUMENT_NOT_FOUND",
                get(ME + "/documents/" + documentIds(id).get(0) + "/file", stranger));
        expectError("Admin xem hồ sơ không có", 404, "RESTAURANT_NOT_FOUND", get(restaurantPath(99999999), admin()));
        expectError("Admin tải giấy không có", 404, "DOCUMENT_NOT_FOUND",
                get(documentPath(id, 99999999) + "/file", admin()));
        expectError("Admin duyệt giấy không có", 404, "DOCUMENT_NOT_FOUND",
                approveDocument(id, 99999999, admin()));

        assertNoLeaks();
    }

    @Test
    void conflictResponsesLeakNothing() {
        long id = submitApplication();

        expectError("nộp hồ sơ lần hai", 409, "RESTAURANT_ALREADY_EXISTS",
                postMultipart(RestaurantRequests.SUBMIT_PATH, owner(), leakySubmit()));
        expectError("nộp giấy khi hồ sơ chờ duyệt", 409, "RESTAURANT_LOCKED",
                upload(owner(), "BUSINESS_LICENSE", leakyUpload()));
        expectError("sửa hồ sơ khi hồ sơ chờ duyệt", 409, "RESTAURANT_LOCKED",
                putJson(ME, owner(), updateJson(versionSeenBy(owner()), "Quán Mới")));
        expectError("duyệt hồ sơ khi giấy chưa duyệt", 409, "DOCUMENTS_NOT_APPROVED", approveRestaurant(id, admin()));
        approveEverything(id);
        expectError("duyệt hồ sơ lần hai", 409, "ALREADY_PROCESSED", approveRestaurant(id, admin()));

        assertNoLeaks();
    }

    @Test
    void payloadTooLargeResponsesLeakNothing() {
        submitApplication();

        expectError("nộp giấy quá 10 MiB", 413, "PAYLOAD_TOO_LARGE",
                upload(owner(), "BUSINESS_LICENSE", new Multipart().filePadded("file", LICENSE_NAME, "application/pdf",
                        pdfHeaderWithMarker(), 10 * TestFiles.MIB + 1)));
        expectError("nộp hồ sơ có tệp quá 10 MiB", 413, "PAYLOAD_TOO_LARGE",
                postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(7777),
                        leakySubmit().without("businessLicense").filePadded("businessLicense", LICENSE_NAME,
                                "application/pdf", pdfHeaderWithMarker(), 10 * TestFiles.MIB + 1)));

        assertNoLeaks();
    }

    @Test
    void aMissingFileTurnsInto500WithoutLeaking() throws IOException {
        long id = submitApplication();
        long documentId = documentIds(id).get(0);
        String key = jdbc.queryForObject("SELECT file_url FROM restaurant_documents WHERE id = ?", String.class,
                documentId);
        Files.delete(documentsDir().resolve(key));

        expectError("chủ quán tải giấy mất tệp", 500, "DOCUMENT_FILE_MISSING",
                get(ME + "/documents/" + documentId + "/file", owner()));
        expectError("Admin tải giấy mất tệp", 500, "DOCUMENT_FILE_MISSING",
                get(documentPath(id, documentId) + "/file", admin()));

        assertThat(count(APP_LOGGER, null)).as("luồng 500 có bản ghi của logger %s", APP_LOGGER).isGreaterThanOrEqualTo(1);
        assertNoLeaks();
    }

    @Test
    void aDatabaseFailureTurnsInto500WithoutLeaking() {
        long id = submitApplication();
        approveEverything(id);
        doAnswer(this::failDatabase).when(documentRepository).save(any(RestaurantDocument.class));
        doAnswer(this::failDatabase).when(documentRepository).saveAndFlush(any(RestaurantDocument.class));
        doAnswer(this::failDatabase).when(documentRepository).saveAll(any());
        doAnswer(this::failDatabase).when(documentRepository).saveAllAndFlush(any());

        expectError("nộp giấy mới khi DB lỗi", 500, "INTERNAL_ERROR", upload(owner(), "BUSINESS_LICENSE", leakyUpload()));

        assertThat(count(APP_LOGGER, null)).as("luồng 500 có bản ghi của logger %s", APP_LOGGER).isGreaterThanOrEqualTo(1);
        assertNoLeaks();
    }

    private static final String DOCUMENTS_CONSTRAINT = "ck_leak_test_documents_no_zzq";
    private static final String RESTAURANTS_CONSTRAINT = "ck_leak_test_restaurants_no_zzq";

    private boolean constraintExists(String name) {
        return !jdbc.queryForList("SELECT 1 FROM pg_constraint WHERE conname = ?", Integer.class, name).isEmpty();
    }

    /** Dọn an toàn và khẳng định hai ràng buộc tạm của ca PostgreSQL thật đã được gỡ, dù ca đỏ hay xanh. */
    @AfterEach
    void theTemporaryConstraintsAreGone() {
        jdbc.execute("ALTER TABLE restaurant_documents DROP CONSTRAINT IF EXISTS " + DOCUMENTS_CONSTRAINT);
        jdbc.execute("ALTER TABLE restaurants DROP CONSTRAINT IF EXISTS " + RESTAURANTS_CONSTRAINT);
        assertThat(constraintExists(DOCUMENTS_CONSTRAINT)).as("ràng buộc tạm %s đã được gỡ", DOCUMENTS_CONSTRAINT)
                .isFalse();
        assertThat(constraintExists(RESTAURANTS_CONSTRAINT)).as("ràng buộc tạm %s đã được gỡ", RESTAURANTS_CONSTRAINT)
                .isFalse();
    }

    static Stream<Arguments> tablesWhoseRowPostgresRejects() {
        return Stream.of(
                Arguments.of("restaurant_documents", DOCUMENTS_CONSTRAINT, "CHECK (file_name NOT LIKE '%ZZQ%')"),
                Arguments.of("restaurants", RESTAURANTS_CONSTRAINT,
                        "CHECK (phone NOT LIKE '%0987654321%' AND street NOT LIKE '%ZZQ%')"));
    }

    /**
     * Lỗi THẬT của PostgreSQL: một ràng buộc {@code CHECK} tạm cấm giá trị đặc trưng nên khi nộp hồ sơ PostgreSQL tự trả lỗi
     * kèm "Failing row contains (...)" chứa nội dung dòng bị từ chối: với {@code restaurant_documents} là tên tệp gốc, khóa
     * lưu và loại tệp; với {@code restaurants} là số điện thoại và địa chỉ đường. Phản hồi phải là 500
     * {@code INTERNAL_ERROR} chung, đã rollback, kho tệp trống; log (mọi mức, mọi logger, {@code org.springframework.web} ở
     * DEBUG) không được chứa tên tệp gốc, khóa lưu, số điện thoại hay địa chỉ, nhưng PHẢI còn tên lớp ngoại lệ để chẩn đoán.
     * {@code GlobalExceptionHandler} chỉ ghi tên lớp ngoại lệ và nguyên nhân gốc (T018); {@code application.yml} tắt
     * {@code org.hibernate.orm.jdbc.error} và ghim {@code ExceptionHandlerExceptionResolver} ở INFO. Ràng buộc tạm được gỡ
     * trong {@code finally} và kiểm lại ở {@code @AfterEach}.
     */
    @ParameterizedTest(name = "PostgreSQL từ chối dòng của bảng {0}")
    @MethodSource("tablesWhoseRowPostgresRejects")
    void aRealPostgresConstraintErrorTurnsInto500WithoutLeakingTheFailingRow(String table, String constraint,
            String check) {
        jdbc.execute("ALTER TABLE " + table + " ADD CONSTRAINT " + constraint + " " + check);
        try {
            assertThat(constraintExists(constraint)).as("ràng buộc tạm đã được thêm").isTrue();

            expectError("nộp hồ sơ khi PostgreSQL từ chối dòng của " + table, 500, "INTERNAL_ERROR",
                    postMultipart(RestaurantRequests.SUBMIT_PATH, owner(), leakySubmit()));

            // lỗi là của chính PostgreSQL (không phải mô phỏng), giao dịch đã rollback, tệp mới đã được dọn
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurants", Long.class)).as("đã rollback").isZero();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM restaurant_documents", Long.class)).isZero();
            assertThat(StoreState.filesIn(documentsDir())).as("tệp mới đã được dọn").isEmpty();
            // vẫn chẩn đoán được: log có tên lớp ngoại lệ và tên lớp nguyên nhân gốc do PostgreSQL ném
            List<String> texts = events().stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.ERROR))
                    .map(RestaurantLogLeakTest::text).toList();
            assertThat(texts).as("bản ghi ERROR có tên lớp ngoại lệ").anyMatch(t -> t.contains("DataIntegrityViolationException"));
            assertThat(texts).as("bản ghi ERROR có tên lớp nguyên nhân gốc").anyMatch(t -> t.contains("PSQLException"));
            assertThat(count(APP_LOGGER, Level.ERROR)).as("có bản ghi ERROR của logger %s", APP_LOGGER)
                    .isGreaterThanOrEqualTo(1);
            assertNoLeaks();
        } finally {
            jdbc.execute("ALTER TABLE " + table + " DROP CONSTRAINT IF EXISTS " + constraint);
        }
        assertThat(constraintExists(constraint)).as("ràng buộc tạm đã được gỡ").isFalse();
    }

    // ===== đối chứng (c): bộ kiểm có khả năng bắt =====

    private static String firstLeakKind(List<String> found) {
        return found.isEmpty() ? "" : found.get(0);
    }

    static Stream<Arguments> leaksTheChecksMustCatch() {
        String dir = documentsDir().toString();
        byte[] marker = FILE_MARKER.getBytes(StandardCharsets.US_ASCII);
        List<Arguments> cases = new ArrayList<>();
        cases.add(Arguments.of("đường dẫn kho dạng \\", "Không mở được tệp " + dir + "\\a.pdf"));
        cases.add(Arguments.of("đường dẫn kho dạng /", "Không mở được tệp " + dir.replace('\\', '/') + "/a.pdf"));
        cases.add(Arguments.of("đường dẫn kho dạng \\\\ (JSON)", "{\"m\":\"" + dir.replace("\\", "\\\\") + "\"}"));
        cases.add(Arguments.of("tên thư mục tạm", "đọc " + documentsDir().getFileName() + " thất bại"));
        cases.add(Arguments.of("nội dung tệp dạng chữ", "dòng đầu: " + FILE_MARKER));
        cases.add(Arguments.of("nội dung tệp dạng hex thường", "byte " + hex(marker, false)));
        cases.add(Arguments.of("nội dung tệp dạng hex hoa", "byte " + hex(marker, true)));
        for (int shift = 0; shift <= 2; shift++) {
            byte[] container = ("a".repeat(shift) + FILE_MARKER + "tiep-theo-zz").getBytes(StandardCharsets.US_ASCII);
            cases.add(Arguments.of("nội dung tệp dạng base64 chuẩn, lệch " + shift,
                    "data=" + Base64.getEncoder().encodeToString(container)));
            cases.add(Arguments.of("nội dung tệp dạng base64 URL, lệch " + shift,
                    "data=" + Base64.getUrlEncoder().withoutPadding().encodeToString(container)));
        }
        cases.add(Arguments.of("tên tệp gốc giấy phép", "tải lên " + LICENSE_NAME));
        cases.add(Arguments.of("tên tệp gốc chứng nhận", "tải lên " + CERT_NAME));
        cases.add(Arguments.of("số điện thoại dạng liền", "gọi " + PHONE_COMPACT));
        cases.add(Arguments.of("số điện thoại dạng cách", "gọi " + PHONE_SPACED));
        cases.add(Arguments.of("địa chỉ đường", "giao tới " + STREET));
        cases.add(Arguments.of("lý do từ chối", "lý do: " + REASON));
        return cases.stream();
    }

    @ParameterizedTest(name = "bộ kiểm log bắt được: {0}")
    @MethodSource("leaksTheChecksMustCatch")
    void theLogCheckCatchesEachKindOfLeak(String kind, String leakyText) {
        assertThat(leaksInLog("log giả", leakyText, List.of())).as(kind).isNotEmpty();
    }

    @ParameterizedTest(name = "bộ kiểm thân lỗi bắt được: {0}")
    @MethodSource("leaksTheChecksMustCatch")
    void theErrorBodyCheckCatchesEachKindOfLeak(String kind, String leakyText) {
        assertThat(leaksInResponse("thân lỗi giả", leakyText, true, List.of())).as(kind).isNotEmpty();
    }

    @Test
    void theStorageKeyIsCaughtWhenItIsInALog() {
        String key = UUID.randomUUID() + ".pdf";

        assertThat(leaksInLog("log giả", "đã ghi " + key, List.of(key))).isNotEmpty();
        assertThat(leaksInResponse("thân giả", "{\"k\":\"" + key + "\"}", false, List.of(key))).isNotEmpty();
    }

    static Stream<Arguments> internalLeaksTheErrorBodyCheckMustCatch() {
        return Stream.of(
                Arguments.of("tên ngoại lệ", "{\"message\":\"java.lang.IllegalStateException: hỏng\"}"),
                Arguments.of("gói spring", "{\"message\":\"org.springframework.dao.DataAccessException\"}"),
                Arguments.of("gói hibernate", "{\"message\":\"org.hibernate.exception.JDBCConnectionException\"}"),
                Arguments.of("gói jakarta", "{\"message\":\"jakarta.persistence.PersistenceException\"}"),
                Arguments.of("dấu vết ngăn xếp", "at vn.giaodoan.restaurant.document.DocumentUploadService.upload(X.java:1)"),
                Arguments.of("Caused by", "Caused by: lỗi gốc"),
                Arguments.of("SQL insert", "could not execute: insert into restaurant_documents (file_url) values (?)"),
                Arguments.of("SQL select", "SELECT * FROM restaurants WHERE id = 1"),
                Arguments.of("SQL update", "update restaurants set name = 'x' where id = 1"),
                Arguments.of("SQL delete", "delete from restaurant_documents where id = 1"),
                Arguments.of("constraint của PostgreSQL", "violates unique constraint \"uq_restaurant_cuisines_position\""),
                Arguments.of("ERROR: của PostgreSQL", "ERROR: duplicate key value"));
    }

    @ParameterizedTest(name = "bộ kiểm thân lỗi bắt được: {0}")
    @MethodSource("internalLeaksTheErrorBodyCheckMustCatch")
    void theErrorBodyCheckCatchesClassNamesStackTracesAndSql(String kind, String leakyBody) {
        assertThat(leaksInResponse("thân lỗi giả", leakyBody, true, List.of())).as(kind).isNotEmpty();
    }

    @Test
    void aCleanErrorBodyAndACleanLogAreNotFlagged() {
        String body = "{\"code\":\"INTERNAL_ERROR\",\"message\":\"Đã xảy ra lỗi, vui lòng thử lại sau\"}";
        String log = "Tệp của giấy tờ 12 không còn trong kho";

        assertThat(leaksInResponse("thân lỗi sạch", body, true, List.of(UUID.randomUUID() + ".pdf"))).isEmpty();
        assertThat(leaksInLog("log sạch", log, List.of(UUID.randomUUID() + ".pdf"))).isEmpty();
    }

    @Test
    void aValidResponseMayCarryTheFileNameButNotTheErrorBody() {
        String valid = "{\"id\":1,\"fileName\":\"" + LICENSE_NAME + "\",\"status\":\"PENDING\"}";

        assertThat(leaksInResponse("phản hồi hợp lệ", valid, false, List.of())).isEmpty();
        assertThat(leaksInResponse("thân lỗi", valid, true, List.of())).isNotEmpty();
    }

    @Test
    void theAggregateCheckFailsWhenALogRecordLeaksThePath() {
        expect("xem hồ sơ", 404, get(ME, Identity.merchant(5151)));
        assertNoLeaks();
        Logger appLogger = (Logger) LoggerFactory.getLogger(APP_LOGGER + ".control");
        capture.events.add(new LoggingEvent(Logger.class.getName(), appLogger, Level.DEBUG,
                "đọc " + documentsDir() + "\\giay.pdf", null, null));

        assertThatThrownBy(this::assertNoLeaks).isInstanceOf(AssertionError.class).hasMessageContaining("đường dẫn kho");
    }

    @Test
    void theAggregateCheckFailsWhenAnErrorResponseLeaksTheOriginalFileName() {
        Response clean = expect("xem hồ sơ", 404, get(ME, Identity.merchant(5151)));
        assertNoLeaks();
        ObjectNode leaky = (ObjectNode) clean.json();
        leaky.put("message", "không đọc được " + LICENSE_NAME);
        seen.add(new Seen("phản hồi lỗi giả", new Response(404, clean.headers(),
                leaky.toString().getBytes(StandardCharsets.UTF_8)), false));

        assertThatThrownBy(this::assertNoLeaks).isInstanceOf(AssertionError.class).hasMessageContaining("tên tệp gốc");
    }

    // ===== đối chứng (a): bộ bắt log hoạt động =====

    @Test
    void theCaptureSeesDebugRecordsOfBothLoggerFamilies() {
        submitApplication();
        get(ME, owner());
        LoggerFactory.getLogger(APP_LOGGER + ".control").debug("bản ghi DEBUG do test phát ra");

        assertThat(count(WEB_LOGGER, Level.DEBUG)).as("DEBUG của %s", WEB_LOGGER).isGreaterThanOrEqualTo(6);
        assertThat(count(APP_LOGGER, Level.DEBUG)).as("DEBUG của %s (bản ghi điều khiển)", APP_LOGGER)
                .isGreaterThanOrEqualTo(1);
    }

    @Test
    void theLoggerLevelsAreDebugDuringTheTestAndTheOriginalLevelsAreRestoredAfterwards() {
        for (String name : List.of(WEB_LOGGER, APP_LOGGER)) {
            assertThat(((Logger) LoggerFactory.getLogger(name)).getLevel()).as(name).isEqualTo(Level.DEBUG);
        }
        assertThat(originalLevels).as("mức cũ đã được ghi lại để khôi phục").containsKeys(WEB_LOGGER, APP_LOGGER);
    }

    // ===== thực đơn (tính năng 005, T088) =====
    // Luồng món không được đưa vào log: nội dung ảnh, đường dẫn kho ảnh, khóa <UUID>.<jpg|png>, token Authorization hay
    // thân yêu cầu (tên, mô tả, tên tệp gốc, lý do, phần multipart). ETag mang khóa tệp hợp lệ theo
    // contracts/dish-image.md nên header phản hồi 200/304 không bị quét khóa.

    private static final String DISH_CONTENT = "ZZ-NOI-DUNG-ANH-MON-KHONG-DUOC-LO-ZZ";
    private static final String DISH_NAME = "Mon Rieng ZZQ-TEN-MON";
    private static final String DISH_DESCRIPTION = "ZZQ-MO-TA-MON-KHONG-DUOC-GHI-LOG";
    private static final String DISH_FILE_NAME = "anh-ZZQ-TEN-TEP-ANH.png";
    private static final String DISH_REASON = "ZZQ-LY-DO-MON-KHONG-DUOC-GHI-LOG";
    private static final String TOKEN = "ZZQ-TOKEN-KHONG-DUOC-GHI-LOG.abc.def";
    private static final String MULTIPART_PART = "Content-Disposition: form-data";
    private static final String ADMIN_DISH = "/admin/dishes/";

    private static byte[] imageWithMarker(byte[] header, long size) {
        byte[] marker = DISH_CONTENT.getBytes(StandardCharsets.US_ASCII);
        byte[] data = TestFiles.padded(header, size);
        System.arraycopy(marker, 0, data, header.length, marker.length);
        return data;
    }

    private static byte[] dishPng() {
        return imageWithMarker(TestFiles.PNG_HEADER, 200);
    }

    private static Multipart leakyDish(byte[] image) {
        return new Multipart()
                .field("name", DISH_NAME)
                .field("description", DISH_DESCRIPTION)
                .field("price", "55000")
                .file("image", DISH_FILE_NAME, "image/png", image);
    }

    private static List<Needle> dishPathNeedles() {
        String dir = dishImagesDir().toString();
        List<Needle> needles = new ArrayList<>();
        add(needles, "đường dẫn kho ảnh", dir, dir.replace('\\', '/'), dir.replace("\\", "\\\\"),
                dishImagesDir().getFileName().toString());
        return needles;
    }

    /** Quét một bản ghi log hoặc một thân lỗi của luồng thực đơn. */
    private static List<String> dishLeaksInLog(String where, String text, List<String> keys) {
        List<String> found = new ArrayList<>();
        scan(found, where, text, dishPathNeedles());
        scan(found, where, text, keyNeedles(keys));
        byte[] marker = DISH_CONTENT.getBytes(StandardCharsets.US_ASCII);
        List<Needle> needles = new ArrayList<>();
        add(needles, "nội dung ảnh (chữ)", DISH_CONTENT);
        add(needles, "nội dung ảnh (hex)", hex(marker, false), hex(marker, true));
        add(needles, "nội dung ảnh (base64)", base64Forms(DISH_CONTENT).toArray(String[]::new));
        add(needles, "token Authorization", TOKEN);
        add(needles, "thân yêu cầu (tên món)", DISH_NAME);
        add(needles, "thân yêu cầu (mô tả)", DISH_DESCRIPTION);
        add(needles, "thân yêu cầu (tên tệp gốc)", DISH_FILE_NAME);
        add(needles, "thân yêu cầu (lý do)", DISH_REASON);
        add(needles, "thân yêu cầu (phần multipart)", MULTIPART_PART);
        scan(found, where, text, needles);
        return found;
    }

    /** Gom khóa của tệp đang có trong kho ảnh và mọi {@code image_url} đã lưu (gọi trước khi tệp cũ bị xóa). */
    private void collectKeys(LinkedHashSet<String> keys) {
        keys.addAll(StoreState.filesIn(dishImagesDir()));
        keys.addAll(jdbc.queryForList("SELECT image_url FROM dishes WHERE image_url IS NOT NULL", String.class));
    }

    private void assertNoDishLeaks(LinkedHashSet<String> keys) {
        assertCaptureIsLive();
        assertThat(keys).as("có khóa ảnh để phép quét bắt được").isNotEmpty()
                .allMatch(k -> k.matches("[0-9a-f-]{36}\\.(png|jpg)"));
        List<String> problems = new ArrayList<>();
        for (ILoggingEvent event : events()) {
            problems.addAll(dishLeaksInLog("log " + event.getLevel() + " " + event.getLoggerName(), text(event),
                    List.copyOf(keys)));
        }
        assertThat(problems).as("rò rỉ trong log của luồng thực đơn").isEmpty();
    }

    /** Gửi yêu cầu kèm header {@code Authorization} như Gateway chuyển tiếp. */
    private Response sendWithToken(HttpRequest request) {
        return send(HttpRequest.newBuilder(request, (name, value) -> true)
                .header("Authorization", "Bearer " + TOKEN).build());
    }

    private Response dishUpload(String method, String path, Multipart body) {
        return sendWithToken(multipartRequest(method, path, owner(), body, false));
    }

    private Response imageGet(String path, Identity who, String... extraHeaders) {
        return getWith(path, who, Stream.concat(Stream.of("Authorization", "Bearer " + TOKEN),
                Stream.of(extraHeaders)).toArray(String[]::new));
    }

    private Response adminDecision(String path, String json) {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri(path))
                .header("X-User-Id", admin().userId().toString())
                .header("X-User-Roles", admin().roles())
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
        return sendWithToken(builder.build());
    }

    private void approvedShop() {
        fixtures().restaurant(OWNER).approval(ApprovalStatus.APPROVED).create();
    }

    private long createLeakyDish() {
        return expect("thêm món", 201, dishUpload("POST", RestaurantRequests.DISHES_PATH, leakyDish(dishPng())))
                .json().get("id").asLong();
    }

    private long dishVersion(long dishId) {
        return jdbc.queryForObject("SELECT version FROM dishes WHERE id = ?", Long.class, dishId);
    }

    @Test
    void creatingEditingReviewingAndDownloadingADishLeaksNothingIntoTheLog() {
        approvedShop();
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        long id = createLeakyDish();
        collectKeys(keys);
        String ownerImage = RestaurantRequests.dishPath(id) + "/image";

        assertThat(trackFile("chủ quán tải ảnh", imageGet(ownerImage, owner())).status()).isEqualTo(200);
        assertThat(trackFile("Admin tải ảnh", imageGet(ADMIN_DISH + id + "/image", admin())).status()).isEqualTo(200);
        expect("Admin từ chối món", 200, adminDecision(ADMIN_DISH + id + "/reject", reasonJson(DISH_REASON)));
        expect("sửa món kèm ảnh mới", 200, dishUpload("PUT", RestaurantRequests.dishPath(id),
                RestaurantRequests.validDishEdit(dishVersion(id))
                        .replaceField("name", DISH_NAME + " 2")
                        .replaceField("description", DISH_DESCRIPTION + " 2")
                        .file("image", DISH_FILE_NAME, "image/jpeg", imageWithMarker(TestFiles.JPEG_HEADER, 300))));
        collectKeys(keys);
        Response approved = expect("Admin duyệt món", 200, adminDecision(ADMIN_DISH + id + "/approve", ""));
        assertThat(approved.json().get("approvalStatus").asString()).isEqualTo("APPROVED");

        Response publicImage = trackFile("ảnh công khai", imageGet("/dishes/" + id + "/image", Identity.anonymous()));
        assertThat(publicImage.status()).isEqualTo(200);
        assertThat(new String(publicImage.body(), StandardCharsets.ISO_8859_1)).contains(DISH_CONTENT);
        Response notModified = trackFile("ảnh công khai 304",
                imageGet("/dishes/" + id + "/image", Identity.anonymous(), "If-None-Match", publicImage.header("ETag")));
        assertThat(notModified.status()).isEqualTo(304);

        assertThat(keys).as("khóa của ảnh cũ và ảnh mới").hasSize(2);
        assertNoDishLeaks(keys);
    }

    @Test
    void rejectedDishUploadsLeakNothingIntoTheLog() {
        approvedShop();
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        long id = createLeakyDish();
        collectKeys(keys);

        expectError("ảnh không phải PNG", 400, "VALIDATION_ERROR", dishUpload("POST", RestaurantRequests.DISHES_PATH,
                leakyDish(DISH_CONTENT.getBytes(StandardCharsets.US_ASCII))));
        expectError("giá sai", 400, "VALIDATION_ERROR", dishUpload("POST", RestaurantRequests.DISHES_PATH,
                leakyDish(dishPng()).replaceField("price", "-1")));
        expectError("ảnh quá 5 MiB", 413, "PAYLOAD_TOO_LARGE", dishUpload("POST", RestaurantRequests.DISHES_PATH,
                leakyDish(imageWithMarker(TestFiles.PNG_HEADER, 5 * TestFiles.MIB + 1))));
        expectError("sửa món đang chờ duyệt", 409, "DISH_LOCKED", dishUpload("PUT", RestaurantRequests.dishPath(id),
                RestaurantRequests.validDishEdit(dishVersion(id))
                        .replaceField("description", DISH_DESCRIPTION)
                        .file("image", DISH_FILE_NAME, "image/png", dishPng())));
        collectKeys(keys);

        assertNoDishLeaks(keys);
    }

    @Test
    void aMissingDishImageLogsOnlyTheDishIdAndLeaksNothing() throws IOException {
        approvedShop();
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        long id = createLeakyDish();
        expect("Admin duyệt món", 200, adminDecision(ADMIN_DISH + id + "/approve", ""));
        collectKeys(keys);
        Files.delete(dishImagesDir().resolve(keys.iterator().next()));

        List<Response> failures = List.of(
                expectError("chủ quán tải ảnh mất tệp", 500, "IMAGE_FILE_MISSING",
                        imageGet(RestaurantRequests.dishPath(id) + "/image", owner())),
                expectError("Admin tải ảnh mất tệp", 500, "IMAGE_FILE_MISSING",
                        imageGet(ADMIN_DISH + id + "/image", admin())),
                expectError("ảnh công khai mất tệp", 500, "IMAGE_FILE_MISSING",
                        imageGet("/dishes/" + id + "/image", Identity.anonymous())));

        for (Response failure : failures) {
            assertThat(dishLeaksInLog("thân lỗi", headersText(failure) + bodyText(failure), List.copyOf(keys)))
                    .isEmpty();
        }
        List<ILoggingEvent> errors = events().stream()
                .filter(e -> e.getLoggerName().startsWith(APP_LOGGER) && e.getLevel() == Level.ERROR).toList();
        assertThat(errors).as("mỗi lần tải một bản ghi ERROR").hasSize(3).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).isEqualTo("Tệp ảnh của món " + id + " không còn trong kho");
            assertThat(event.getArgumentArray()).containsExactly(id);
            assertThat(event.getThrowableProxy()).isNull();
        });
        assertNoDishLeaks(keys);
    }

    static Stream<Arguments> dishLeaksTheCheckMustCatch() {
        String dir = dishImagesDir().toString();
        byte[] marker = DISH_CONTENT.getBytes(StandardCharsets.US_ASCII);
        return Stream.of(
                Arguments.of("đường dẫn kho ảnh", "Không mở được " + dir + "\\a.png"),
                Arguments.of("tên thư mục tạm", "đọc " + dishImagesDir().getFileName() + " thất bại"),
                Arguments.of("nội dung ảnh dạng chữ", "đầu tệp " + DISH_CONTENT),
                Arguments.of("nội dung ảnh dạng hex", "byte " + hex(marker, false)),
                Arguments.of("nội dung ảnh dạng base64", "data=" + Base64.getEncoder().encodeToString(marker)),
                Arguments.of("token", "Authorization: Bearer " + TOKEN),
                Arguments.of("tên món", "Read [name=" + DISH_NAME + "]"),
                Arguments.of("mô tả", "Read [description=" + DISH_DESCRIPTION + "]"),
                Arguments.of("tên tệp gốc", "tải lên " + DISH_FILE_NAME),
                Arguments.of("lý do", "Read [ReviewRequest[reason=" + DISH_REASON + "]]"),
                Arguments.of("phần multipart", MULTIPART_PART + "; name=\"price\""));
    }

    @ParameterizedTest(name = "bộ kiểm log thực đơn bắt được: {0}")
    @MethodSource("dishLeaksTheCheckMustCatch")
    void theDishLogCheckCatchesEachKindOfLeak(String kind, String leakyText) {
        assertThat(dishLeaksInLog("log giả", leakyText, List.of())).as(kind).isNotEmpty();
    }

    @Test
    void theDishLogCheckCatchesAStorageKeyAndAcceptsTheMissingFileMessage() {
        String key = UUID.randomUUID() + ".jpg";

        assertThat(dishLeaksInLog("log giả", "đã ghi " + key, List.of(key))).isNotEmpty();
        assertThat(dishLeaksInLog("log sạch", "Tệp ảnh của món 12 không còn trong kho", List.of(key))).isEmpty();
    }
}
