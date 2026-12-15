package vn.giaodoan.payment.security;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.RequestPath;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import vn.giaodoan.payment.web.ApiException;
import vn.giaodoan.payment.web.ErrorCode;

/**
 * Lớp kiểm vai trò thứ hai của payment-service (research.md D149, contracts/payment-api.md mục 1), sau Gateway:
 * {@code /payments} và {@code /payments/**} đòi {@code CUSTOMER}; {@code /admin} và {@code /admin/**} (hoàn tiền, củng cố sau
 * 011) đòi {@code ADMIN}; mọi đường khác (kể cả {@code /vnpay/ipn}, công khai và chỉ
 * bảo vệ bằng chữ ký VNPay) không đòi gì. Đường được so bằng chính bộ so khớp {@link PathPattern} của Spring MVC. Thứ tự:
 * thiếu hoặc sai {@code X-User-Id} thì 401, rồi mới tới vai trò (403).
 */
public class RoleInterceptor implements HandlerInterceptor {

    public static final String CUSTOMER = "CUSTOMER";
    public static final String ADMIN = "ADMIN";

    private record Rule(PathPattern pattern, String role) {
    }

    private static final List<Rule> RULES = List.of(
            rule("/payments", CUSTOMER),
            rule("/payments/**", CUSTOMER),
            // Củng cố sau 011, việc 3: đường quản trị (hoàn tiền) chỉ ADMIN
            rule("/admin", ADMIN),
            rule("/admin/**", ADMIN));

    private static Rule rule(String pattern, String role) {
        return new Rule(PathPatternParser.defaultInstance.parse(pattern), role);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String requiredRole = requiredRole(request);
        if (requiredRole == null) {
            return true;
        }
        CurrentUser user = CurrentUser.from(request);
        if (!user.hasRole(requiredRole)) {
            throw new ApiException(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN,
                    "Bạn không có quyền thực hiện thao tác này");
        }
        return true;
    }

    private static String requiredRole(HttpServletRequest request) {
        RequestPath requestPath = ServletRequestPathUtils.parseAndCache(request);
        PathContainer path = requestPath.pathWithinApplication();
        for (Rule rule : RULES) {
            if (rule.pattern().matches(path)) {
                return rule.role();
            }
        }
        return null;
    }
}
