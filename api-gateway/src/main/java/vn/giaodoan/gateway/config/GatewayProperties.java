package vn.giaodoan.gateway.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Cấu hình riêng của cổng, tiền tố {@code app.gateway} (data-model.md mục 2).
 *
 * @param publicPaths  mẫu Ant của route công khai, không cần token
 * @param roleRules    vai trò bắt buộc cho từng nhóm route (FR-025)
 * @param deniedPaths  đường quản trị nội bộ, luôn bị từ chối (FR-033)
 * @param wsTokenPaths đường WebSocket được phép đọc token từ tham số {@code access_token}
 * @param cors         cấu hình CORS (FR-018)
 */
@ConfigurationProperties("app.gateway")
public record GatewayProperties(
        @DefaultValue List<String> publicPaths,
        @DefaultValue List<RoleRule> roleRules,
        @DefaultValue({"/api/*/actuator", "/api/*/actuator/**"}) List<String> deniedPaths,
        @DefaultValue("/api/*/ws/**") List<String> wsTokenPaths,
        @DefaultValue Cors cors) {

    /**
     * @param pattern mẫu Ant của đường dẫn
     * @param methods phương thức HTTP áp dụng; rỗng nghĩa là mọi phương thức
     * @param roles   mã vai trò được phép (CUSTOMER, MERCHANT, ADMIN)
     */
    public record RoleRule(String pattern, @DefaultValue List<String> methods, @DefaultValue List<String> roles) {
    }

    /**
     * @param allowedOrigins nguồn gốc được phép gọi từ trình duyệt
     * @param exposedHeaders header lộ cho trình duyệt
     */
    public record Cors(
            @DefaultValue("http://localhost:5173") List<String> allowedOrigins,
            @DefaultValue({
                    "X-Correlation-Id",
                    "X-RateLimit-Remaining",
                    "X-RateLimit-Replenish-Rate",
                    "X-RateLimit-Burst-Capacity",
                    "X-RateLimit-Requested-Tokens"}) List<String> exposedHeaders) {
    }
}
