package vn.giaodoan.flashsale.build;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Kiểm cách nối module flashsale-service vào Docker, Compose và hợp đồng (tính năng 013, tasks.md T004; research.md D188;
 * phần Kafka đổi ở tính năng 014, T068).
 * Đọc tệp từ GỐC kho mã: thư mục làm việc của surefire là thư mục module nên gốc là {@code ..}.
 * <ul>
 *   <li>(a) mọi module của pom gốc có dòng {@code COPY <module>/pom.xml <module>/} trong cả bảy Dockerfile;</li>
 *   <li>(b) dịch vụ {@code flashsale-service} trong docker-compose.yml đúng D188 (không publish cổng) và phụ thuộc Kafka;</li>
 *   <li>(c) pom của module có starter Kafka, không ghim {@code kafka-clients}; (d) lớp Kafka có trên classpath (014 phát
 *       outbox).</li>
 * </ul>
 */
class BuildWiringTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();

    private static final List<String> DOCKERFILE_MODULES = List.of("api-gateway", "discovery-server",
            "identity-service", "restaurant-service", "order-service", "payment-service", "flashsale-service");

    private static String read(String relative) throws IOException {
        return Files.readString(ROOT.resolve(relative), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void everyRootModuleIsCopiedInAllSevenDockerfiles() throws IOException {
        List<String> modules = new ArrayList<>();
        Matcher matcher = Pattern.compile("<module>([^<]+)</module>").matcher(read("pom.xml"));
        while (matcher.find()) {
            modules.add(matcher.group(1).trim());
        }
        assertThat(modules).contains("flashsale-service");
        for (String dockerfileOwner : DOCKERFILE_MODULES) {
            String dockerfile = read(dockerfileOwner + "/Dockerfile");
            for (String module : modules) {
                assertThat(dockerfile)
                        .as("Dockerfile của %s phải có COPY pom của %s", dockerfileOwner, module)
                        .contains("COPY " + module + "/pom.xml " + module + "/");
            }
        }
    }

    private static String flashsaleComposeBlock() throws IOException {
        String compose = read("docker-compose.yml");
        Matcher start = Pattern.compile("(?m)^  flashsale-service:\\s*$").matcher(compose);
        assertThat(start.find()).as("docker-compose.yml phải có dịch vụ flashsale-service").isTrue();
        String rest = compose.substring(start.end());
        Matcher next = Pattern.compile("(?m)^  [A-Za-z0-9_-]+:\\s*$|^[A-Za-z0-9_-]+:\\s*$").matcher(rest);
        return next.find() ? rest.substring(0, next.start()) : rest;
    }

    private static String withoutComments(String block) {
        StringBuilder sb = new StringBuilder();
        for (String line : block.split("\n")) {
            if (!line.strip().startsWith("#")) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString();
    }

    @Test
    void composeServiceFollowsD188() throws IOException {
        String block = withoutComments(flashsaleComposeBlock());
        assertThat(block).contains("profiles: [\"gateway\"]");
        assertThat(block).as("không publish cổng nào ra máy host").doesNotContain("ports:");
        assertThat(block).contains("dockerfile: flashsale-service/Dockerfile");
        assertThat(block).contains("postgres:").contains("redis:").contains("discovery-server:");
        assertThat(block).as("014 phụ thuộc Kafka").contains("kafka:")
                .contains("KAFKA_BOOTSTRAP_SERVERS: kafka:19092");
        assertThat(block).contains("http://localhost:8093/actuator/health");
        for (String variable : List.of("FLASHSALE_DB_URL", "FLASHSALE_DB_PASSWORD", "REDIS_HOST", "REDIS_PORT",
                "EUREKA_URL")) {
            assertThat(block).contains(variable + ":");
        }
    }

    @Test
    void modulePomDeclaresKafkaStarterAndTestcontainers() throws IOException {
        String pom = read("flashsale-service/pom.xml");
        assertThat(pom).contains("spring-boot-starter-kafka").contains("testcontainers-kafka");
        assertThat(pom).as("phiên bản theo BOM").doesNotContain("<artifactId>kafka-clients</artifactId>");
    }

    @Test
    void kafkaTemplateIsOnTheClasspath() {
        assertThatCode(() -> Class.forName("org.springframework.kafka.core.KafkaTemplate")).doesNotThrowAnyException();
    }
}
