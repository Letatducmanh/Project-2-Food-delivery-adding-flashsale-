package vn.giaodoan.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import vn.giaodoan.identity.auth.IssuedAccessToken;
import vn.giaodoan.identity.auth.LoginRequest;
import vn.giaodoan.identity.auth.LoginResponse;
import vn.giaodoan.identity.auth.LogoutRequest;
import vn.giaodoan.identity.auth.RefreshRequest;
import vn.giaodoan.identity.auth.RefreshResponse;
import vn.giaodoan.identity.auth.RegisterRequest;

/**
 * T065a: {@code toString()} của mọi record mang mật khẩu hoặc token che giá trị bí mật bằng {@code ***} nhưng vẫn in
 * các trường khác để gỡ lỗi. Cần thiết vì Spring ghi log DEBUG các đối tượng yêu cầu/phản hồi bằng {@code toString()}.
 */
class SecretMaskingToStringTest {

    private static final String PASSWORD = "Zq9!xT7mK2";
    private static final String ACCESS_TOKEN = "eyJhbGciOiJSUzI1NiJ9.eyJzdWIiOiIxIn0.chu-ky-mau";
    private static final String REFRESH_TOKEN = "sR_qZ1aBcDeFgHiJkLmNoPqRsTuVwXyZ0123456789a";

    @Test
    void registerRequestMasksPassword() {
        String text = new RegisterRequest("Nguyễn Văn A", "a@example.com", "0901234567", PASSWORD).toString();

        assertThat(text).doesNotContain(PASSWORD).contains("password=***");
        assertThat(text).contains("fullName=Nguyễn Văn A", "email=a@example.com", "phone=0901234567");
    }

    @Test
    void loginRequestMasksPassword() {
        String text = new LoginRequest("a@example.com", PASSWORD).toString();

        assertThat(text).doesNotContain(PASSWORD).contains("password=***");
        assertThat(text).contains("email=a@example.com");
    }

    @Test
    void refreshRequestMasksRefreshToken() {
        String text = new RefreshRequest(REFRESH_TOKEN).toString();

        assertThat(text).doesNotContain(REFRESH_TOKEN).contains("refreshToken=***");
        assertThat(text).startsWith("RefreshRequest[");
    }

    @Test
    void logoutRequestMasksRefreshToken() {
        String text = new LogoutRequest(REFRESH_TOKEN).toString();

        assertThat(text).doesNotContain(REFRESH_TOKEN).contains("refreshToken=***");
        assertThat(text).startsWith("LogoutRequest[");
    }

    @Test
    void loginResponseMasksBothTokens() {
        LoginResponse.UserSummary user = new LoginResponse.UserSummary(7L, "a@example.com", "Nguyễn Văn A",
                List.of("CUSTOMER"));
        String text = new LoginResponse(ACCESS_TOKEN, "Bearer", 900, REFRESH_TOKEN, 604800, user).toString();

        assertThat(text).doesNotContain(ACCESS_TOKEN).doesNotContain(REFRESH_TOKEN);
        assertThat(text).contains("accessToken=***", "refreshToken=***");
        assertThat(text).contains("tokenType=Bearer", "expiresIn=900", "refreshExpiresIn=604800");
        assertThat(text).contains("a@example.com", "CUSTOMER");
    }

    @Test
    void refreshResponseMasksAccessToken() {
        String text = new RefreshResponse(ACCESS_TOKEN, "Bearer", 900).toString();

        assertThat(text).doesNotContain(ACCESS_TOKEN).contains("accessToken=***");
        assertThat(text).contains("tokenType=Bearer", "expiresIn=900");
    }

    @Test
    void issuedAccessTokenMasksToken() {
        String text = new IssuedAccessToken(ACCESS_TOKEN, 900).toString();

        assertThat(text).doesNotContain(ACCESS_TOKEN).contains("token=***");
        assertThat(text).contains("expiresInSeconds=900");
    }
}
