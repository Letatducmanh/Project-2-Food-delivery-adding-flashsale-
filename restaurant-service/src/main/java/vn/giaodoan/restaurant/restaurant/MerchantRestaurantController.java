package vn.giaodoan.restaurant.restaurant;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.giaodoan.restaurant.document.DocumentDownloadService;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Các đường của chủ quán trên hồ sơ của chính mình ({@code /restaurants/me/**}; vai trò {@code MERCHANT} do
 * {@code RoleInterceptor} kiểm). Quán luôn suy ra từ {@link CurrentUser#userId()} (owner_id), không nhận mã quán từ
 * người gọi.
 */
@RestController
@RequestMapping("/restaurants/me")
public class MerchantRestaurantController {

    private final MerchantRestaurantService service;
    private final DocumentDownloadService downloads;

    public MerchantRestaurantController(MerchantRestaurantService service, DocumentDownloadService downloads) {
        this.service = service;
        this.downloads = downloads;
    }

    /** Nộp hồ sơ lần đầu: {@code 201} + {@link RestaurantView}. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<RestaurantView> submit(CurrentUser user, @ModelAttribute SubmitRestaurantForm form,
            BindingResult binding) {
        if (binding.hasErrors()) {
            throw bindingFailure(binding);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(service.submit(user, form));
    }

    /** Xem hồ sơ của tôi: {@code 200} + {@link RestaurantView}, chưa nộp thì {@code 404 RESTAURANT_NOT_FOUND}. */
    @GetMapping
    public RestaurantView mine(CurrentUser user) {
        return service.getMine(user);
    }

    /** Tải tệp giấy tờ của tôi (stream, luồng đọc luôn được đóng). */
    @GetMapping("/documents/{documentId}/file")
    public void download(CurrentUser user, @PathVariable long documentId, HttpServletResponse response)
            throws IOException {
        downloads.send(downloads.openForOwner(user.userId(), documentId), response);
    }

    /**
     * Đổi lỗi gắn dữ liệu (sai kiểu: ví dụ {@code deliveryFee=abc}, số vượt 64 bit, {@code cuisineIds=abc}) thành
     * {@code 400 VALIDATION_ERROR} theo trường. Không đưa giá trị người gọi gửi hay thông điệp kỹ thuật ra ngoài.
     */
    private static ApiException bindingFailure(BindingResult binding) {
        Map<String, FieldError> byField = new LinkedHashMap<>();
        for (org.springframework.validation.FieldError error : binding.getFieldErrors()) {
            String field = error.getField();
            int bracket = field.indexOf('[');
            String name = bracket < 0 ? field : field.substring(0, bracket);
            byField.putIfAbsent(name, new FieldError(name, "Giá trị không hợp lệ"));
        }
        return new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.copyOf(byField.values()));
    }
}
