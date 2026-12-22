package vn.giaodoan.flashsale.build;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

/**
 * Hợp đồng đường đọc nội bộ của restaurant-service ghi flashsale-service là bên gọi thứ hai (tasks.md T047; FR-402;
 * specs/013-fs-phien/contracts/restaurant-internal-api-delta.md). Chỉ GHI THÊM bên gọi, không đổi bất kỳ điều gì khác của hợp
 * đồng cũ. Đọc tệp từ gốc kho mã ({@code ..} của thư mục module).
 */
class RestaurantInternalContractTest {

    private static final Path CONTRACT = Path.of("..", "specs", "008-order-service", "contracts",
            "restaurant-internal-api.md").toAbsolutePath().normalize();

    private static String contract() throws IOException {
        return Files.readString(CONTRACT, StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void theOpeningLineNamesBothCallers() throws IOException {
        assertThat(contract()).contains("**Chỉ order-service và flashsale-service gọi**")
                .contains("flashsale-service từ tính năng 013")
                .contains("qua OpenFeign trong mạng Docker (`lb://restaurant-service`)");
    }

    @Test
    void aSectionDescribesTheSecondCallerWithoutChangingTheContract() throws IOException {
        String text = contract();

        assertThat(text).contains("## Bên gọi thứ hai: flashsale-service (013)");
        String section = text.substring(text.indexOf("## Bên gọi thứ hai: flashsale-service (013)"));
        assertThat(section).contains("cùng hợp đồng").contains("31 mã").contains("`available`")
                .contains("`operatingStatus`").contains("`deliveryFee`").contains("không đổi trường nào")
                .contains("Gateway vẫn chặn đường này từ ngoài");
    }

    @Test
    void theOriginalContractTextIsStillThere() throws IOException {
        String text = contract();

        assertThat(text).contains("# Hợp đồng đường đọc nội bộ của restaurant-service (008, research.md D83)")
                .contains("## `GET /internal/order-lookup?dishIds={id},{id},...`")
                .contains("- Phương thức khác `GET` → `405`.")
                .contains("## Test ở restaurant-service");
    }
}
