package vn.giaodoan.identity.support;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.json.JsonMapper;

/** Tiện ích test: dựng thân yêu cầu và gọi các đường của identity-service qua MockMvc (gọi thẳng, không qua Gateway). */
public final class AccountRequests {

    public static final JsonMapper JSON = JsonMapper.builder().build();

    private AccountRequests() {
    }

    /** Thân đăng ký hợp lệ; test sửa từng trường để tạo ca lỗi. */
    public static Map<String, Object> validRegistration() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fullName", "Nguyễn Văn A");
        body.put("email", "khach@example.com");
        body.put("phone", "0901234567");
        body.put("password", "Matkhau123");
        return body;
    }

    public static ResultActions registerCustomer(MockMvc mockMvc, Map<String, Object> body) throws Exception {
        return post(mockMvc, "/auth/register/customer", body);
    }

    /** Đăng nhập; {@code userAgent} và {@code forwardedFor} có thể {@code null} (không gửi header). */
    public static ResultActions login(MockMvc mockMvc, String email, String password, String userAgent,
            String forwardedFor) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", password);
        var request = MockMvcRequestBuilders.post("/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8));
        if (userAgent != null) {
            request.header("User-Agent", userAgent);
        }
        if (forwardedFor != null) {
            request.header("X-Forwarded-For", forwardedFor);
        }
        return mockMvc.perform(request);
    }

    /**
     * Đăng xuất như Gateway đã gắn header sau khi kiểm tra token (gọi thẳng service, không qua Gateway). Giá trị
     * header {@code null} nghĩa là không gửi header đó.
     */
    public static ResultActions logout(MockMvc mockMvc, String userId, String tokenId, String expiresAt, Object body)
            throws Exception {
        var request = MockMvcRequestBuilders.post("/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8));
        if (userId != null) {
            request.header("X-User-Id", userId);
        }
        if (tokenId != null) {
            request.header("X-Token-Id", tokenId);
        }
        if (expiresAt != null) {
            request.header("X-Token-Expires-At", expiresAt);
        }
        return mockMvc.perform(request);
    }

    public static ResultActions post(MockMvc mockMvc, String path, Object body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8)));
    }
}
