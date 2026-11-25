package vn.giaodoan.restaurant.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import vn.giaodoan.restaurant.config.DishImageProperties;
import vn.giaodoan.restaurant.support.TestFiles;

/** Kho ảnh món (research.md D25): 5 MiB mỗi ảnh, tên {@code <UUID>.<jpg|png>}, thư mục riêng của {@code app.dish-images}. */
class DishImageStorageTest {

    private static final long FIVE_MIB = 5L * 1024 * 1024;
    private static final String KEY_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)";

    @TempDir
    Path root;

    private DishImageStorage storage() {
        return new DishImageStorage(new DishImageProperties(root, FIVE_MIB));
    }

    private List<String> filesIn(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void theLimitIsFiveMebibytesExactly() {
        assertThat(FIVE_MIB).isEqualTo(5_242_880L);
    }

    @Test
    void exactlyFiveMebibytesAreStored() throws IOException {
        byte[] data = TestFiles.padded(TestFiles.PNG_HEADER, FIVE_MIB);

        StoredFile stored = storage().store(new ByteArrayInputStream(data), DetectedType.PNG);

        assertThat(stored.sizeBytes()).isEqualTo(FIVE_MIB);
        assertThat(filesIn(root)).containsExactly(stored.key());
    }

    @Test
    void oneByteOverFiveMebibytesIsRejectedAndLeavesNoPartFile() throws IOException {
        byte[] data = TestFiles.padded(TestFiles.PNG_HEADER, FIVE_MIB + 1);

        assertThatThrownBy(() -> storage().store(new ByteArrayInputStream(data), DetectedType.PNG))
                .isInstanceOf(FileStore.FileTooLargeException.class);
        assertThat(filesIn(root)).isEmpty();
    }

    @Test
    void theKeyIsAUuidWithTheExtensionOfTheDetectedTypeOnly() {
        StoredFile png = storage().store(new ByteArrayInputStream(TestFiles.png()), DetectedType.PNG);
        StoredFile jpg = storage().store(new ByteArrayInputStream(TestFiles.jpeg()), DetectedType.JPEG);

        assertThat(png.key()).matches(KEY_PATTERN).endsWith(".png");
        assertThat(jpg.key()).matches(KEY_PATTERN).endsWith(".jpg");
        assertThat(png.contentType()).isEqualTo("image/png");
        assertThat(jpg.contentType()).isEqualTo("image/jpeg");
        assertThat(png.key()).isNotEqualTo(jpg.key());
    }

    @Test
    void theStoreUsesItsOwnDirectoryFromTheDishImageProperties(@TempDir Path other) throws IOException {
        DishImageStorage images = new DishImageStorage(new DishImageProperties(other, FIVE_MIB));

        StoredFile stored = images.store(new ByteArrayInputStream(TestFiles.png()), DetectedType.PNG);

        assertThat(filesIn(other)).containsExactly(stored.key());
        assertThat(filesIn(root)).isEmpty();
    }
}
