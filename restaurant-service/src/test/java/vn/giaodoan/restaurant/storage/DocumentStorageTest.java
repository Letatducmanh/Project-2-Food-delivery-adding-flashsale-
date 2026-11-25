package vn.giaodoan.restaurant.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import vn.giaodoan.restaurant.config.DocumentProperties;
import vn.giaodoan.restaurant.support.TestFiles;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/** Kho tệp giấy tờ: tên lưu do hệ thống sinh, ghi qua {@code .part} rồi đổi tên nguyên tử, giới hạn dung lượng. */
class DocumentStorageTest {

    private static final DetectedType PDF = DetectedType.forContentType("application/pdf").orElseThrow();
    private static final DetectedType PNG = DetectedType.forContentType("image/png").orElseThrow();
    private static final DetectedType JPEG = DetectedType.forContentType("image/jpeg").orElseThrow();
    private static final String KEY_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(pdf|jpg|png)";

    @TempDir
    Path root;

    private DocumentStorage storage;
    private ListAppender<ILoggingEvent> logs;
    private Logger storageLogger;

    @BeforeEach
    void setUp() {
        storage = new DocumentStorage(new DocumentProperties(root, 10_485_760L));
        storageLogger = (Logger) LoggerFactory.getLogger(DocumentStorage.class);
        storageLogger.setLevel(Level.ALL);
        logs = new ListAppender<>();
        logs.start();
        storageLogger.addAppender(logs);
    }

    @AfterEach
    void tearDown() {
        storageLogger.detachAppender(logs);
    }

    private List<String> filesIn(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    /** Mọi chuỗi mà log đã ghi (thông điệp đã ghép tham số, chuỗi ngoại lệ, stack trace). */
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

    // ----- ghi tệp -----

    @Test
    void storeWritesUuidNamedFileWithExtensionFromContentType() throws IOException {
        byte[] data = TestFiles.pdf();

        StoredFile stored = storage.store(new ByteArrayInputStream(data), PDF);

        assertThat(stored.key()).matches(KEY_PATTERN).endsWith(".pdf");
        assertThat(stored.contentType()).isEqualTo("application/pdf");
        assertThat(stored.sizeBytes()).isEqualTo(data.length);
        assertThat(Files.readAllBytes(root.resolve(stored.key()))).isEqualTo(data);
    }

    @Test
    void storeLeavesNoPartFileAfterSuccess() throws IOException {
        StoredFile stored = storage.store(new ByteArrayInputStream(TestFiles.png()), PNG);

        assertThat(filesIn(root)).containsExactly(stored.key()).noneMatch(name -> name.endsWith(".part"));
    }

    @Test
    void extensionFollowsTheContentTypeNeverTheOriginalName() throws IOException {
        // tệp tên "anh.exe" có nội dung PNG: tầng gọi nhận diện PNG, kho chỉ nhận loại nên đuôi là png
        StoredFile png = storage.store(new ByteArrayInputStream(TestFiles.png()), PNG);
        StoredFile jpg = storage.store(new ByteArrayInputStream(TestFiles.jpeg()), JPEG);

        assertThat(png.key()).endsWith(".png").doesNotContain("exe").doesNotContain("anh");
        assertThat(jpg.key()).endsWith(".jpg");
    }

    @Test
    void everyStoreGetsADifferentKey() {
        StoredFile first = storage.store(new ByteArrayInputStream(TestFiles.pdf()), PDF);
        StoredFile second = storage.store(new ByteArrayInputStream(TestFiles.pdf()), PDF);

        assertThat(first.key()).isNotEqualTo(second.key());
    }

    @Test
    void failureInTheMiddleLeavesNoFinalFileAndNoPartFile() throws IOException {
        InputStream failing = new InputStream() {
            private int sent;

            @Override
            public int read() throws IOException {
                if (sent++ < 100) {
                    return 'x';
                }
                throw new IOException("đứt giữa chừng");
            }
        };

        assertThatThrownBy(() -> storage.store(failing, PDF)).isInstanceOf(ApiException.class);

        assertThat(filesIn(root)).isEmpty();
    }

    @Test
    void storeCreatesTheRootDirectoryWhenMissing() throws IOException {
        Path missing = root.resolve("kho").resolve("giay-to");
        DocumentStorage fresh = new DocumentStorage(new DocumentProperties(missing, 10_485_760L));

        StoredFile stored = fresh.store(new ByteArrayInputStream(TestFiles.pdf()), PDF);

        assertThat(Files.isDirectory(missing)).isTrue();
        assertThat(Files.exists(missing.resolve(stored.key()))).isTrue();
    }

    // ----- giới hạn dung lượng -----

    @Test
    void exactlyTheLimitIsAccepted() throws IOException {
        DocumentStorage small = new DocumentStorage(new DocumentProperties(root, 16L));

        StoredFile stored = small.store(new ByteArrayInputStream(TestFiles.largePdf(16)), PDF);

        assertThat(stored.sizeBytes()).isEqualTo(16);
        assertThat(filesIn(root)).containsExactly(stored.key());
    }

    @Test
    void oneByteOverTheLimitStopsAndRemovesPartFile() throws IOException {
        DocumentStorage small = new DocumentStorage(new DocumentProperties(root, 16L));

        assertThatThrownBy(() -> small.store(new ByteArrayInputStream(TestFiles.largePdf(17)), PDF))
                .isInstanceOf(DocumentStorage.FileTooLargeException.class);

        assertThat(filesIn(root)).isEmpty();
    }

    @Test
    void tenMiBIsAcceptedAndOneByteMoreIsRejectedWithoutLoadingTheFileInMemory() throws IOException {
        long limit = 10 * TestFiles.MIB;

        StoredFile ok = storage.store(TestFiles.paddedStream(TestFiles.PDF_HEADER, limit), PDF);
        assertThat(ok.sizeBytes()).isEqualTo(10_485_760L);

        assertThatThrownBy(() -> storage.store(TestFiles.paddedStream(TestFiles.PDF_HEADER, limit + 1), PDF))
                .isInstanceOf(DocumentStorage.FileTooLargeException.class);
        assertThat(filesIn(root)).containsExactly(ok.key());
    }

    @Test
    void oversizedStreamIsNotReadToTheEnd() {
        DocumentStorage small = new DocumentStorage(new DocumentProperties(root, 1_000L));
        long[] bytesRead = { 0 };
        InputStream endless = new InputStream() {
            @Override
            public int read() {
                bytesRead[0]++;
                return 0;
            }
        };

        assertThatThrownBy(() -> small.store(endless, PDF)).isInstanceOf(DocumentStorage.FileTooLargeException.class);

        // dừng ngay khi vượt giới hạn (không đọc vô hạn); cho phép đọc dư một bộ đệm
        assertThat(bytesRead[0]).isLessThan(1_000L + 64 * 1024L);
    }

    // ----- làm sạch tên gốc -----

    @Test
    void sanitizeKeepsAPlainName() {
        assertThat(storage.sanitizeFileName("Giay phep kinh doanh.pdf")).isEqualTo("Giay phep kinh doanh.pdf");
        assertThat(storage.sanitizeFileName("Giấy phép số 1.pdf")).isEqualTo("Giấy phép số 1.pdf");
    }

    @Test
    void sanitizeDropsPathPartsAndTraversal() {
        assertThat(storage.sanitizeFileName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(storage.sanitizeFileName("..\\..\\windows\\system32\\x.pdf")).isEqualTo("x.pdf");
        assertThat(storage.sanitizeFileName("C:\\Users\\a\\gpkd.pdf")).isEqualTo("gpkd.pdf");
        assertThat(storage.sanitizeFileName("/var/data/gpkd.pdf")).isEqualTo("gpkd.pdf");
    }

    @Test
    void sanitizeRemovesControlCharacters() {
        assertThat(storage.sanitizeFileName("a\u0000b\u0007c\r\nd.pdf")).isEqualTo("abcd.pdf");
    }

    @Test
    void sanitizeRemovesUnicodeFormatCharactersSuchAsRightToLeftOverride() {
        // U+202E đảo chiều hiển thị: tên "gpkd<U+202E>gnp.exe" hiển thị như "gpkdexe.png"
        assertThat(storage.sanitizeFileName("gpkd\u202Egnp.exe" /* U+202E: đảo chiều chữ (RLO) */)).isEqualTo("gpkdgnp.exe");
        // U+200B rộng bằng không, U+FEFF dấu thứ tự byte, U+200E dấu hướng trái sang phải
        assertThat(storage.sanitizeFileName("gp\u200Bkd\uFEFF.p\u200Edf" /* U+200B rộng bằng không, U+FEFF dấu thứ tự byte, U+200E hướng trái sang phải */)).isEqualTo("gpkd.pdf");
        // chữ có dấu tiếng Việt và ký tự thường không bị mất
        assertThat(storage.sanitizeFileName("Giấy phép \u202E1.pdf" /* U+202E: đảo chiều chữ (RLO) */)).isEqualTo("Giấy phép 1.pdf");
    }

    @Test
    void sanitizeGivesAFallbackWhenOnlyFormatCharactersRemain() {
        assertThat(storage.sanitizeFileName("\u202E\u200B" /* U+202E đảo chiều chữ, U+200B rộng bằng không */)).isEqualTo("tep-giay-to");
    }

    @Test
    void sanitizeCutsToAtMost255Characters() {
        String longName = "a".repeat(300) + ".pdf";

        String clean = storage.sanitizeFileName(longName);

        assertThat(clean).hasSizeLessThanOrEqualTo(255);
        assertThat(clean).startsWith("aaaa");
    }

    @Test
    void sanitizeNeverCutsInTheMiddleOfASurrogatePair() {
        String name = "a".repeat(254) + "\uD83D\uDE00.pdf";

        String clean = storage.sanitizeFileName(name);

        assertThat(clean).hasSizeLessThanOrEqualTo(255);
        assertThat(Character.isHighSurrogate(clean.charAt(clean.length() - 1))).isFalse();
    }

    @Test
    void sanitizeGivesAFallbackWhenNothingIsLeft() {
        assertThat(storage.sanitizeFileName(null)).isNotBlank();
        assertThat(storage.sanitizeFileName("")).isNotBlank();
        assertThat(storage.sanitizeFileName("   ")).isNotBlank();
        assertThat(storage.sanitizeFileName("../")).isNotBlank();
        assertThat(storage.sanitizeFileName("\u0000\u0001")).isNotBlank();
    }

    // ----- xóa -----

    @Test
    void deleteRemovesTheFile() {
        StoredFile stored = storage.store(new ByteArrayInputStream(TestFiles.pdf()), PDF);

        storage.delete(stored.key());

        assertThat(Files.exists(root.resolve(stored.key()))).isFalse();
    }

    @Test
    void deleteIsQuietWhenTheFileIsAlreadyGone() {
        assertThatCode(() -> storage.delete("00000000-0000-0000-0000-000000000000.pdf")).doesNotThrowAnyException();
    }

    @Test
    void deleteRejectsAKeyThatEscapesTheRoot() {
        assertThatThrownBy(() -> storage.delete("../x.pdf")).isInstanceOf(IllegalArgumentException.class);
    }

    // ----- mở -----

    @Test
    void openReturnsTheStoredContent() throws IOException {
        byte[] data = TestFiles.png();
        StoredFile stored = storage.store(new ByteArrayInputStream(data), PNG);

        try (InputStream in = storage.open(stored.key())) {
            assertThat(in.readAllBytes()).isEqualTo(data);
        }
    }

    @Test
    void openRejectsKeysThatEscapeTheRoot() throws IOException {
        Path outside = Files.createTempFile("ngoai-kho", ".pdf");
        try {
            assertThatThrownBy(() -> storage.open("../x")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.open("../" + outside.getFileName())).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.open("sub/../../x.pdf")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.open(outside.toAbsolutePath().toString()))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.open("/etc/passwd")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.open("C:\\Windows\\win.ini")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.open("")).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> storage.open(null)).isInstanceOf(IllegalArgumentException.class);
        } finally {
            Files.deleteIfExists(outside);
        }
    }

    @Test
    void rejectedKeyMessageDoesNotRevealTheRootPath() {
        assertThatThrownBy(() -> storage.open("../x")).hasMessageNotContaining(root.toString());
    }

    @Test
    void openOfAMissingFileThrowsItsOwnException() {
        assertThatThrownBy(() -> storage.open("00000000-0000-0000-0000-000000000000.pdf"))
                .isInstanceOf(DocumentStorage.FileMissingException.class)
                .hasMessageNotContaining(root.toString())
                .hasNoCause();
    }

    // ----- lỗi hệ thống tệp: không lộ đường dẫn (bổ sung đã duyệt) -----

    @Test
    void noSuchFileFromTheStreamBecomesAGenericInternalError() throws IOException {
        String secret = root.resolve("bi-mat").resolve("x.part").toString();
        InputStream failing = failingWith(new NoSuchFileException(secret));

        assertThatThrownBy(() -> storage.store(failing, PDF))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertGenericInternalError(ex, secret));
        assertThat(filesIn(root)).isEmpty();
    }

    @Test
    void accessDeniedFromTheStreamBecomesAGenericInternalError() throws IOException {
        String secret = root.resolve("khong-duoc-vao").toString();
        InputStream failing = failingWith(new AccessDeniedException(secret));

        assertThatThrownBy(() -> storage.store(failing, PDF))
                .isInstanceOfSatisfying(ApiException.class, ex -> assertGenericInternalError(ex, secret));
        assertThat(filesIn(root)).isEmpty();
    }

    @Test
    void anUnwritableRootBecomesAGenericInternalError() throws IOException {
        // thư mục gốc nằm dưới một tệp thường: không tạo được thư mục
        Path blocker = Files.write(root.resolve("la-mot-tep"), new byte[] { 1 });
        DocumentStorage broken = new DocumentStorage(new DocumentProperties(blocker.resolve("kho"), 1024L));

        assertThatThrownBy(() -> broken.store(new ByteArrayInputStream(TestFiles.pdf()), PDF))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertGenericInternalError(ex, blocker.toString()));
    }

    @Test
    void openingADirectoryBecomesAGenericInternalError() throws IOException {
        Files.createDirectory(root.resolve("thu-muc"));

        assertThatThrownBy(() -> storage.open("thu-muc"))
                .isInstanceOfSatisfying(ApiException.class,
                        ex -> assertGenericInternalError(ex, root.toString()));
    }

    @Test
    void logsNeverContainTheRootPathOrTheFileContent() throws IOException {
        String secret = root.resolve("bi-mat").toString();
        assertThatThrownBy(() -> storage.store(failingWith(new NoSuchFileException(secret)), PDF))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> storage.store(failingWith(new AccessDeniedException(secret)), PDF))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> storage.open("00000000-0000-0000-0000-000000000000.pdf"))
                .isInstanceOf(DocumentStorage.FileMissingException.class);
        Files.createDirectory(root.resolve("thu-muc"));
        assertThatThrownBy(() -> storage.open("thu-muc")).isInstanceOf(ApiException.class);
        storage.store(new ByteArrayInputStream(TestFiles.pdf()), PDF);

        assertThat(everythingLogged()).doesNotContain(root.toString(), "bi-mat", "%PDF-");
    }

    private static InputStream failingWith(IOException error) {
        return new InputStream() {
            private int sent;

            @Override
            public int read() throws IOException {
                if (sent++ < 10) {
                    return 'x';
                }
                throw error;
            }
        };
    }

    private void assertGenericInternalError(ApiException ex, String secret) {
        assertThat(ex.status()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(ex.code()).isEqualTo(ErrorCode.INTERNAL_ERROR);
        assertThat(ex.getMessage()).doesNotContain(secret).doesNotContain(root.toString());
        assertThat(ex.getCause()).isNull();
        assertThat(ex.getSuppressed()).isEmpty();
    }
}
