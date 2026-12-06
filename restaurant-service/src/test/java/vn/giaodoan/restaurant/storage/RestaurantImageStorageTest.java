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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.giaodoan.restaurant.config.DishImageProperties;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * Kho ảnh quán (tính năng 007, research.md D67): kho con {@code restaurants/} trong thư mục của kho ảnh món, cùng giới
 * hạn 5 MiB, tên {@code <UUID>.<jpg|png>} theo nội dung thật, ghi {@code .part} rồi đổi tên nguyên tử.
 */
class RestaurantImageStorageTest {

    private static final long FIVE_MIB = 5L * 1024 * 1024;
    private static final String KEY_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(jpg|png)";

    @TempDir
    Path root;

    private DishImageProperties properties() {
        return new DishImageProperties(root, FIVE_MIB);
    }

    private RestaurantImageStorage storage() {
        return new RestaurantImageStorage(properties());
    }

    private static List<String> filesIn(Path dir) throws IOException {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void theRootIsTheRestaurantsSubdirectoryOfTheDishImageDirectoryAndIsCreatedOnFirstStore() throws IOException {
        assertThat(root.resolve("restaurants")).doesNotExist();

        StoredFile stored = storage().store(new ByteArrayInputStream(TestFiles.jpeg()), DetectedType.JPEG);

        assertThat(root.resolve("restaurants")).isDirectory();
        assertThat(filesIn(root.resolve("restaurants"))).containsExactly(stored.key());
        assertThat(filesIn(root)).containsExactly("restaurants");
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
    void theWriteLeavesNoPartFileAndTheBytesAreIntact() throws IOException {
        byte[] data = TestFiles.jpeg();

        StoredFile stored = storage().store(new ByteArrayInputStream(data), DetectedType.JPEG);

        assertThat(filesIn(root.resolve("restaurants"))).containsExactly(stored.key()).noneMatch(name -> name.endsWith(".part"));
        assertThat(Files.readAllBytes(root.resolve("restaurants").resolve(stored.key()))).isEqualTo(data);
        assertThat(stored.sizeBytes()).isEqualTo(data.length);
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
        assertThat(filesIn(root.resolve("restaurants"))).containsExactly(stored.key());
    }

    @Test
    void oneByteOverFiveMebibytesIsRejectedAndLeavesNoFileAtAll() throws IOException {
        byte[] data = TestFiles.padded(TestFiles.PNG_HEADER, FIVE_MIB + 1);

        assertThatThrownBy(() -> storage().store(new ByteArrayInputStream(data), DetectedType.PNG))
                .isInstanceOf(FileStore.FileTooLargeException.class);
        assertThat(filesIn(root.resolve("restaurants"))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "../x.jpg", "a/b.jpg", "a\\b.jpg", "..", "restaurants/x.jpg", "C:x.jpg", "", " " })
    void resolveAndDeleteAcceptOnlyADirectChildKey(String key) {
        RestaurantImageStorage storage = storage();

        assertThatThrownBy(() -> storage.resolve(key)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.delete(key)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deleteRemovesTheFileAndIgnoresAMissingOne() throws IOException {
        RestaurantImageStorage storage = storage();
        StoredFile stored = storage.store(new ByteArrayInputStream(TestFiles.png()), DetectedType.PNG);

        storage.delete(stored.key());
        storage.delete(stored.key());

        assertThat(filesIn(root.resolve("restaurants"))).isEmpty();
    }

    @Test
    void theRestaurantStoreCannotDeleteADishImageInTheParentDirectory() throws IOException {
        DishImageStorage dishes = new DishImageStorage(properties());
        StoredFile dish = dishes.store(new ByteArrayInputStream(TestFiles.png()), DetectedType.PNG);

        storage().delete(dish.key());

        assertThat(filesIn(root)).contains(dish.key());
    }

    @Test
    void theDishStoreCannotDeleteARestaurantImageInTheSubdirectory() throws IOException {
        StoredFile restaurant = storage().store(new ByteArrayInputStream(TestFiles.jpeg()), DetectedType.JPEG);
        DishImageStorage dishes = new DishImageStorage(properties());

        dishes.delete(restaurant.key());

        assertThat(filesIn(root.resolve("restaurants"))).containsExactly(restaurant.key());
    }

    @Test
    void aDishImageKeyIsNotReadableThroughTheRestaurantStoreAndViceVersa() throws IOException {
        DishImageStorage dishes = new DishImageStorage(properties());
        RestaurantImageStorage restaurants = storage();
        StoredFile dish = dishes.store(new ByteArrayInputStream(TestFiles.png()), DetectedType.PNG);
        StoredFile restaurant = restaurants.store(new ByteArrayInputStream(TestFiles.jpeg()), DetectedType.JPEG);

        assertThatThrownBy(() -> restaurants.open(dish.key())).isInstanceOf(FileStore.FileMissingException.class);
        assertThatThrownBy(() -> dishes.open(restaurant.key())).isInstanceOf(FileStore.FileMissingException.class);
        try (var in = restaurants.open(restaurant.key())) {
            assertThat(in.readAllBytes()).isEqualTo(TestFiles.jpeg());
        }
    }

    @Test
    void theStoredNameNeverCarriesAnythingFromTheCaller() throws IOException {
        // store() chỉ nhận luồng và loại đã xác định: không có tham số tên tệp nào để rò vào kho
        StoredFile stored = storage().store(new ByteArrayInputStream(TestFiles.png()), DetectedType.PNG);

        assertThat(stored.key()).matches(KEY_PATTERN);
        assertThat(filesIn(root.resolve("restaurants"))).hasSize(1).allMatch(name -> name.matches(KEY_PATTERN));
    }
}
