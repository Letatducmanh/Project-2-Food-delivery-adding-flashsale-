package vn.giaodoan.restaurant.config;

import java.nio.file.Path;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.dish-images.*}: kho ảnh món (tính năng 005, research.md D25), tách khỏi kho giấy tờ vì ảnh món
 * được phục vụ công khai còn giấy tờ thì riêng tư.
 *
 * @param dir          thư mục gốc của kho ảnh (bắt buộc, không rỗng); trong Docker là {@code /data/restaurant-images}
 * @param maxFileBytes dung lượng tối đa mỗi ảnh tính bằng byte (mặc định 5 MiB = {@code 5242880}, spec C8); từ 1 trở lên
 */
@ConfigurationProperties("app.dish-images")
@Validated
public record DishImageProperties(
        @NotNull Path dir,
        @DefaultValue("5242880") @Min(1) long maxFileBytes) {

    public DishImageProperties {
        if (dir != null && dir.toString().isBlank()) {
            throw new IllegalArgumentException("app.dish-images.dir không được rỗng");
        }
    }
}
