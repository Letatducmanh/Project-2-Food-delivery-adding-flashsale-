package vn.giaodoan.flashsale.build;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

/**
 * Cách nối thư viện {@code event-consumer-common} vào flashsale-service (tính năng 015, T032; research.md D232): pom của
 * module phụ thuộc thư viện; Dockerfile chép mã nguồn của nó và build bằng {@code -am}, như order-service.
 */
class EventConsumerBuildTest {

    private static final Path ROOT = Path.of("..").toAbsolutePath().normalize();

    private static String read(String relative) throws IOException {
        return Files.readString(ROOT.resolve(relative), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void modulePomDependsOnTheSharedConsumerLibrary() throws IOException {
        assertThat(read("flashsale-service/pom.xml")).contains("<artifactId>event-consumer-common</artifactId>");
    }

    @Test
    void dockerfileCopiesTheLibrarySourcesAndBuildsThemWithTheModule() throws IOException {
        String dockerfile = read("flashsale-service/Dockerfile");

        assertThat(dockerfile).contains("COPY event-consumer-common/src event-consumer-common/src");
        assertThat(dockerfile).containsPattern("mvn [^\n]*-pl flashsale-service -am package");
    }
}
