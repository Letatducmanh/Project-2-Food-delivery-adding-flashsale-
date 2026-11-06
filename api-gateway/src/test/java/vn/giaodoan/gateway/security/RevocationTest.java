package vn.giaodoan.gateway.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.giaodoan.gateway.support.GatewayIntegrationTest;
import vn.giaodoan.gateway.support.RedisTestSupport;
import vn.giaodoan.gateway.support.TestTokenFactory;

@ExtendWith(OutputCaptureExtension.class)
class RevocationTest extends GatewayIntegrationTest {

    private static final String PROTECTED_PATH = "/api/order-service/ping";
    /** Đường công khai mặc định (tạm) của VNPay; service giả trả lời giống /echo. */
    private static final String PUBLIC_PATH = "/api/payment-service/vnpay/ipn";
    private static final String WARNING = "Không kiểm tra được trạng thái thu hồi token";

    @BeforeEach
    @AfterEach
    void cleanRedis() {
        RedisTestSupport.start();
        RedisTestSupport.flushAll();
    }

    @Test
    void blacklistedJtiIs401() {
        String jti = UUID.randomUUID().toString();
        RedisTestSupport.set("auth:blacklist:" + jti, "1", 60);

        assertStandardError(
                withToken(TestTokenFactory.token().jti(jti).build()).get().uri(PROTECTED_PATH).exchange(),
                401, "UNAUTHENTICATED");
    }

    @Test
    void tokenWithOtherJtiIsNotAffectedByBlacklist() {
        RedisTestSupport.set("auth:blacklist:" + UUID.randomUUID(), "1", 60);

        client().get().uri(PROTECTED_PATH).exchange().expectStatus().isOk();
    }

    @Test
    void tokenIssuedBeforeOrAtLockTimeIs401() {
        Instant iat = Instant.now().minusSeconds(100);
        String token = TestTokenFactory.token().subject("77").issuedAt(iat).build();

        RedisTestSupport.set("auth:user-revoked:77", Long.toString(iat.getEpochSecond()), 60);
        assertStandardError(withToken(token).get().uri(PROTECTED_PATH).exchange(), 401, "UNAUTHENTICATED");

        RedisTestSupport.set("auth:user-revoked:77", Long.toString(iat.getEpochSecond() + 1), 60);
        assertStandardError(withToken(token).get().uri(PROTECTED_PATH).exchange(), 401, "UNAUTHENTICATED");
    }

    @Test
    void tokenIssuedAfterLockTimeIsAllowed() {
        Instant iat = Instant.now().minusSeconds(100);
        String token = TestTokenFactory.token().subject("78").issuedAt(iat).build();

        RedisTestSupport.set("auth:user-revoked:78", Long.toString(iat.getEpochSecond() - 1), 60);

        withToken(token).get().uri(PROTECTED_PATH).exchange().expectStatus().isOk();
    }

    @Test
    void lockOfAnotherUserDoesNotAffect() {
        RedisTestSupport.set("auth:user-revoked:999", Long.toString(Instant.now().getEpochSecond() + 60), 60);

        client().get().uri(PROTECTED_PATH).exchange().expectStatus().isOk();
    }

    @Test
    void redisNotAnsweringIs503FastWithWarningAndPublicRouteStillWorks(CapturedOutput output) {
        RedisTestSupport.stop();

        long start = System.nanoTime();
        assertStandardError(client().get().uri(PROTECTED_PATH).exchange(), 503, "SERVICE_UNAVAILABLE");
        Duration protectedElapsed = Duration.ofNanos(System.nanoTime() - start);

        start = System.nanoTime();
        anonymous().get().uri(PUBLIC_PATH).exchange().expectStatus().isOk();
        Duration publicElapsed = Duration.ofNanos(System.nanoTime() - start);

        assertThat(protectedElapsed).as("503 khi Redis không trả lời").isLessThan(Duration.ofSeconds(2));
        assertThat(publicElapsed).as("route công khai không bị chậm").isLessThan(Duration.ofSeconds(1));
        assertThat(output.getAll().lines().filter(line -> line.contains(WARNING) && line.contains("WARN")))
                .as("log cảnh báo").isNotEmpty();
    }
}
