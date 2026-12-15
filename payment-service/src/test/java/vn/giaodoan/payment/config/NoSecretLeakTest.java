package vn.giaodoan.payment.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import vn.giaodoan.payment.refund.RefundService;
import vn.giaodoan.payment.support.FakeVnpayApiServer;
import vn.giaodoan.payment.support.OrderEvents;
import vn.giaodoan.payment.support.VnpayFixtures;
import vn.giaodoan.payment.support.VnpayIntegrationTest;

/**
 * SC-010, research.md D146: khóa HMAC và mã đối tác của VNPay không lộ ra cấu hình, {@code toString()}, log, database hay
 * tệp của kho mã.
 *
 * <p>Vòng chạy thật dùng {@code provider=vnpay} trỏ tới {@link FakeVnpayApiServer} để lời gọi hoàn tiền đi qua Feign, log
 * {@code DEBUG} bật cho gói ứng dụng và Feign. Khóa và mã đối tác là giá trị ngẫu nhiên của {@link VnpayIntegrationTest}.
 * Phần quét tệp dò theo MẪU (không theo khóa của test) trên tệp Git theo dõi và tệp mới chưa {@code git add}.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "app.payment.provider=vnpay",
        "logging.level.vn.giaodoan=DEBUG",
        "logging.level.feign=DEBUG",
        "logging.level.org.springframework.cloud.openfeign=DEBUG"
})
class NoSecretLeakTest extends VnpayIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(NoSecretLeakTest.class);

    private static final FakeVnpayApiServer FAKE = new FakeVnpayApiServer(HASH_SECRET);

    private static final Path APPLICATION_YML = Path.of("src", "main", "resources", "application.yml");
    /** Thư mục làm việc của surefire là thư mục module; {@code .env.example} nằm ở gốc kho mã. */
    private static final Path REPOSITORY_ROOT = Path.of("..");
    private static final Path ENV_EXAMPLE = REPOSITORY_ROOT.resolve(".env.example");
    private static final Path QUICKSTART = REPOSITORY_ROOT
            .resolve(Path.of("specs", "011-vnpay-hoan-tien-qua-han", "quickstart.md"));

    /**
     * Chỗ giữ chỗ được phép đứng sau phép gán trong tài liệu: khóa giả của Mock, {@code <...>}, {@code ...}, "DÁN ..."
     * (chỗ dán khóa) và {@code [guid]} (khóa tự sinh bằng PowerShell). Giữ danh sách này ngắn: mỗi mục là một lỗ hổng.
     */
    private static final List<String> PLACEHOLDERS = List.of("MOCK", "<", "...", "…", "DÁN", "[guid]");

    /**
     * Mẫu "tên biến kèm giá trị". Ký tự đầu của giá trị không được là {@code $} (tham chiếu {@code ${...}}), dấu huyền
     * hay gạch chéo ngược (tài liệu và mã test viết lại chính mẫu này).
     */
    private static final List<Pattern> LEAK_PATTERNS = List.of(
            Pattern.compile("VNPAY_HASH_SECRET" + "=[^\\s$`\\\\]"),
            Pattern.compile("VNPAY_TMN_CODE" + "=[^\\s$`\\\\]"),
            // Phép gán có khoảng trắng quanh dấu bằng, có hoặc không có dấu nháy (PowerShell, tệp cấu hình)
            Pattern.compile("(?i)VNPAY_(HASH_SECRET|TMN_CODE)\\s*=\\s*['\"]?(?!"
                    + PLACEHOLDERS.stream().map(Pattern::quote).collect(Collectors.joining("|"))
                    + ")[^\\s'\"$`<.\\\\]"),
            // Dạng dấu hai chấm (YAML, mặc định của ${...}). "-?" nuốt cú pháp ${BIEN:-mặc định}: mặc định rỗng không bị bắt
            Pattern.compile("(?i)VNPAY_(HASH_SECRET|TMN_CODE)\\s*:-?\\s*['\"]?(?!"
                    + PLACEHOLDERS.stream().map(Pattern::quote).collect(Collectors.joining("|"))
                    + ")[^\\s'\"$`<.}\\\\-]"),
            Pattern.compile("hash-secret:\\s*[^$\\s`\\\\]"),
            Pattern.compile("(?i)(secret|hash|tmn)[^0-9a-z]{0,6}[0-9a-f]{32,}"),
            Pattern.compile("(?i)\\b[0-9a-f]{32,}[^0-9a-z]{0,6}(secret|hash|tmn)"));

    @DynamicPropertySource
    static void fakeApi(DynamicPropertyRegistry registry) {
        registry.add("app.payment.vnpay.api-url", FAKE::apiUrl);
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    RefundService refunds;

    @Autowired
    PlatformTransactionManager transactionManager;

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
                new PaymentProperties.Mock("https://mock.vnpay.invalid/paymentv2/vpcpay.html", "accept", "unknown"),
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

    @Test
    void aFullPaymentAndRefundRoundLeaksNeitherSecretToTheLogOrTheDatabase(CapturedOutput output) throws Exception {
        FAKE.reset();
        MockMvc mvc = MockMvcBuilders.webAppContextSetup(context).build();
        VnpayFixtures fixtures = new VnpayFixtures(jdbc);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        Instant deadline = clock.instant().plusSeconds(600);
        log.debug("canary-no-secret-leak-011");

        // Lấy liên kết, IPN thành công
        long orderId = OrderEvents.newOrderId();
        long paymentId = fixtures.payment(orderId, "PENDING", deadline);
        String body = mvc.perform(post("/payments/orders/" + orderId + "/payment-link")
                .header("X-User-Id", OrderEvents.CUSTOMER_ID).header("X-User-Roles", "CUSTOMER"))
                .andReturn().getResponse().getContentAsString();
        String paymentUrl = JSON.readTree(body).path("paymentUrl").asString();
        Matcher ref = Pattern.compile("[?&]vnp_TxnRef=([^&]+)").matcher(paymentUrl);
        assertThat(ref.find()).as("liên kết có vnp_TxnRef").isTrue();
        String txnRef = ref.group(1);
        assertThat(paymentUrl).as("mã đối tác thật sự được dùng").contains(TMN_CODE);

        Map<String, String> ipn = VnpayFixtures.ipn(HASH_SECRET, TMN_CODE, txnRef, VnpayFixtures.AMOUNT, "00", "00");
        assertThat(sendIpn(mvc, ipn)).contains("\"00\"");
        // IPN sai chữ ký cũng ghi một dòng nhật ký
        assertThat(sendIpn(mvc, VnpayFixtures.ipn(UUID.randomUUID().toString(), TMN_CODE, txnRef,
                VnpayFixtures.AMOUNT, "00", "00"))).contains("\"97\"");

        // Hoàn tiền: thành công, mã lỗi, phản hồi không ký, cổng tắt
        refund(transaction, paymentId);
        FAKE.responseCode("99");
        refund(transaction, paidOrder(fixtures, deadline));
        FAKE.responseCode("00");
        FAKE.omitSignature(true);
        refund(transaction, paidOrder(fixtures, deadline));
        FAKE.stop();
        refund(transaction, paidOrder(fixtures, deadline));
        FAKE.restart();

        assertThat(FAKE.received()).hasSize(3).allSatisfy(request -> assertThat(request.fields())
                .containsEntry("vnp_TmnCode", TMN_CODE));
        assertThat(jdbc.queryForList("SELECT status FROM refunds ORDER BY id", String.class))
                .containsExactly("SUCCESS", "PENDING", "PENDING", "PENDING");
        assertThat(jdbc.queryForList("SELECT last_error FROM refunds WHERE last_error IS NOT NULL ORDER BY id",
                String.class)).containsExactly("vnp_ResponseCode 99", "PaymentGatewayException",
                        "PaymentGatewayException");
        assertThat(jdbc.queryForList("SELECT query_params ->> 'vnp_TmnCode' FROM vnpay_ipn_logs", String.class))
                .hasSize(2).containsOnly("***");

        assertThat(output.getAll()).contains("canary-no-secret-leak-011").doesNotContain(HASH_SECRET)
                .doesNotContain(TMN_CODE);
        List<String> columns = textColumns();
        assertThat(columns).contains("vnpay_ipn_logs.query_params", "refunds.last_error", "outbox_events.payload");
        assertThat(columnsContaining(columns, txnRef)).as("phép dò đọc được dữ liệu")
                .contains("payment_transactions.txn_ref", "vnpay_ipn_logs.txn_ref");
        assertThat(columnsContaining(columns, HASH_SECRET)).as("cột chứa khóa ký").isEmpty();
        assertThat(columnsContaining(columns, TMN_CODE)).as("cột chứa mã đối tác").isEmpty();
    }

    @Test
    void noRepositoryFileHoldsAValueThatLooksLikeAVnpaySecret() throws Exception {
        List<String> files = new ArrayList<>(gitFiles("ls-files", "-z"));
        files.addAll(gitFiles("ls-files", "-z", "--others", "--exclude-standard"));
        assertThat(files).contains(".env.example", "payment-service/src/main/resources/application.yml");
        // Ca đối chứng: mẫu bắt được giá trị thật. Ghép chuỗi để chính tệp này không khớp
        assertThat(List.of("VNPAY_HASH_SECRET" + "=abc", "VNPAY_TMN_CODE" + "=ABCD1234", "hash-secret" + ": abc",
                "secret" + " = \"" + "0a".repeat(16) + "\"", "0a".repeat(16) + " # tmn",
                "$env:VNPAY_HASH_SECRET" + " = 'abc123'", "$env:VNPAY_TMN_CODE" + "   =   \"AB12CD34\"",
                "set VNPAY_HASH_SECRET" + " = abc123", "VNPAY_HASH_SECRET" + ": abc123",
                "      VNPAY_TMN_CODE" + ": 'AB12CD34'", "${VNPAY_HASH_SECRET" + ":-abc123}",
                "${VNPAY_TMN_CODE" + ":AB12CD34}"))
                .allSatisfy(line -> assertThat(looksLikeASecret(line)).as(line).isTrue());
        // Dạng dấu hai chấm không có giá trị: tham chiếu biến môi trường của application.yml và docker-compose.yml
        assertThat(List.of("${VNPAY_HASH_SECRET:}", "VNPAY_HASH_SECRET: ${VNPAY_HASH_SECRET}",
                "      VNPAY_HASH_SECRET: ${VNPAY_HASH_SECRET:-}", "VNPAY_TMN_CODE: \"\""))
                .allSatisfy(line -> assertThat(looksLikeASecret(line)).as(line).isFalse());
        // Ca đối chứng ngược: chỗ giữ chỗ và phép gán không viết giá trị thì không bị bắt
        assertThat(List.of("$env:VNPAY_TMN_CODE     = 'MOCK0001'",
                "$env:VNPAY_HASH_SECRET  = [guid]::NewGuid().ToString('N')", "VNPAY_HASH_SECRET = '<khóa của bạn>'",
                "VNPAY_HASH_SECRET = '...'", "VNPAY_TMN_CODE = 'DÁN MÃ VÀO ĐÂY'", "VNPAY_HASH_SECRET = $secret",
                "VNPAY_HASH_SECRET = ''"))
                .allSatisfy(line -> assertThat(looksLikeASecret(line)).as(line).isFalse());
        List<String> quickstart = read(QUICKSTART).lines().filter(line -> line.startsWith("$env:VNPAY_")).toList();
        assertThat(quickstart).as("dòng đặt khóa của quickstart.md").hasSize(2)
                .noneMatch(NoSecretLeakTest::looksLikeASecret);

        List<String> found = new ArrayList<>();
        for (String file : files) {
            Path path = REPOSITORY_ROOT.resolve(file);
            if (!Files.isRegularFile(path)) {
                continue;
            }
            String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            if (content.indexOf('\0') >= 0) {
                continue;
            }
            List<String> lines = content.lines().toList();
            for (int i = 0; i < lines.size(); i++) {
                if (looksLikeASecret(lines.get(i))) {
                    // Chỉ nêu tệp và dòng: không đưa giá trị nghi ngờ vào thông báo
                    found.add(file + ":" + (i + 1));
                }
            }
        }
        assertThat(found).isEmpty();
    }

    private static boolean looksLikeASecret(String line) {
        return LEAK_PATTERNS.stream().anyMatch(pattern -> pattern.matcher(line).find());
    }

    private static List<String> gitFiles(String... arguments) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).directory(REPOSITORY_ROOT.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        String listing = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).as("git %s", String.join(" ", arguments)).isZero();
        return listing.isEmpty() ? List.of() : List.of(listing.split("\0"));
    }

    private static String sendIpn(MockMvc mvc, Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder request = get("/vnpay/ipn");
        params.forEach(request::param);
        return mvc.perform(request).andReturn().getResponse().getContentAsString();
    }

    private static long paidOrder(VnpayFixtures fixtures, Instant deadline) {
        long paymentId = fixtures.payment(OrderEvents.newOrderId(), "PAID", deadline);
        fixtures.transaction(paymentId, "SUCCESS");
        return paymentId;
    }

    private void refund(TransactionTemplate transaction, long paymentId) {
        long refundId = transaction.execute(
                status -> refunds.requestRefund(paymentId, RefundService.Reason.RESTAURANT_REJECTED)).getAsLong();
        refunds.execute(refundId);
    }

    /** Mọi cột chữ và JSON của {@code payment_db}, dạng {@code bảng.cột}. */
    private List<String> textColumns() {
        return jdbc.queryForList("""
                SELECT table_name || '.' || column_name FROM information_schema.columns
                WHERE table_schema = 'public'
                    AND data_type IN ('character varying', 'character', 'text', 'json', 'jsonb')""", String.class);
    }

    private List<String> columnsContaining(List<String> columns, String value) {
        return columns.stream().filter(column -> {
            String[] name = column.split("\\.");
            return jdbc.queryForObject("SELECT count(*) FROM \"" + name[0] + "\" WHERE position(? in \"" + name[1]
                    + "\"::text) > 0", Integer.class, value) > 0;
        }).toList();
    }
}
