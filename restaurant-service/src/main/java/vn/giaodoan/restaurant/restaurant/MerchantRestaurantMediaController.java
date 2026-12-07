package vn.giaodoan.restaurant.restaurant;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartRequest;
import vn.giaodoan.restaurant.security.CurrentUser;

/**
 * Logo và ảnh bìa của chủ quán (tính năng 007, D63, D64; contracts/merchant-media-api.md mục 0 đến 4): M1
 * {@code PUT /restaurants/me/logo}, M2 {@code DELETE /restaurants/me/logo?version=N}, M3 {@code GET /restaurants/me/logo},
 * M4 đến M6 tương tự cho {@code /cover}; M7 {@code PUT /restaurants/me/description} (mục 5). Quán luôn suy ra từ {@link CurrentUser#userId()}, không nhận mã quán. Đường nằm
 * dưới {@code /restaurants/me/**} nên vai trò {@code MERCHANT} do {@code RoleInterceptor} kiểm sẵn. {@code HEAD} đi cùng
 * {@code GET}; phương thức khác {@code 405}.
 */
@RestController
@RequestMapping("/restaurants/me")
public class MerchantRestaurantMediaController {

    private final MerchantRestaurantMediaService service;

    public MerchantRestaurantMediaController(MerchantRestaurantMediaService service) {
        this.service = service;
    }

    /** M1: đặt hoặc thay logo. Không phải multipart thì {@code 415}. */
    @PutMapping(value = "/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RestaurantView setLogo(CurrentUser user, @ModelAttribute RestaurantImageForm form,
            MultipartRequest multipart) {
        return service.setImage(user.userId(), ImageSlot.LOGO, form, imageParts(multipart));
    }

    /** M4: đặt hoặc thay ảnh bìa. */
    @PutMapping(value = "/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RestaurantView setCover(CurrentUser user, @ModelAttribute RestaurantImageForm form,
            MultipartRequest multipart) {
        return service.setImage(user.userId(), ImageSlot.COVER, form, imageParts(multipart));
    }

    /** M2: xóa logo; {@code version} ở tham số truy vấn (thiếu, sai hoặc gửi lặp: {@code 400}). */
    @DeleteMapping("/logo")
    public RestaurantView clearLogo(CurrentUser user, HttpServletRequest request) {
        return service.clearImage(user.userId(), ImageSlot.LOGO, request.getParameterValues("version"));
    }

    /** M5: xóa ảnh bìa. */
    @DeleteMapping("/cover")
    public RestaurantView clearCover(CurrentUser user, HttpServletRequest request) {
        return service.clearImage(user.userId(), ImageSlot.COVER, request.getParameterValues("version"));
    }

    /**
     * M7: đặt, sửa hoặc xóa mô tả. Như {@code PUT /restaurants/me/operating-status}: không khai báo {@code consumes}, thân
     * không bắt buộc ở tầng gắn dữ liệu, nên thân thiếu, rỗng hay hỏng đều {@code 400} (không phải {@code 415}).
     * {@code GET} và phương thức khác trên đường này {@code 405}.
     */
    @PutMapping("/description")
    public RestaurantView setDescription(CurrentUser user,
            @RequestBody(required = false) RestaurantDescriptionRequest request) {
        return service.setDescription(user.userId(), request);
    }

    /** M3: xem logo của mình. */
    @GetMapping("/logo")
    public ResponseEntity<InputStreamResource> logo(CurrentUser user,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        return service.viewImage(user.userId(), ImageSlot.LOGO, ifNoneMatch);
    }

    /** M6: xem ảnh bìa của mình. */
    @GetMapping("/cover")
    public ResponseEntity<InputStreamResource> cover(CurrentUser user,
            @RequestHeader(name = "If-None-Match", required = false) String ifNoneMatch) {
        return service.viewImage(user.userId(), ImageSlot.COVER, ifNoneMatch);
    }

    /**
     * Số phần tệp tên {@code image}. Việc đo #1 (T041): khi có hai phần {@code image}, Spring gắn một phần vào
     * {@link RestaurantImageForm#image()} và bỏ phần còn lại, không báo lỗi; nên phải đếm ở đây để trả {@code 400} (C3).
     */
    private static int imageParts(MultipartRequest multipart) {
        return multipart.getFiles("image").size();
    }
}
