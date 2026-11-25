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
