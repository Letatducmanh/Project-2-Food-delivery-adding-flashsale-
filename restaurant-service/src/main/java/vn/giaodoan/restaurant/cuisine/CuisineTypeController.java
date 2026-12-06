package vn.giaodoan.restaurant.cuisine;

import java.util.List;
import java.util.Optional;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.type.TypeReference;
import vn.giaodoan.restaurant.cache.PublicCache;
import vn.giaodoan.restaurant.cache.PublicCacheKeys;
import vn.giaodoan.restaurant.config.PublicCacheProperties;

/**
 * {@code GET /cuisine-types}: danh sách loại hình đang hoạt động, sắp theo {@code displayOrder}. Đường công khai,
 * không đòi danh tính (không nằm trong quy tắc của {@code RoleInterceptor}). Đọc qua đệm khóa
 * {@code cuisine-types::all} (tính năng 006, FR-019a): chưa có thao tác ghi nào đổi bảng này nên không có đường làm mất
 * hiệu lực; bản đệm hết hạn sau {@code app.public-cache.cuisine-types-ttl}.
 */
@RestController
public class CuisineTypeController {

    private static final TypeReference<List<CuisineTypeResponse>> LIST = new TypeReference<>() {
    };

    private final CuisineTypeRepository cuisineTypes;
    private final PublicCache cache;
    private final PublicCacheProperties cacheProperties;

    public CuisineTypeController(CuisineTypeRepository cuisineTypes, PublicCache cache,
            PublicCacheProperties cacheProperties) {
        this.cuisineTypes = cuisineTypes;
        this.cache = cache;
        this.cacheProperties = cacheProperties;
    }

    @GetMapping("/cuisine-types")
    public List<CuisineTypeResponse> list() {
        return cache.read(PublicCacheKeys.CUISINE_TYPES, LIST,
                types -> types.stream().allMatch(type -> type != null && CuisineTypeResponse.isComplete(type)),
                cacheProperties.cuisineTypesTtl(),
                () -> Optional.of(cuisineTypes.findByActiveTrueOrderByDisplayOrderAsc().stream()
                        .map(CuisineTypeResponse::from).toList()))
                .orElseThrow();
    }
}
