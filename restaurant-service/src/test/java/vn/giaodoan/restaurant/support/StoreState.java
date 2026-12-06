package vn.giaodoan.restaurant.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Ảnh chụp trạng thái đã ghi bền của service: số dòng của bốn bảng ({@code restaurants}, {@code restaurant_cuisines},
 * {@code restaurant_documents}, {@code outbox_events}) và tên mọi tệp trong thư mục lưu (kể cả {@code .part}). Dùng để
 * khẳng định "không ghi gì" (so với rỗng) hoặc "không đổi gì" (so hai ảnh chụp) ngoài mã HTTP.
 */
public record StoreState(Map<String, Long> rowCounts, List<String> files) {

    private static final List<String> TABLES = List.of("restaurants", "restaurant_cuisines", "restaurant_documents",
            "outbox_events");

    public static StoreState take(JdbcTemplate jdbc, Path documentsDir) {
        Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (String table : TABLES) {
            counts.put(table, jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class));
        }
        return new StoreState(counts, filesIn(documentsDir));
    }

    /** Không có dòng nào ở bốn bảng và không có tệp nào (kể cả {@code .part}) trong thư mục lưu. */
    public static void assertNothingPersisted(JdbcTemplate jdbc, Path documentsDir) {
        StoreState state = take(jdbc, documentsDir);
        assertThat(state.rowCounts()).as("số dòng mỗi bảng").containsEntry("restaurants", 0L)
                .containsEntry("restaurant_cuisines", 0L).containsEntry("restaurant_documents", 0L)
                .containsEntry("outbox_events", 0L);
        assertThat(state.files()).as("tệp trong thư mục lưu").isEmpty();
    }

    /** Sáu bảng của hai tính năng (004 và 005) cho {@link #takeAll}. */
    private static final List<String> ALL_TABLES = List.of("restaurants", "restaurant_cuisines", "restaurant_documents",
            "outbox_events", "menu_categories", "dishes");

    /**
     * Như {@link #take} nhưng đếm thêm {@code menu_categories}, {@code dishes} và gộp tên tệp của cả kho ảnh món (có
     * tiền tố {@code images/}) với kho giấy tờ (tiền tố {@code documents/}). Dùng cho test thực đơn (tính năng 005).
     */
    public static StoreState takeAll(JdbcTemplate jdbc, Path documentsDir, Path imagesDir) {
        Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (String table : ALL_TABLES) {
            counts.put(table, jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class));
        }
        List<String> files = new java.util.ArrayList<>();
        filesIn(documentsDir).forEach(name -> files.add("documents/" + name));
        filesIn(imagesDir).forEach(name -> files.add("images/" + name));
        return new StoreState(counts, files);
    }

    /** Không có dòng nào ở sáu bảng và không có tệp nào (kể cả {@code .part}) trong cả hai kho. */
    public static void assertNothingPersisted(JdbcTemplate jdbc, Path documentsDir, Path imagesDir) {
        StoreState state = takeAll(jdbc, documentsDir, imagesDir);
        assertThat(state.rowCounts()).as("số dòng mỗi bảng").allSatisfy((table, count) -> assertThat(count)
                .as(table).isZero());
        assertThat(state.files()).as("tệp trong hai kho").isEmpty();
    }

    /**
     * Tên các tệp thường (đệ quy, đường dẫn tương đối, không có {@code .part}) trong kho con {@code restaurants/} của
     * kho ảnh món (tính năng 007); thư mục chưa có thì rỗng. Kết quả không có tiền tố {@code restaurants/}.
     */
    public static List<String> restaurantImageFiles(Path imagesDir) {
        return filesIn(imagesDir.resolve("restaurants")).stream().filter(name -> !name.endsWith(".part")).toList();
    }

    /** Tên mọi tệp (đệ quy) trong thư mục, sắp theo tên; thư mục chưa có thì rỗng. */
    public static List<String> filesIn(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(Files::isRegularFile).map(path -> dir.relativize(path).toString()).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
