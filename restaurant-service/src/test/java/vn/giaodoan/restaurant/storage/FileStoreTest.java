package vn.giaodoan.restaurant.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Lớp cơ sở {@link FileStore} (research.md D25), kiểm qua một lớp con thử nghiệm không phụ thuộc cấu hình: ghi
 * {@code .part} rồi đổi tên nguyên tử, vượt giới hạn dừng ngay và dọn, xóa, mở, khóa thoát khỏi thư mục gốc bị từ chối.
 */
class FileStoreTest {

    private static final DetectedType PNG = DetectedType.PNG;

    static final class TestStore extends FileStore {

        TestStore(Path root, long maxFileBytes) {
            super(root, maxFileBytes, "thử nghiệm");
        }
    }

    @TempDir
    Path root;

    private TestStore store;

    @BeforeEach
    void setUp() {
        store = new TestStore(root, 1_000L);
    }

    private List<String> filesIn(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void storeWritesTheFileThroughAPartFileAndLeavesOnlyTheFinalKey() throws IOException {
        StoredFile stored = store.store(new ByteArrayInputStream(TestFiles.png()), PNG);

        assertThat(stored.key()).matches("[0-9a-f-]{36}\\.png");
        assertThat(filesIn(root)).containsExactly(stored.key());
        assertThat(Files.readAllBytes(root.resolve(stored.key()))).isEqualTo(TestFiles.png());
    }

    @Test
    void anOversizedStreamStopsAndCleansThePartFile() throws IOException {
        byte[] tooBig = TestFiles.padded(TestFiles.PNG_HEADER, 1_001);

        assertThatThrownBy(() -> store.store(new ByteArrayInputStream(tooBig), PNG))
                .isInstanceOf(FileStore.FileTooLargeException.class);
        assertThat(filesIn(root)).isEmpty();
    }

    @Test
    void exactlyTheLimitIsAccepted() {
        byte[] exact = TestFiles.padded(TestFiles.PNG_HEADER, 1_000);

        assertThat(store.store(new ByteArrayInputStream(exact), PNG).sizeBytes()).isEqualTo(1_000L);
    }

    @Test
    void deleteRemovesTheFileAndIgnoresAMissingOne() throws IOException {
        StoredFile stored = store.store(new ByteArrayInputStream(TestFiles.png()), PNG);

        store.delete(stored.key());
        assertThat(filesIn(root)).isEmpty();
        assertThatCode(() -> store.delete(stored.key())).doesNotThrowAnyException();
    }

    @Test
    void openReturnsTheContentAndAMissingKeyIsFileMissing() throws IOException {
        StoredFile stored = store.store(new ByteArrayInputStream(TestFiles.png()), PNG);
        try (var in = store.open(stored.key())) {
            assertThat(in.readAllBytes()).isEqualTo(TestFiles.png());
        }
        assertThatThrownBy(() -> store.open("00000000-0000-0000-0000-000000000000.png"))
                .isInstanceOf(FileStore.FileMissingException.class);
    }

    @Test
    void aKeyThatEscapesTheRootIsRejected() {
        for (String key : new String[] { "../x.png", "..\\x.png", "a/b.png", "/etc/passwd", "C:\\x.png", "x\0.png",
                "", " ", "..", "." }) {
            assertThatThrownBy(() -> store.open(key)).as(key).isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> store.delete(key)).as(key).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> store.open(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void sanitizeFileNameKeepsTheBehaviourOfFeature004() {
        assertThat(store.sanitizeFileName("..\\..\\gpkd.pdf")).isEqualTo("gpkd.pdf");
        assertThat(store.sanitizeFileName("a\u202Eb\u0000c.pdf")).isEqualTo("abc.pdf");
        assertThat(store.sanitizeFileName("...")).isEqualTo("tep-giay-to");
        assertThat(store.sanitizeFileName(null)).isEqualTo("tep-giay-to");
        assertThat(store.sanitizeFileName("x".repeat(300))).hasSize(FileStore.MAX_NAME_LENGTH);
    }
}
