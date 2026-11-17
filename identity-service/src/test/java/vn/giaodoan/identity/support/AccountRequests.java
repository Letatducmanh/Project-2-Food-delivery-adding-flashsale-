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

    public static ResultActions post(MockMvc mockMvc, String path, Object body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(path)
                .contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(body).getBytes(StandardCharsets.UTF_8)));
    }
}
