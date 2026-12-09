package vn.giaodoan.payment.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * KHUNG kiểm không lộ bí mật (research.md D146; bản đầy đủ ở tasks.md T109): khóa HMAC và mã đại lý của VNPay không có
 * trong {@code toString()} của cấu hình, không có giá trị trong {@code application.yml} (chỉ tham chiếu biến môi trường
 * rỗng mặc định) và không có giá trị trong {@code .env.example}. Khóa dùng trong test là chuỗi ngẫu nhiên, không phải
 * khóa thật.
 */
class NoSecretLeakTest {

    private static final Path APPLICATION_YML = Path.of("src", "main", "resources", "application.yml");
    /** Thư mục làm việc của surefire là thư mục module; {@code .env.example} nằm ở gốc kho mã. */
    private static final Path ENV_EXAMPLE = Path.of("..", ".env.example");

    private static String read(Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    @Test
    void propertiesToStringContainsNeitherTheRandomHashSecretNorTheRandomTmnCode() {
        String secret = UUID.randomUUID().toString().replace("-", "").toUpperCase();
        String tmn = "T" + UUID.randomUUID().toString().substring(0, 7).toUpperCase();
        PaymentProperties properties = new PaymentProperties(PaymentProperties.Provider.VNPAY,
                new PaymentProperties.Vnpay(tmn, secret, "https://pay.example.invalid/vpcpay.html",
                        "https://api.example.invalid/transaction", "http://localhost:5173/thanh-toan/ket-qua",
                        "127.0.0.1", "other"),
                new PaymentProperties.Mock("https://mock.vnpay.invalid/paymentv2/vpcpay.html", "accept"),
                new PaymentProperties.Link(Duration.ofSeconds(2)));

        assertThat(properties.toString()).doesNotContain(secret).doesNotContain(tmn);
        assertThat(properties.vnpay().toString()).doesNotContain(secret).doesNotContain(tmn);
    }

    @Test
    void applicationYmlHasOnlyEmptyDefaultsForTheTwoVnpaySecrets() throws IOException {
        String yml = read(APPLICATION_YML);

        assertThat(yml).contains("${VNPAY_TMN_CODE:}").contains("${VNPAY_HASH_SECRET:}");
        // Mọi chỗ nhắc tới hai biến phải có đúng dạng ${BIEN:} (mặc định rỗng), không có giá trị đặt sẵn
        for (String name : List.of("VNPAY_TMN_CODE", "VNPAY_HASH_SECRET")) {
            Matcher references = Pattern.compile("\\$\\{" + name + ":([^}]*)}").matcher(yml);
            int count = 0;
            while (references.find()) {
                count++;
                assertThat(references.group(1)).as("giá trị mặc định của %s", name).isEmpty();
            }
            assertThat(count).as("số lần nhắc tới %s", name).isPositive();
        }
    }

    @Test
    void envExampleDeclaresBothVnpaySecretsWithoutAnyValue() throws IOException {
        List<String> lines = read(ENV_EXAMPLE).lines().toList();

        for (String name : List.of("VNPAY_HASH_SECRET", "VNPAY_TMN_CODE")) {
            List<String> declarations = lines.stream().filter(line -> line.startsWith(name + "=")).toList();
            assertThat(declarations).as("dòng khai báo %s", name).hasSize(1);
            assertThat(declarations.get(0).substring(name.length() + 1).strip()).as("giá trị của %s", name).isEmpty();
        }
    }
}
