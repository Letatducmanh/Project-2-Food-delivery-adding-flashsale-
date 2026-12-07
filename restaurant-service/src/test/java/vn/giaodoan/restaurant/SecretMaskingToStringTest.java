package vn.giaodoan.restaurant;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.support.RestaurantIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * US1: bí mật không rò ra ngoài qua {@code toString()} và log (constitution: không đưa nội dung tệp giấy tờ hay đường
 * dẫn nội bộ vào log).
 *
 * <p>Phủ: FR-011 (tên lưu và đường dẫn kho không lộ), FR-012 (giấy tờ không công khai), FR-041 (lỗi và log không chứa
 * thân yêu cầu, nội dung tệp, đường dẫn nội bộ). Phần một kiểm {@code toString()} của mọi record yêu cầu trong
 * {@code vn.giaodoan.restaurant} có mang tệp hoặc byte (hiện là {@code SubmitRestaurantForm}): chỉ được ghi dung lượng,
 * không ghi byte, nội dung hay tên tệp gốc. Phần hai bật log {@code org.springframework.web} ở DEBUG khi nộp hồ sơ và
 * khẳng định log không chứa nội dung tệp hay đường dẫn tuyệt đối của kho tệp.
 */
class SecretMaskingToStringTest extends RestaurantIntegrationTest {

    private static final String BASE_PACKAGE = "vn.giaodoan.restaurant";
    private static final String SECRET_MARKER = "NOI-DUNG-BI-MAT-";

    // ----- toString() của record yêu cầu -----

    /** Mọi record của mã chính trong gói service có thành phần {@code MultipartFile} hoặc {@code byte[]} (record yêu cầu mang tệp). */
    private static List<Class<?>> recordsCarryingFiles() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(Record.class));
        List<Class<?>> found = new ArrayList<>();
        for (var definition : scanner.findCandidateComponents(BASE_PACKAGE)) {
            Class<?> type = Class.forName(definition.getBeanClassName());
            if (type.getProtectionDomain().getCodeSource().getLocation().toString().contains("test-classes")) {
                continue; // record của chính test (ví dụ Response, Part), không phải mã của service
            }
            boolean carriesFile = Arrays.stream(type.getRecordComponents())
                    .anyMatch(c -> MultipartFile.class.isAssignableFrom(c.getType()) || c.getType() == byte[].class);
            if (carriesFile) {
                found.add(type);
            }
        }
        return found;
    }

    private static byte[] secretBytes(int size) {
        byte[] data = new byte[size];
        byte[] marker = (SECRET_MARKER + UUID.randomUUID()).getBytes(StandardCharsets.US_ASCII);
        Arrays.fill(data, (byte) 'x');
        System.arraycopy(TestFiles.PDF_HEADER, 0, data, 0, TestFiles.PDF_HEADER.length);
        System.arraycopy(marker, 0, data, TestFiles.PDF_HEADER.length, marker.length);
        return data;
    }

    /** Dựng một thể hiện của record bằng hàm khởi tạo chính; mỗi tệp có dung lượng và tên gốc riêng. */
    private static Object instantiate(Class<?> type, List<Integer> sizes, List<String> fileNames) throws Exception {
        RecordComponent[] components = type.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        int fileIndex = 0;
        for (int i = 0; i < components.length; i++) {
            Class<?> componentType = components[i].getType();
            types[i] = componentType;
            if (MultipartFile.class.isAssignableFrom(componentType)) {
                values[i] = new MockMultipartFile(components[i].getName(), fileNames.get(fileIndex),
                        "application/pdf", secretBytes(sizes.get(fileIndex)));
                fileIndex++;
            } else if (componentType == byte[].class) {
                values[i] = secretBytes(sizes.get(fileIndex++));
            } else if (componentType == String.class) {
                values[i] = "gia-tri-" + components[i].getName();
            } else if (componentType == Long.class) {
                values[i] = 15000L;
            } else if (componentType == Integer.class) {
                values[i] = 1;
            } else if (List.class.isAssignableFrom(componentType)) {
                values[i] = List.of();
            } else {
                values[i] = null;
            }
        }
        Constructor<?> constructor = type.getDeclaredConstructor(types);
        constructor.setAccessible(true);
        return constructor.newInstance(values);
    }

    @Test
    void submitRestaurantFormIsARecordThatCarriesTheTwoFiles() throws Exception {
        assertThat(recordsCarryingFiles()).extracting(Class::getSimpleName).contains("SubmitRestaurantForm");
    }

    @Test
    void toStringOfEveryRequestRecordCarryingFilesNeverHoldsBytesContentOrOriginalNames() throws Exception {
        List<Class<?>> records = recordsCarryingFiles();
        assertThat(records).as("có ít nhất một record yêu cầu mang tệp").isNotEmpty();

        for (Class<?> type : records) {
            int fileCount = (int) Arrays.stream(type.getRecordComponents())
                    .filter(c -> MultipartFile.class.isAssignableFrom(c.getType()) || c.getType() == byte[].class)
                    .count();
            List<Integer> sizes = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (int i = 0; i < fileCount; i++) {
                sizes.add(4321 + 111 * i);
                names.add("giay-phep-bi-mat-" + i + ".pdf");
            }

            String text = instantiate(type, sizes, names).toString();

            assertThat(text).as("toString của %s", type.getSimpleName())
                    .doesNotContain(SECRET_MARKER)
                    .doesNotContain("%PDF")
                    .doesNotContain("[B@")
                    .doesNotContain("giay-phep-bi-mat")
                    .doesNotContain("MockMultipartFile")
                    .doesNotContain("org.springframework");
            for (int size : sizes) {
                assertThat(text).as("%s ghi dung lượng %d", type.getSimpleName(), size).contains(String.valueOf(size));
            }
        }
    }

    @Test
    void toStringStillShowsTheNonSecretTextFieldsSoLogsStayUseful() throws Exception {
        Class<?> form = recordsCarryingFiles().stream().filter(t -> t.getSimpleName().equals("SubmitRestaurantForm"))
                .findFirst().orElseThrow();

        String text = instantiate(form, List.of(100, 200), List.of("a.pdf", "b.png")).toString();

        assertThat(text).contains("SubmitRestaurantForm").contains("gia-tri-name");
    }

    /**
     * T065: {@code UpdateRestaurantRequest} mang số điện thoại và địa chỉ của quán; {@code toString()} không được ghi hai
     * giá trị đó (vẫn ghi các trường không nhạy cảm để log còn hữu ích). Dựng bằng chính Jackson như khi nhận thân yêu cầu.
     */
    @Test
    void toStringOfUpdateRestaurantRequestNeverHoldsThePhoneOrTheStreet() {
        String json = "{\"version\":3,\"name\":\"Quan Hien Thi\",\"phone\":\"0987654321\","
                + "\"street\":\"SO-NHA-BI-MAT 12 Duong Kin\",\"ward\":\"Phuong Hien Thi\","
                + "\"province\":\"Tinh Hien Thi\",\"deliveryFee\":15000,\"cuisineIds\":[2,1]}";

        vn.giaodoan.restaurant.restaurant.UpdateRestaurantRequest request = JSON.readValue(json,
                vn.giaodoan.restaurant.restaurant.UpdateRestaurantRequest.class);
        String text = request.toString();

        assertThat(request.phone()).as("đối tượng thật có mang số điện thoại").isEqualTo("0987654321");
        assertThat(text).doesNotContain("0987654321").doesNotContain("SO-NHA-BI-MAT").doesNotContain("Duong Kin");
        assertThat(text).contains("UpdateRestaurantRequest").contains("Quan Hien Thi").contains("Phuong Hien Thi")
                .contains("Tinh Hien Thi").contains("15000").contains("[2,1]");
    }

    /**
     * T088: {@code RestaurantView} là thân phản hồi; Spring ghi {@code toString()} của nó ở dòng {@code Writing [...]} khi
     * {@code org.springframework.web} ở DEBUG. {@code toString()} không được ghi số điện thoại, địa chỉ, lý do từ chối hay
     * các giấy tờ đi kèm (tên tệp gốc); chỉ ghi mã, phiên bản, chủ quán và hai trạng thái. JSON trả ra không đổi (thành phần
     * của record vẫn mang đủ dữ liệu).
     */
    @Test
    void toStringOfRestaurantViewNeverHoldsThePhoneTheStreetTheReviewNoteOrTheDocuments() {
        vn.giaodoan.restaurant.document.DocumentView document = new vn.giaodoan.restaurant.document.DocumentView(11L,
                vn.giaodoan.restaurant.document.DocumentType.BUSINESS_LICENSE, "Giay-phep-BI-MAT-ZZQ.pdf",
                "application/pdf", 1234, vn.giaodoan.restaurant.document.DocumentStatus.REJECTED,
                "LY-DO-GIAY-BI-MAT-ZZQ", 1L, "2026-11-21T09:00:00Z", "2026-11-20T09:00:00Z");
        vn.giaodoan.restaurant.restaurant.RestaurantView view = new vn.giaodoan.restaurant.restaurant.RestaurantView(7L,
                3, 42L, "Quan Hien Thi", "0987654321", "SO-NHA-BI-MAT-ZZQ 12 Duong Kin", "Phuong Hien Thi",
                "Tinh Hien Thi", 15000L, vn.giaodoan.restaurant.restaurant.ApprovalStatus.REJECTED,
                "LY-DO-HO-SO-BI-MAT-ZZQ", 1L, "2026-11-21T09:00:00Z",
                vn.giaodoan.restaurant.restaurant.OperatingStatus.PAUSED, "2026-11-20T09:00:00Z", List.of(),
                List.of(document), null, false, false);

        String text = view.toString();

        assertThat(view.phone()).as("đối tượng thật có mang số điện thoại").isEqualTo("0987654321");
        assertThat(JSON.writeValueAsString(view)).as("JSON trả ra vẫn đủ dữ liệu").contains("0987654321")
                .contains("SO-NHA-BI-MAT-ZZQ 12 Duong Kin").contains("LY-DO-HO-SO-BI-MAT-ZZQ")
                .contains("Giay-phep-BI-MAT-ZZQ.pdf");
        assertThat(text).doesNotContain("0987654321").doesNotContain("SO-NHA-BI-MAT-ZZQ").doesNotContain("Duong Kin")
                .doesNotContain("LY-DO-HO-SO-BI-MAT-ZZQ").doesNotContain("LY-DO-GIAY-BI-MAT-ZZQ")
                .doesNotContain("Giay-phep-BI-MAT-ZZQ");
        assertThat(text).contains("RestaurantView").contains("id=7").contains("version=3").contains("ownerId=42")
                .contains("approvalStatus=REJECTED").contains("operatingStatus=PAUSED");
    }

    /**
     * T088: {@code DocumentView} mang tên tệp gốc và lý do từ chối; {@code toString()} không được ghi hai giá trị đó (hay
     * loại nội dung và dung lượng); chỉ ghi mã, loại giấy và trạng thái. JSON trả ra không đổi.
     */
    @Test
    void toStringOfDocumentViewNeverHoldsTheOriginalFileNameOrTheReviewNote() {
        vn.giaodoan.restaurant.document.DocumentView document = new vn.giaodoan.restaurant.document.DocumentView(11L,
                vn.giaodoan.restaurant.document.DocumentType.FOOD_SAFETY_CERTIFICATE, "Chung-nhan-BI-MAT-ZZQ.png",
                "image/png", 4321, vn.giaodoan.restaurant.document.DocumentStatus.REJECTED, "LY-DO-GIAY-BI-MAT-ZZQ",
                1L, "2026-11-21T09:00:00Z", "2026-11-20T09:00:00Z");

        String text = document.toString();

        assertThat(document.fileName()).as("đối tượng thật có mang tên tệp gốc").isEqualTo("Chung-nhan-BI-MAT-ZZQ.png");
        assertThat(JSON.writeValueAsString(document)).as("JSON trả ra vẫn đủ dữ liệu")
                .contains("Chung-nhan-BI-MAT-ZZQ.png").contains("LY-DO-GIAY-BI-MAT-ZZQ");
        assertThat(text).doesNotContain("Chung-nhan-BI-MAT-ZZQ").doesNotContain("LY-DO-GIAY-BI-MAT-ZZQ");
        assertThat(text).contains("DocumentView").contains("id=11").contains("docType=FOOD_SAFETY_CERTIFICATE")
                .contains("status=REJECTED");
    }

    // ----- log của org.springframework.web ở DEBUG -----

    private ListAppender<ILoggingEvent> logs;
    private Logger rootLogger;
    private Logger webLogger;
    private Level originalWebLevel;

    @BeforeEach
    void captureLogs() {
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        webLogger = (Logger) LoggerFactory.getLogger("org.springframework.web");
        originalWebLevel = webLogger.getLevel();
        webLogger.setLevel(Level.DEBUG);
        logs = new ListAppender<>();
        logs.start();
        rootLogger.addAppender(logs);
    }

    @AfterEach
    void releaseLogs() {
        rootLogger.detachAppender(logs);
        webLogger.setLevel(originalWebLevel);
    }

    /** Mọi chuỗi log đã ghi: thông điệp đã ghép tham số, tên lớp, thông điệp và stack trace của ngoại lệ. */
    private String everythingLogged() {
        StringBuilder all = new StringBuilder();
        for (ILoggingEvent event : logs.list) {
            all.append(event.getFormattedMessage()).append('\n');
            var proxy = event.getThrowableProxy();
            while (proxy != null) {
                all.append(proxy.getClassName()).append(' ').append(proxy.getMessage()).append('\n');
                for (var element : proxy.getStackTraceElementProxyArray()) {
                    all.append(element.getSTEAsString()).append('\n');
                }
                proxy = proxy.getCause();
            }
        }
        return all.toString();
    }

    private static Multipart formWithSecretFiles() {
        return RestaurantRequests.validSubmit().without("businessLicense").without("foodSafetyCertificate")
                .file("businessLicense", "giay-phep-bi-mat.pdf", "application/pdf", secretBytes(3000))
                .file("foodSafetyCertificate", "attp-bi-mat.png", "image/png", TestFiles.png());
    }

    @Test
    void aSuccessfulSubmitAtDebugLogsNeitherFileContentNorTheStoragePath() {
        Response response = postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(42), formWithSecretFiles());

        assertThat(response.status()).as(response.text()).isEqualTo(201);
        assertThat(logs.list.stream().filter(e -> e.getLoggerName().startsWith("org.springframework.web")))
                .as("log DEBUG của org.springframework.web có được ghi (bằng chứng bắt log hoạt động)").isNotEmpty();
        String logged = everythingLogged();
        assertThat(logged).doesNotContain(SECRET_MARKER).doesNotContain("%PDF").doesNotContain(documentsDir().toString());
        assertThat(response.text()).doesNotContain(SECRET_MARKER).doesNotContain(documentsDir().toString());
    }

    @Test
    void aRejectedSubmitAtDebugLogsNeitherFileContentNorTheStoragePath() {
        Multipart form = RestaurantRequests.validSubmit().without("foodSafetyCertificate")
                .file("foodSafetyCertificate", "gia.png", "image/png", secretBytes(2000));

        Response response = postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(42), form);

        assertThat(response.status()).as(response.text()).isEqualTo(400);
        String logged = everythingLogged();
        assertThat(logged).doesNotContain(SECRET_MARKER).doesNotContain("%PDF").doesNotContain(documentsDir().toString());
        assertThat(response.text()).doesNotContain(SECRET_MARKER).doesNotContain(documentsDir().toString());
    }

    @Test
    void aSecondSubmitThatConflictsAtDebugLogsNeitherFileContentNorTheStoragePath() {
        postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(42), RestaurantRequests.validSubmit());
        logs.list.clear();

        Response response = postMultipart(RestaurantRequests.SUBMIT_PATH, Identity.merchant(42), formWithSecretFiles());

        assertThat(response.status()).as(response.text()).isEqualTo(409);
        String logged = everythingLogged();
        assertThat(logged).doesNotContain(SECRET_MARKER).doesNotContain("%PDF").doesNotContain(documentsDir().toString());
    }

    // ----- thực đơn (tính năng 005) -----

    @Test
    void dishFormIsARecordThatCarriesTheImage() throws Exception {
        assertThat(recordsCarryingFiles()).extracting(Class::getSimpleName).contains("DishForm");
    }

    /**
     * T041: {@code DishForm} mang ảnh món và mô tả; {@code toString()} không được ghi byte, nội dung, tên tệp gốc của ảnh
     * hay nội dung mô tả (che như {@code SubmitRestaurantForm}); vẫn ghi tên, giá, danh mục và dung lượng ảnh để log còn
     * hữu ích.
     */
    @Test
    void toStringOfDishFormNeverHoldsTheImageBytesTheOriginalNameOrTheDescription() {
        byte[] image = secretBytes(4321);
        vn.giaodoan.restaurant.menu.DishForm form = new vn.giaodoan.restaurant.menu.DishForm("Bun bo Hien Thi",
                "MO-TA-BI-MAT-ZZQ nuoc dung dam", "55000", "7",
                new MockMultipartFile("image", "anh-mon-bi-mat-ZZQ.png", "image/png", image));

        String text = form.toString();

        assertThat(form.description()).as("đối tượng thật có mang mô tả").contains("MO-TA-BI-MAT-ZZQ");
        assertThat(text).doesNotContain("MO-TA-BI-MAT-ZZQ").doesNotContain("nuoc dung dam")
                .doesNotContain("anh-mon-bi-mat-ZZQ").doesNotContain(SECRET_MARKER).doesNotContain("%PDF")
                .doesNotContain("[B@").doesNotContain("MockMultipartFile").doesNotContain("org.springframework");
        assertThat(text).contains("DishForm").contains("Bun bo Hien Thi").contains("55000").contains("7")
                .contains("4321");
    }

    @Test
    void toStringOfDishFormWithoutAnImageOrDescriptionDoesNotFail() {
        String text = new vn.giaodoan.restaurant.menu.DishForm("Bun bo", null, "55000", null, null).toString();

        assertThat(text).contains("DishForm").contains("Bun bo").contains("image=null");
    }

    /** T067: {@code EditDishForm} mang ảnh mới và mô tả; che như {@code DishForm}. */
    @Test
    void toStringOfEditDishFormNeverHoldsTheImageBytesTheOriginalNameOrTheDescription() {
        byte[] image = secretBytes(5432);
        vn.giaodoan.restaurant.menu.EditDishForm form = new vn.giaodoan.restaurant.menu.EditDishForm("3",
                "Bun bo Hien Thi", "MO-TA-BI-MAT-ZZQ nuoc dung dam",
                new MockMultipartFile("image", "anh-sua-bi-mat-ZZQ.png", "image/png", image));

        String text = form.toString();

        assertThat(form.description()).as("đối tượng thật có mang mô tả").contains("MO-TA-BI-MAT-ZZQ");
        assertThat(text).doesNotContain("MO-TA-BI-MAT-ZZQ").doesNotContain("nuoc dung dam")
                .doesNotContain("anh-sua-bi-mat-ZZQ").doesNotContain(SECRET_MARKER).doesNotContain("%PDF")
                .doesNotContain("[B@").doesNotContain("MockMultipartFile").doesNotContain("org.springframework");
        assertThat(text).contains("EditDishForm").contains("version=3").contains("Bun bo Hien Thi").contains("5432");
    }

    @Test
    void editDishFormIsARecordThatCarriesTheImageAndDoesNotFailWithoutOne() throws Exception {
        assertThat(recordsCarryingFiles()).extracting(Class::getSimpleName).contains("EditDishForm");
        assertThat(new vn.giaodoan.restaurant.menu.EditDishForm("0", "Bun bo", null, null).toString())
                .contains("image=null");
    }
}
