package vn.giaodoan.restaurant.config;

import java.util.List;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import vn.giaodoan.restaurant.security.CurrentUserResolver;
import vn.giaodoan.restaurant.security.RoleInterceptor;

/**
 * Đăng ký lớp phân quyền theo header của Gateway (research.md D13): {@link RoleInterceptor} tự chọn đường cần kiểm
 * theo bộ so khớp đường dẫn của Spring MVC, {@link CurrentUserResolver} đưa danh tính vào tham số hàm xử lý. Không dùng
 * {@code spring-boot-starter-security}, không giải mã JWT.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new RoleInterceptor());
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new CurrentUserResolver());
    }
}
