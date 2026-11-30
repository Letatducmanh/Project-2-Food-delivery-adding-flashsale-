package vn.giaodoan.restaurant.menu;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.security.CurrentUser;

/**
 * Các đường danh mục món của chủ quán ({@code /restaurants/me/menu-categories/**}; vai trò {@code MERCHANT} do
 * {@code RoleInterceptor} kiểm; contracts/menu-api.md mục 1, đường 1 đến 5). {@code /order} là đoạn chữ nên luôn được
 * chọn trước {@code /{categoryId}}. {@code {categoryId}} nhận chuỗi rồi tự phân tích để mã sai định dạng cho
 * {@code 404 CATEGORY_NOT_FOUND}. Thân không bắt buộc ở tầng gắn dữ liệu để thân thiếu hẳn cho {@code 400} theo trường.
 */
@RestController
@RequestMapping("/restaurants/me/menu-categories")
public class MerchantMenuCategoryController {

    private final MerchantMenuCategoryService service;

    public MerchantMenuCategoryController(MerchantMenuCategoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<CategoryView> list(CurrentUser user) {
        return service.list(user);
    }

    @PostMapping
    public ResponseEntity<CategoryView> create(CurrentUser user,
            @RequestBody(required = false) CategoryNameRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(user, request));
    }

    @PutMapping("/order")
    public List<CategoryView> reorder(CurrentUser user, @RequestBody(required = false) CategoryOrderRequest request) {
        return service.reorder(user, request);
    }

    @PutMapping("/{categoryId}")
    public CategoryView rename(CurrentUser user, @PathVariable("categoryId") String categoryId,
            @RequestBody(required = false) CategoryNameRequest request) {
        return service.rename(user, categoryId, request);
    }

    @DeleteMapping("/{categoryId}")
    public ResponseEntity<Void> delete(CurrentUser user, @PathVariable("categoryId") String categoryId) {
        service.delete(user, categoryId);
        return ResponseEntity.noContent().build();
    }
}
