package vn.giaodoan.restaurant.cuisine;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /cuisine-types}: danh sách loại hình đang hoạt động, sắp theo {@code displayOrder}. Đường công khai,
 * không đòi danh tính (không nằm trong quy tắc của {@code RoleInterceptor}).
 */
@RestController
public class CuisineTypeController {

    private final CuisineTypeRepository cuisineTypes;

    public CuisineTypeController(CuisineTypeRepository cuisineTypes) {
        this.cuisineTypes = cuisineTypes;
    }

    @GetMapping("/cuisine-types")
    public List<CuisineTypeResponse> list() {
        return cuisineTypes.findByActiveTrueOrderByDisplayOrderAsc().stream().map(CuisineTypeResponse::from).toList();
    }
}
