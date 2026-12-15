package vn.giaodoan.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Chốt chặn hồi quy cho điểm nối (a) (FR-113): 011 KHÔNG có job hay đường HTTP nào gọi
 * {@code PaymentGateway.queryTransaction}. Đọc mã nguồn, không cần Spring. Xanh ngay khi chưa có bên gọi và phải xanh sau khi
 * cài {@link VnpayPaymentGateway}. Thêm bên gọi thì sửa test này có chủ ý: từ phần củng cố sau 011 (việc 2) bên gọi duy nhất
 * là {@code reconcile/PaymentReconcileService} (không có {@code @Scheduled}; bộ lập lịch là lớp riêng).
 */
class QueryTransactionHasNoCallerTest {

    private static final Path MAIN = Paths.get("src", "main", "java", "vn", "giaodoan", "payment");
    private static final Set<String> ALLOWED = Set.of("gateway/PaymentGateway.java", "gateway/MockPaymentGateway.java", "reconcile/PaymentReconcileService.java",
            "gateway/VnpayPaymentGateway.java");
    private static final List<String> ENTRY_POINTS = List.of("@Scheduled", "@KafkaListener", "@RequestMapping",
            "@GetMapping", "@PostMapping", "@PutMapping", "@DeleteMapping", "@PatchMapping");

    @Test
    void theMethodIsOnlyMentionedInsideTheGatewayPackage() throws IOException {
        List<String> callers;
        try (Stream<Path> files = Files.walk(MAIN)) {
            callers = files.filter(file -> file.toString().endsWith(".java")).filter(file -> read(file).contains("queryTransaction("))
                    .map(file -> MAIN.relativize(file).toString().replace('\\', '/')).sorted().toList();
        }

        assertThat(callers).isNotEmpty().allMatch(ALLOWED::contains);
    }

    @Test
    void noFileThatMentionsTheMethodIsAScheduledJobAListenerOrAnHttpEndpoint() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            files.filter(file -> file.toString().endsWith(".java")).filter(file -> read(file).contains("queryTransaction("))
                    .forEach(file -> {
                        String source = read(file);
                        for (String entryPoint : ENTRY_POINTS) {
                            assertThat(source).as("%s không được có %s", file.getFileName(), entryPoint)
                                    .doesNotContain(entryPoint);
                        }
                    });
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
