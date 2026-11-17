package vn.giaodoan.identity.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.login;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Lớp cơ sở cho test tích hợp: PostgreSQL 16 và Redis 8 thật qua Testcontainers (dùng chung cho cả JVM test,
 * Ryuk dọn khi thoát), cặp RSA 2048 sinh trong bộ nhớ (khóa bí mật PKCS#8 PEM ghi ra tệp tạm để service đọc
 * như khi chạy thật; khóa công khai giữ lại để test giải mã token). Cần Docker đang chạy.
 *
 * <p>Trước mỗi test, dữ liệu của test trước bị xóa: mọi {@code users} trừ Admin seed (cascade xóa
 * {@code user_roles}, {@code refresh_tokens}), mọi {@code outbox_events}, mọi khóa {@code auth:*} ở Redis.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IdentityIntegrationTest {

    public static final String ADMIN_EMAIL = "admin@giaodoan.local";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");
    private static final GenericContainer<?> REDIS =
            new GenericContainer<>(DockerImageName.parse("redis:8")).withExposedPorts(6379);
    private static final KeyPair KEY_PAIR = generateKeyPair();
    private static final Path PRIVATE_KEY_FILE = writePrivateKey(KEY_PAIR);

    static {
        POSTGRES.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void infrastructure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("app.security.jwt-private-key-location", () -> PRIVATE_KEY_FILE.toUri().toString());
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected StringRedisTemplate redis;

    /** Khóa công khai tương ứng khóa ký của service, để test giải mã token. */
    protected static RSAPublicKey publicKey() {
        return (RSAPublicKey) KEY_PAIR.getPublic();
    }

    /** Một phiên đăng nhập của test: token truy cập, token làm mới, và {@code jti}/{@code exp} của token truy cập. */
    public record TestSession(long userId, String accessToken, String refreshToken, String jti, long exp) {
    }

    /** Đăng ký khách hàng rồi đăng nhập một lần (mật khẩu {@code Matkhau123}); mỗi lần gọi là một thiết bị mới. */
    protected TestSession registerAndLogin(String email, String phone) throws Exception {
        Map<String, Object> registration = validRegistration();
        registration.put("email", email);
        registration.put("phone", phone);
        MvcResult registered = registerCustomer(mockMvc, registration).andExpect(status().isCreated()).andReturn();
        long userId = JSON.readTree(registered.getResponse().getContentAsString()).get("id").asLong();
        return loginAgain(userId, email);
    }

    /** Đăng nhập thêm một lần (thiết bị khác) với tài khoản đã đăng ký bằng mật khẩu {@code Matkhau123}. */
    protected TestSession loginAgain(long userId, String email) throws Exception {
        MvcResult result = login(mockMvc, email, "Matkhau123", null, null).andExpect(status().isOk()).andReturn();
        var body = JSON.readTree(result.getResponse().getContentAsString());
        String accessToken = body.get("accessToken").asString();
        Jwt jwt = NimbusJwtDecoder.withPublicKey(publicKey()).build().decode(accessToken);
        return new TestSession(userId, accessToken, body.get("refreshToken").asString(), jwt.getId(),
                jwt.getExpiresAt().getEpochSecond());
    }

    @BeforeEach
    protected void cleanData() {
        jdbc.update("DELETE FROM outbox_events");
        jdbc.update("DELETE FROM users WHERE email <> ?", ADMIN_EMAIL);
        Set<String> keys = redis.keys("auth:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path writePrivateKey(KeyPair keyPair) {
        String body = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(keyPair.getPrivate().getEncoded());
        String pem = "-----BEGIN PRIVATE KEY-----\n" + body + "\n-----END PRIVATE KEY-----\n";
        try {
            Path file = Files.createTempFile("identity-test-jwt-private-", ".pem");
            file.toFile().deleteOnExit();
            Files.writeString(file, pem, StandardCharsets.US_ASCII);
            return file;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
