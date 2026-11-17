package vn.giaodoan.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static vn.giaodoan.identity.support.AccountRequests.JSON;
import static vn.giaodoan.identity.support.AccountRequests.login;
import static vn.giaodoan.identity.support.AccountRequests.logout;
import static vn.giaodoan.identity.support.AccountRequests.post;
import static vn.giaodoan.identity.support.AccountRequests.registerCustomer;
import static vn.giaodoan.identity.support.AccountRequests.validRegistration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import vn.giaodoan.identity.support.IdentityIntegrationTest;

/**
 * SC-009: mật khẩu rõ và refresh token gốc không rò ra log, thân phản hồi lỗi hay bất kỳ cột nào trong DB.
 *
 * <p>Log được hạ xuống mức chi tiết nhất (web, SQL, tham số bind, mã của service) để một dòng log vô tình chứa bí mật
 * sẽ lộ ra. Test chứng minh bộ bắt log có tác dụng bằng một dòng canary ở đầu (xem {@link #captureSeesLogs}) và bằng
 * việc dò cả những chuỗi chắc chắn có mặt (bản băm token) để chắc phép dò DB thật sự đọc dữ liệu.
 */
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "logging.level.vn.giaodoan=TRACE",
        "logging.level.org.springframework.web=DEBUG",
        "logging.level.org.hibernate.SQL=DEBUG",
        "logging.level.org.hibernate.orm.jdbc.bind=TRACE"
})
class NoSecretLeakTest extends IdentityIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(NoSecretLeakTest.class);

    /** Mật khẩu duy nhất, hợp lệ theo quy tắc (8-64, ASCII in được, có chữ và số). */
    private static final String PASSWORD = "Zq9!xT7mK2";
    private static final String EMAIL = "bi.mat@example.com";

    @Test
    void captureSeesLogs(CapturedOutput output) {
        log.info("canary-no-secret-leak-test");
        assertThat(output.getAll()).contains("canary-no-secret-leak-test");
    }

    @Test
    void passwordAndRefreshTokenNeverLeak(CapturedOutput output) throws Exception {
        List<String> secretsToHide = new ArrayList<>();
        secretsToHide.add(PASSWORD);
        // Token truy cập hợp lệ trong thân thành công nhưng không được vào log; dò bằng đoạn đầu của phần payload,
        // vì Spring cắt giá trị dài ở dòng DEBUG "Writing [...]" nên chuỗi token đầy đủ sẽ không bao giờ khớp
        List<String> accessTokenFragments = new ArrayList<>();
        List<String> errorBodies = new ArrayList<>();
        List<String> successBodies = new ArrayList<>();

        // Đăng ký (thành công)
        Map<String, Object> registration = validRegistration();
        registration.put("email", EMAIL);
        registration.put("password", PASSWORD);
        MvcResult registered = registerCustomer(mockMvc, registration).andExpect(status().isCreated()).andReturn();
        successBodies.add(registered.getResponse().getContentAsString());

        // Đăng nhập hai thiết bị, thu refresh token gốc
        String[] refreshTokens = new String[2];
        String accessToken = null;
        for (int i = 0; i < 2; i++) {
            MvcResult loggedIn = login(mockMvc, EMAIL, PASSWORD, "JUnit/" + i, null)
                    .andExpect(status().isOk()).andReturn();
            successBodies.add(loggedIn.getResponse().getContentAsString());
            var body = JSON.readTree(loggedIn.getResponse().getContentAsString());
            refreshTokens[i] = body.get("refreshToken").asString();
            secretsToHide.add(refreshTokens[i]);
            accessTokenFragments.add(payloadFragment(body.get("accessToken").asString()));
            if (i == 0) {
                accessToken = body.get("accessToken").asString();
            }
        }
        Jwt jwt = NimbusJwtDecoder.withPublicKey(publicKey()).build().decode(accessToken);
        long userId = Long.parseLong(jwt.getSubject());

        // Làm mới (thành công): thân chứa token truy cập mới, không chứa mật khẩu
        MvcResult refreshed = post(mockMvc, "/auth/refresh", Map.of("refreshToken", refreshTokens[0]))
                .andExpect(status().isOk()).andReturn();
        successBodies.add(refreshed.getResponse().getContentAsString());
        accessTokenFragments.add(payloadFragment(
                JSON.readTree(refreshed.getResponse().getContentAsString()).get("accessToken").asString()));

        // Các ca lỗi: mỗi thân lỗi không được chứa mật khẩu hay refresh token gốc
        errorBodies.add(body(login(mockMvc, EMAIL, PASSWORD + "sai", null, null).andExpect(status().isUnauthorized())));
        errorBodies.add(body(login(mockMvc, "khong.ton.tai@example.com", PASSWORD, null, null)
                .andExpect(status().isUnauthorized())));
        errorBodies.add(body(post(mockMvc, "/auth/login", Map.of("email", EMAIL, "password", ""))
                .andExpect(status().isBadRequest())));
        // Đăng ký sai dữ liệu nhưng vẫn mang mật khẩu thật: email sai định dạng, và mật khẩu có ký tự ngoài ASCII
        Map<String, Object> badEmail = validRegistration();
        badEmail.put("email", "khong-phai-email");
        badEmail.put("password", PASSWORD);
        errorBodies.add(body(registerCustomer(mockMvc, badEmail).andExpect(status().isBadRequest())));
        Map<String, Object> nonAscii = validRegistration();
        nonAscii.put("email", "khac@example.com");
        nonAscii.put("password", PASSWORD + "é");
        errorBodies.add(body(registerCustomer(mockMvc, nonAscii).andExpect(status().isBadRequest())));
        // Đăng ký trùng email
        errorBodies.add(body(registerCustomer(mockMvc, registration).andExpect(status().isConflict())));
        // Làm mới và đăng xuất bằng token lạ; đăng xuất bằng refresh token thật của người khác (thân lỗi không được dội lại token)
        errorBodies.add(body(post(mockMvc, "/auth/refresh", Map.of("refreshToken", "token-khong-ton-tai"))
                .andExpect(status().isUnauthorized())));
        errorBodies.add(body(logout(mockMvc, String.valueOf(userId + 999_999), jwt.getId(),
                String.valueOf(jwt.getExpiresAt().getEpochSecond()), Map.of("refreshToken", refreshTokens[1]))
                .andExpect(status().isBadRequest())));
        errorBodies.add(body(logout(mockMvc, String.valueOf(userId), jwt.getId(), "khong-phai-so",
                Map.of("refreshToken", refreshTokens[1])).andExpect(status().isBadRequest())));

        // Đăng xuất (thành công) rồi làm mới lại bằng token đã thu hồi: lỗi
        logout(mockMvc, String.valueOf(userId), jwt.getId(), String.valueOf(jwt.getExpiresAt().getEpochSecond()),
                Map.of("refreshToken", refreshTokens[0])).andExpect(status().isNoContent());
        errorBodies.add(body(post(mockMvc, "/auth/refresh", Map.of("refreshToken", refreshTokens[0]))
                .andExpect(status().isUnauthorized())));

        // 1. Thân phản hồi lỗi: không chứa mật khẩu lẫn refresh token gốc
        for (String errorBody : errorBodies) {
            for (String secret : secretsToHide) {
                assertThat(errorBody).as("thân lỗi %s", errorBody).doesNotContain(secret);
            }
        }
        // 2. Thân phản hồi thành công: không chứa mật khẩu (refresh token gốc được phép có ở đăng nhập)
        for (String successBody : successBodies) {
            assertThat(successBody).doesNotContain(PASSWORD);
        }
        // 3. Log: không chứa mật khẩu, không chứa refresh token gốc
        String logs = output.getAll();
        assertThat(logs).as("log phải có nội dung thì phép dò mới có nghĩa").contains("auth");
        for (String secret : secretsToHide) {
            assertThat(logs).doesNotContain(secret);
        }
        for (String fragment : accessTokenFragments) {
            assertThat(logs).as("đoạn token truy cập trong log").doesNotContain(fragment);
        }
        // Chứng minh phép dò chạm tới đúng các dòng DEBUG của Spring: dòng "Read ..." (yêu cầu) và "Writing [...]"
        // (phản hồi chứa token) có mặt, và giá trị bí mật trong đó đã bị che
        assertThat(logs).contains("LoginRequest[email=" + EMAIL + ", password=***]");
        assertThat(logs).contains("RefreshRequest[refreshToken=***]");
        assertThat(logs).contains("LogoutRequest[refreshToken=***]");
        assertThat(logs).contains("Writing [LoginResponse[accessToken=***");
        assertThat(logs).contains("Writing [RefreshResponse[accessToken=***");
        // 4. Mọi cột của mọi bảng nghiệp vụ: dò toàn bộ dòng ép thành chuỗi
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables "
                        + "WHERE table_schema = 'public' AND table_type = 'BASE TABLE'", String.class);
        assertThat(tables).contains("users", "refresh_tokens", "outbox_events");
        Map<String, List<String>> rowsByTable = new LinkedHashMap<>();
        for (String table : tables) {
            rowsByTable.put(table, jdbc.queryForList("SELECT t::text FROM \"" + table + "\" t", String.class));
        }
        assertThat(rowsByTable.get("users")).as("có dòng users thì phép dò mới có nghĩa").isNotEmpty();
        assertThat(rowsByTable.get("refresh_tokens")).isNotEmpty();
        assertThat(rowsByTable.get("outbox_events")).isNotEmpty();
        rowsByTable.forEach((table, rows) -> rows.forEach(row -> secretsToHide.forEach(
                secret -> assertThat(row).as("bảng %s", table).doesNotContain(secret))));
    }

    /** Hai mươi ký tự đầu của phần payload (đoạn giữa) của JWT: duy nhất cho mỗi token, không có trong header chung. */
    private static String payloadFragment(String jwt) {
        return jwt.split("\\.")[1].substring(0, 20);
    }

    private static String body(org.springframework.test.web.servlet.ResultActions actions) throws Exception {
        return actions.andReturn().getResponse().getContentAsString();
    }
}
