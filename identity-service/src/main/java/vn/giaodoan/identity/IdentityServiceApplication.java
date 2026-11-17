package vn.giaodoan.identity;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Tài khoản, đăng nhập, phiên đăng nhập và ký JWT (tính năng 002).
 * Service chỉ ký token, không giải mã: danh tính đến từ header do api-gateway gắn.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class IdentityServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(IdentityServiceApplication.class, args);
    }
}
