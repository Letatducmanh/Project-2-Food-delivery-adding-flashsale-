package vn.giaodoan.restaurant.document;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.storage.DocumentStorage;
import vn.giaodoan.restaurant.storage.StoredFile;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Phần ghi DB của việc nộp giấy tờ, trong MỘT giao dịch hẹp (research.md D2, D9). Là bean riêng để {@code @Transactional}
 * có hiệu lực: {@link DocumentUploadService#upload} kiểm tra và ghi tệp NGOÀI giao dịch rồi mới gọi bean này.
 *
 * <p>Việc dọn tệp khi rollback được đăng ký ở bên trong giao dịch này, TRƯỚC mọi thao tác DB: bất kỳ lỗi nào trong giao
 * dịch (kể cả {@code 409} do quán bị khóa hay giấy bị khóa ở đúng lúc khóa dòng) kết thúc bằng việc xóa tệp MỚI của lần
 * nộp này. Tệp của giấy bị thay KHÔNG BAO GIỜ bị xóa (chỉ khóa {@code key} của tệp vừa ghi được đăng ký xóa).
 *
 * <p>Thứ tự khóa (D9): khóa dòng {@code restaurants} theo chủ quán trước ({@code SELECT ... FOR UPDATE}), rồi mới đọc
 * giấy tờ và kiểm trạng thái. V1 không có chỉ mục duy nhất trên {@code restaurant_documents} nên bất biến FR-014b của hai
 * lần nộp đồng thời chỉ được giữ nhờ khóa dòng này. Không ghi sự kiện.
 */
@Component
public class DocumentUploadWriter {

    private final RestaurantRepository restaurants;
    private final RestaurantDocumentRepository documents;
    private final DocumentStorage storage;

    public DocumentUploadWriter(RestaurantRepository restaurants, RestaurantDocumentRepository documents,
            DocumentStorage storage) {
        this.restaurants = restaurants;
        this.documents = documents;
        this.storage = storage;
    }

    /**
     * Ghi giấy mới {@code PENDING} cho {@code type} của quán thuộc {@code ownerId}: khóa dòng quán; quán {@code PENDING}
     * thì {@code 409 RESTAURANT_LOCKED}; quán {@code REJECTED}: giấy hiện hành {@code APPROVED} thì
     * {@code 409 DOCUMENT_LOCKED}, còn lại các dòng {@code PENDING}/{@code REJECTED} cũ chuyển {@code SUPERSEDED} (flush)
     * rồi thêm dòng mới. Quán {@code APPROVED}: tạm {@code 409 RESTAURANT_STATE_INVALID} tới khi làm T078.
     */
    @Transactional
    public DocumentView write(long ownerId, DocumentType type, String originalName, StoredFile file) {
        // Đăng ký trước mọi thao tác DB: dù lỗi ở đâu trong giao dịch, rollback sẽ xóa đúng tệp mới này.
        String newKey = file.key();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(newKey);
                }
            }
        });

        Restaurant restaurant = restaurants.findByOwnerIdForUpdate(ownerId).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
        requireUploadAllowed(restaurant.getApprovalStatus());
        long restaurantId = restaurant.getId();

        List<RestaurantDocument> superseded = DocumentRules.of(documents.findByRestaurantIdAndDocType(restaurantId, type))
                .planUpload(restaurant.getApprovalStatus(), type);
        superseded.forEach(old -> old.setStatus(DocumentStatus.SUPERSEDED));
        documents.saveAllAndFlush(superseded);

        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        RestaurantDocument created = documents.saveAndFlush(RestaurantDocument.pending(restaurantId, type, originalName,
                file.key(), file.contentType(), (int) file.sizeBytes(), now));
        return DocumentView.from(created);
    }

    /**
     * Nhánh tạm của T068: quán {@code APPROVED} chưa được hỗ trợ ở đây, trả {@code 409 RESTAURANT_STATE_INVALID} (T078
     * thay bằng nhánh thật).
     */
    static void requireUploadAllowed(ApprovalStatus status) {
        if (status == ApprovalStatus.APPROVED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_STATE_INVALID,
                    "Quán đã duyệt chưa hỗ trợ nộp giấy tờ ở bước này");
        }
    }
}
