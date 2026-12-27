package vn.giaodoan.flashsale;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import vn.giaodoan.flashsale.support.FlashSaleIntegrationTest;

/**
 * Cấu trúc bảng và sức khỏe của service (tasks.md T012; research.md D203, D204, D238; FR-001, FR-401): Flyway áp ĐÚNG
 * {@code V1} và {@code V2} (tính năng 015), Hibernate {@code ddl-auto=validate} khởi động được (ngữ cảnh Spring lên được là bằng chứng),
 * cổng quản trị trả {@code UP} kể cả khi Redis bị tạm dừng.
 */
class SchemaMigrationTest extends FlashSaleIntegrationTest {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Test
    void flywayAppliedV1AndV2Successfully() {
        List<Map<String, Object>> history = jdbc.queryForList(
                "SELECT version, success FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank");

        assertThat(history).hasSize(2);
        assertThat(history.get(0).get("version")).isEqualTo("1");
        assertThat(history.get(0).get("success")).isEqualTo(true);
        assertThat(history.get(1).get("version")).isEqualTo("2");
        assertThat(history.get(1).get("success")).isEqualTo(true);
    }

    @Test
    void theMigrationDirectoryHasV1AndV2() throws IOException {
        Path directory = Path.of("..", "database", "flashsale-service").toAbsolutePath().normalize();
        try (Stream<Path> files = Files.list(directory)) {
            List<String> names = files.map(path -> path.getFileName().toString()).sorted().toList();
            assertThat(names).containsExactly("V1__init_schema.sql", "V2__session_reconciled_at.sql");
        }
    }

    @Test
    void allExpectedTablesExist() {
        List<String> tables = jdbc.queryForList("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = 'public' AND table_name <> 'flyway_schema_history' ORDER BY table_name""",
                String.class);

        assertThat(tables).containsExactly("flash_sale_items", "flash_sale_reconciliations", "flash_sale_reservations",
                "flash_sale_sessions", "outbox_events", "processed_events");
    }

    private HttpResponse<String> health() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + managementPort + "/actuator/health"))
                .timeout(Duration.ofSeconds(10)).GET().build();
        return CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void healthIsUpOnTheManagementPort() throws Exception {
        HttpResponse<String> response = health();

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void healthStaysUpWhileRedisIsPaused() throws Exception {
        pauseRedis();

        HttpResponse<String> response = health();

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
    }
}
