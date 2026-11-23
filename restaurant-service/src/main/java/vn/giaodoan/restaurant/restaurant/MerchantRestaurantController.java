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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.document.DocumentDownloadService;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.DocumentUploadService;
import vn.giaodoan.restaurant.document.DocumentView;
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
    private final DocumentUploadService uploads;

    public MerchantRestaurantController(MerchantRestaurantService service, DocumentDownloadService downloads,
            DocumentUploadService uploads) {
        this.service = service;
        this.downloads = downloads;
        this.uploads = uploads;
    }

    /** Sửa thông tin và loại hình (mục 4): {@code 200} + {@link RestaurantView} với {@code version} mới. */
    @PutMapping
    public RestaurantView update(CurrentUser user, @RequestBody UpdateRestaurantRequest request) {
        return service.update(user, request);
    }

    /**
     * Bật hoặc tạm ngưng nhận đơn (mục 8): {@code 200} + {@link RestaurantView}. Không khai báo {@code consumes} và thân
     * không bắt buộc ở tầng gắn dữ liệu: thân thiếu hẳn hoặc rỗng cho {@code 400 VALIDATION_ERROR} (không phải 415), thân
     * hỏng cũng 400; {@code status} được kiểm chặt trong {@link OperatingStatusRequest}. {@code version} thừa bị bỏ qua.
     */
    @PutMapping("/operating-status")
    public RestaurantView operatingStatus(CurrentUser user,
            @RequestBody(required = false) OperatingStatusRequest request) {
        return service.setOperatingStatus(user, request);
    }

    /**
     * Gửi lại hồ sơ bị từ chối (mục 5): {@code 200} + {@link RestaurantView}. Không khai báo {@code consumes}: thân thiếu
     * hẳn hoặc không phải JSON do bộ chuyển đổi báo (400 thân thiếu, 415 sai kiểu nội dung) cùng định dạng lỗi chung.
     */
    @PostMapping("/resubmit")
    public RestaurantView resubmit(CurrentUser user, @RequestBody ResubmitRequest request) {
        return service.resubmit(user, request);
    }

    /**
     * Nộp giấy tờ (mục 6): {@code 201} + {@link DocumentView}. {@code docType} chỉ nhận đúng {@code BUSINESS_LICENSE} hoặc
     * {@code FOOD_SAFETY_CERTIFICATE} (viết hoa như vậy), loại khác {@code 400 VALIDATION_ERROR} tại {@code docType}.
     */
    @PostMapping(value = "/documents/{docType}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentView> upload(CurrentUser user, @PathVariable("docType") String docType,
            @RequestParam(name = "file", required = false) MultipartFile file) {
        return ResponseEntity.status(HttpStatus.CREATED).body(uploads.upload(user, requiredDocType(docType), file));
    }

    private static DocumentType requiredDocType(String raw) {
        if ("BUSINESS_LICENSE".equals(raw)) {
            return DocumentType.BUSINESS_LICENSE;
        }
        if ("FOOD_SAFETY_CERTIFICATE".equals(raw)) {
            return DocumentType.FOOD_SAFETY_CERTIFICATE;
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                List.of(new FieldError("docType", "Loại giấy tờ phải là BUSINESS_LICENSE hoặc FOOD_SAFETY_CERTIFICATE")));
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
