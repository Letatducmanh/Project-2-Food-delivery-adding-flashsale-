package vn.giaodoan.restaurant.menu;

import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Đường ảnh CÔNG KHAI ({@code GET /dishes/{dishId}/image}; contracts/dish-image.md; FR-037, FR-037a): không đòi vai trò và
 * không đọc danh tính. Điều kiện duy nhất: món {@code APPROVED} và chưa xóa mềm; mọi trường hợp khác (chờ duyệt, bị từ
 * chối, đã gỡ, đã xóa, không tồn tại, mã không phải số) cho CÙNG {@code 404 DISH_NOT_FOUND}. Điều kiện được kiểm trước khi
 * so {@code ETag} nên món ẩn không bao giờ nhận {@code 304}. Truy vấn theo khóa chính. Chỉ {@code GET} và {@code HEAD};
 * phương thức khác {@code 405}.
 */
@RestController
public class PublicDishImageController {

    private final DishRepository dishes;
    private final DishImageService images;

    public PublicDishImageController(DishRepository dishes, DishImageService images) {
        this.dishes = dishes;
        this.images = images;
    }

    @GetMapping("/dishes/{dishId}/image")
    public ResponseEntity<InputStreamResource> image(@PathVariable("dishId") String dishId,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        Dish dish = MerchantDishService.parseId(dishId).stream().boxed()
                .findFirst()
                .flatMap(dishes::findPublicById)
                .orElseThrow(MerchantDishService::dishNotFound);
        return images.serve(dish, DishImageService.Mode.PUBLIC, ifNoneMatch);
    }
}
