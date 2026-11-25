package vn.giaodoan.restaurant.document;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Quy tắc giấy hiện hành và bất biến (data-model.md mục 4; FR-014a, FR-014b) trên danh sách dòng giấy của một nhà
 * hàng. Logic thuần: không truy cập DB, không đổi trạng thái; trả ra các dòng cần chuyển {@code SUPERSEDED} để service
 * áp dụng. Việc khóa dòng nhà hàng (để bất biến đúng khi có nhiều yêu cầu đồng thời, D9) làm ở service gọi lớp này.
 */
public final class DocumentRules {

    /** Hai loại giấy bắt buộc để duyệt hồ sơ; {@code OTHER} không tính. */
    public static final List<DocumentType> REQUIRED_TYPES = List.of(DocumentType.BUSINESS_LICENSE,
            DocumentType.FOOD_SAFETY_CERTIFICATE);

    private final List<RestaurantDocument> documents;

    private DocumentRules(List<RestaurantDocument> documents) {
        this.documents = List.copyOf(documents);
    }

    public static DocumentRules of(List<RestaurantDocument> documents) {
        return new DocumentRules(documents);
    }

    /**
     * Giấy hiện hành của một loại: dòng {@code APPROVED} nếu có; không thì dòng {@code PENDING}/{@code REJECTED}
     * (dòng mới nhất nếu dữ liệu có nhiều); không thì rỗng (thiếu giấy). Dòng {@code SUPERSEDED} không bao giờ hiện hành.
     */
    public Optional<RestaurantDocument> currentOf(DocumentType type) {
        Optional<RestaurantDocument> approved = ofType(type).filter(d -> d.getStatus() == DocumentStatus.APPROVED)
                .findFirst();
        if (approved.isPresent()) {
            return approved;
        }
        return ofType(type).filter(DocumentRules::isOpen)
                .max(Comparator.comparing(RestaurantDocument::getUploadedAt));
    }

    /**
     * Kế hoạch khi chủ quán nộp giấy mới cho {@code type}: trả các dòng phải chuyển {@code SUPERSEDED} trước khi thêm
     * dòng {@code PENDING} mới.
     *
     * <ul>
     *   <li>Quán {@code PENDING}: {@code 409 RESTAURANT_LOCKED} (kiểm trước mọi điều khác).</li>
     *   <li>Quán {@code REJECTED}: giấy hiện hành {@code APPROVED} thì {@code 409 DOCUMENT_LOCKED}; còn lại thay giấy
     *       hiện hành {@code PENDING}/{@code REJECTED} (cũ thành {@code SUPERSEDED}).</li>
     *   <li>Quán {@code APPROVED}: mọi dòng {@code PENDING}/{@code REJECTED} cùng loại thành {@code SUPERSEDED}; dòng
     *       {@code APPROVED} giữ nguyên cho tới khi Admin duyệt giấy mới.</li>
     * </ul>
     */
    public List<RestaurantDocument> planUpload(ApprovalStatus restaurantStatus, DocumentType type) {
        return switch (restaurantStatus) {
            case PENDING -> throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_LOCKED,
                    "Hồ sơ đang chờ duyệt, không thể tải giấy tờ");
            case REJECTED -> {
                Optional<RestaurantDocument> current = currentOf(type);
                if (current.isPresent() && current.get().getStatus() == DocumentStatus.APPROVED) {
                    throw new ApiException(HttpStatus.CONFLICT, ErrorCode.DOCUMENT_LOCKED,
                            "Giấy tờ này đã được duyệt, không thể thay");
                }
                yield current.map(List::of).orElse(List.of());
            }
            case APPROVED -> ofType(type).filter(DocumentRules::isOpen).toList();
        };
    }

    /**
     * Khi Admin duyệt {@code approving} (dòng {@code PENDING}): các dòng {@code APPROVED} khác cùng loại phải chuyển
     * {@code SUPERSEDED} (FR-031).
     */
    public List<RestaurantDocument> planApproval(RestaurantDocument approving) {
        return ofType(approving.getDocType())
                .filter(d -> !isSameRow(d, approving) && d.getStatus() == DocumentStatus.APPROVED)
                .toList();
    }

    /** Loại giấy bắt buộc mà giấy hiện hành không phải {@code APPROVED} (kể cả thiếu giấy), theo thứ tự {@link #REQUIRED_TYPES}. */
    public List<DocumentType> missingOrNotApproved() {
        return REQUIRED_TYPES.stream()
                .filter(type -> currentOf(type).map(d -> d.getStatus() != DocumentStatus.APPROVED).orElse(true))
                .toList();
    }

    /** Loại giấy bắt buộc mà giấy hiện hành là {@code REJECTED} (chặn gửi lại hồ sơ), theo thứ tự {@link #REQUIRED_TYPES}. */
    public List<DocumentType> rejectedCurrent() {
        return REQUIRED_TYPES.stream()
                .filter(type -> currentOf(type).map(d -> d.getStatus() == DocumentStatus.REJECTED).orElse(false))
                .toList();
    }

    private java.util.stream.Stream<RestaurantDocument> ofType(DocumentType type) {
        return documents.stream().filter(d -> d.getDocType() == type);
    }

    /**
     * Cùng một dòng giấy: so theo {@code id} khi cả hai đã có id (đối tượng nạp lại hoặc bị tách khỏi phiên vẫn là cùng
     * dòng); chưa có id (chưa lưu) thì so theo tham chiếu.
     */
    private static boolean isSameRow(RestaurantDocument a, RestaurantDocument b) {
        if (a == b) {
            return true;
        }
        return a.getId() != null && a.getId().equals(b.getId());
    }

    private static boolean isOpen(RestaurantDocument document) {
        return document.getStatus() == DocumentStatus.PENDING || document.getStatus() == DocumentStatus.REJECTED;
    }
}
