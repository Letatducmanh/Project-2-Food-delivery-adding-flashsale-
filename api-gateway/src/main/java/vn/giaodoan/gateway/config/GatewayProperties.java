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
 * @param purchaseLimit giới hạn tốc độ của đường mua Flash Sale (014, D223); route flashsale-service-purchase đọc từ đây
 */
@ConfigurationProperties("app.gateway")
public record GatewayProperties(
        @DefaultValue List<String> publicPaths,
        @DefaultValue List<RoleRule> roleRules,
        @DefaultValue({"/api/*/actuator", "/api/*/actuator/**"}) List<String> deniedPaths,
        @DefaultValue("/api/*/ws/**") List<String> wsTokenPaths,
        @DefaultValue Cors cors,
        @DefaultValue PurchaseLimit purchaseLimit) {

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

    /**
     * Kiểm lúc khởi động vì thư viện không chặn mọi giá trị sai: {@code burst} bằng 0 thì không ai mua được, {@code burst}
     * nhỏ hơn nửa {@code rate} thì mất hẳn giới hạn (specs/014-fs-giu-suat/research.md D223).
     *
     * @param rate  số yêu cầu mỗi giây của một khách, ít nhất 1
     * @param burst số yêu cầu dồn tối đa, ít nhất bằng {@code rate}
     */
    public record PurchaseLimit(@DefaultValue("2") int rate, @DefaultValue("5") int burst) {

        public PurchaseLimit {
            if (rate < 1 || burst < rate) {
                throw new IllegalArgumentException("Giới hạn đường mua Flash Sale sai: cần FLASHSALE_PURCHASE_RATE >= 1 và "
                        + "FLASHSALE_PURCHASE_BURST >= FLASHSALE_PURCHASE_RATE, nhưng nhận FLASHSALE_PURCHASE_RATE = " + rate
                        + ", FLASHSALE_PURCHASE_BURST = " + burst + ".");
            }
        }
    }
}
