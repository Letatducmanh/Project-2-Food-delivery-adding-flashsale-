package vn.giaodoan.restaurant.config;

import java.nio.file.Path;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Thuộc tính {@code app.documents.*}: kho tệp giấy tờ.
 *
 * @param dir          thư mục gốc của kho tệp (bắt buộc, không rỗng); trong Docker là {@code /data/restaurant-documents}
 * @param maxFileBytes dung lượng tối đa mỗi tệp tính bằng byte (mặc định 10 MiB = {@code 10485760}, khớp
 *                     {@code ck_restaurant_documents_size} của V1); phải từ 1 trở lên
 */
@ConfigurationProperties("app.documents")
@Validated
public record DocumentProperties(
        @NotNull Path dir,
        @DefaultValue("10485760") @Min(1) long maxFileBytes) {

    public DocumentProperties {
        if (dir != null && dir.toString().isBlank()) {
            throw new IllegalArgumentException("app.documents.dir không được rỗng");
        }
    }
}
