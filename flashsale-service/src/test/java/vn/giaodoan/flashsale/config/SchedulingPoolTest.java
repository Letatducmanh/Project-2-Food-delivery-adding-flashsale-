package vn.giaodoan.flashsale.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.annotation.Scheduled;

import vn.giaodoan.flashsale.FlashSaleServiceApplication;

/**
 * Đủ luồng cho mọi tác vụ {@code @Scheduled} (tính năng 015, T046; research.md D240). Đếm bằng cách quét lớp của MÃ CHÍNH:
 * profile test tắt mọi bộ lập lịch nên đếm trong ngữ cảnh sẽ ra 0.
 */
class SchedulingPoolTest {

    private static List<String> scheduledMethods() throws IOException, URISyntaxException, ClassNotFoundException {
        Path classes = Path.of(FlashSaleServiceApplication.class.getProtectionDomain().getCodeSource().getLocation()
                .toURI());
        List<Path> files;
        try (Stream<Path> walk = Files.walk(classes.resolve("vn/giaodoan/flashsale"))) {
            files = walk.filter(path -> path.toString().endsWith(".class")).toList();
        }
        List<String> methods = new ArrayList<>();
        for (Path file : files) {
            String name = classes.relativize(file).toString().replace('\\', '.').replace('/', '.');
            Class<?> type = Class.forName(name.substring(0, name.length() - ".class".length()), false,
                    SchedulingPoolTest.class.getClassLoader());
            for (Method method : type.getDeclaredMethods()) {
                if (method.getAnnotationsByType(Scheduled.class).length > 0) {
                    methods.add(type.getSimpleName() + "#" + method.getName());
                }
            }
        }
        return methods;
    }

    private static int poolSize() throws IOException {
        for (PropertySource<?> source : new YamlPropertySourceLoader().load("application",
                new ClassPathResource("application.yml"))) {
            Object size = source.getProperty("spring.task.scheduling.pool.size");
            if (size != null) {
                return Integer.parseInt(size.toString());
            }
        }
        throw new AssertionError("application.yml không đặt spring.task.scheduling.pool.size");
    }

    @Test
    void thereIsAThreadForEveryScheduledMethod() throws Exception {
        List<String> scheduled = scheduledMethods();

        assertThat(scheduled).as("đủ và đúng các tác vụ tới hết P3").containsExactlyInAnyOrder("LifecycleScheduler#sweep",
                "OutboxPublisher#publish", "OutboxPublisher#reportHeld", "ReservationSweepScheduler#sweep",
                "ReconciliationScheduler#sweep");
        assertThat(poolSize()).isEqualTo(5).isGreaterThanOrEqualTo(scheduled.size());
    }
}
