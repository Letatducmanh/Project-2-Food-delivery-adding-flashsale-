package vn.giaodoan.gateway.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsWebFilter;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/**
 * CORS cho trình duyệt (FR-018), nguồn gốc lấy từ {@code app.gateway.cors.allowed-origins}.
 * Đứng ngay sau {@code CorrelationIdWebFilter} và trước mọi chuỗi bảo mật: preflight {@code OPTIONS} không
 * bao giờ nhận 401/403 mà vẫn có {@code X-Correlation-Id}. Token gửi bằng header {@code Authorization}
 * nên không bật {@code allowCredentials} (không dùng cookie).
 */
@Configuration(proxyBeanMethods = false)
public class CorsConfig {

    private static final long PREFLIGHT_MAX_AGE_SECONDS = 3600;

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 1)
    CorsWebFilter corsWebFilter(GatewayProperties properties) {
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(properties.cors().allowedOrigins());
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-Id", "Idempotency-Key"));
        cors.setExposedHeaders(properties.cors().exposedHeaders());
        cors.setAllowCredentials(false);
        cors.setMaxAge(PREFLIGHT_MAX_AGE_SECONDS);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return new CorsWebFilter(source);
    }
}
