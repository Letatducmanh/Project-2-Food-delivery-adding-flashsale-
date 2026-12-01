package vn.giaodoan.restaurant.menu;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.giaodoan.restaurant.support.TestFiles.MIB;

import java.net.http.HttpRequest;
import java.util.Map;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.support.MenuIntegrationTest;
import vn.giaodoan.restaurant.support.RestaurantRequests.Multipart;
import vn.giaodoan.restaurant.support.StoreState;
import vn.giaodoan.restaurant.support.TestFiles;

/**
 * D29: {@code PUT multipart/form-data} qua Tomcat THẬT được Spring phân tích đủ phần; phần {@code image} tùy chọn; thân quá
 * vòng ngoài 21 MiB là {@code 413} không có {@code errors}; không phải multipart là {@code 415}.
 */
class MultipartPutTest extends MenuIntegrationTest {

    private Dish approvedDish() {
        long rid = approvedRestaurantOf(OWNER).getId();
        return dishes().dish(rid).name("Cũ").description("Mô tả cũ").status(DishStatus.APPROVED).create();
    }

    @Test
    void everyPartOfAPutMultipartBodyIsParsed() {
        Dish dish = approvedDish();
        Multipart form = new Multipart().field("version", "0").field("name", "Tên đã đổi")
                .field("description", "Mô tả đã đổi").file("image", "moi.jpg", "image/jpeg", TestFiles.jpeg());

        Response response = putMultipart(dishUrl(dish.getId()), owner(), form);

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        JsonNode view = response.json();
        assertThat(view.get("name").asString()).isEqualTo("Tên đã đổi");
        assertThat(view.get("description").asString()).isEqualTo("Mô tả đã đổi");
        assertThat(view.get("version").asInt()).isEqualTo(1);
        assertThat((String) dishRow(dish.getId()).get("image_url")).endsWith(".jpg");
    }

    @Test
    void aBodyWithoutTheImagePartIsValidAndKeepsTheOldImage() {
        Dish dish = approvedDish();

        Response response = putMultipart(dishUrl(dish.getId()), owner(),
                new Multipart().field("version", "0").field("name", "Tên đã đổi"));

        assertThat(response.status()).as(response.text()).isEqualTo(200);
        assertThat(dishRow(dish.getId()).get("image_url")).isEqualTo(dish.getImageKey());
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(dish.getImageKey());
    }

    @Test
    void aStreamedBodyOver21MiBIs413WithoutErrorsAndChangesNothing() {
        Dish dish = approvedDish();
        Map<String, Object> row = dishRow(dish.getId());
        Multipart form = new Multipart().field("version", "0").field("name", "Tên đã đổi")
                .filePadded("image", "qua-lon.png", "image/png", TestFiles.PNG_HEADER, 22 * MIB);
        // tải theo luồng: với Content-Length, HttpClient của JDK không đọc được 413 khi Tomcat đóng kết nối (xem 004)
        HttpRequest request = multipartRequest("PUT", dishUrl(dish.getId()), owner(), form, true);

        Response response = send(request);

        assertError(response, 413, "PAYLOAD_TOO_LARGE");
        assertThat(dishRow(dish.getId())).isEqualTo(row);
        assertThat(StoreState.filesIn(dishImagesDir())).containsExactly(dish.getImageKey());
    }

    @Test
    void aJsonBodyIs415() {
        Dish dish = approvedDish();
        Map<String, Object> row = dishRow(dish.getId());

        Response response = putJson(dishUrl(dish.getId()), owner(), "{\"version\":0,\"name\":\"X\"}");

        assertError(response, 415, "UNSUPPORTED_MEDIA_TYPE");
        assertThat(dishRow(dish.getId())).isEqualTo(row);
    }

    @Test
    void aBodyWithoutAContentTypeIs415() {
        Dish dish = approvedDish();

        assertError(putWithoutBody(dishUrl(dish.getId()), owner()), 415, "UNSUPPORTED_MEDIA_TYPE");
    }
}
