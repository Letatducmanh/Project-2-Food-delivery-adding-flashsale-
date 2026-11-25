package vn.giaodoan.restaurant;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Nhà hàng đối tác: hồ sơ, giấy tờ cơ sở và kiểm duyệt (tính năng 004).
 * Service không giải mã token: danh tính đến từ header do api-gateway gắn.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class RestaurantServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(RestaurantServiceApplication.class, args);
    }
}
