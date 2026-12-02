package vn.giaodoan.restaurant.admin;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.giaodoan.restaurant.admin.PendingRestaurantItem.DocumentCounts;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.document.DocumentRules;
import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.document.DocumentStatusCount;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.DocumentView;
import vn.giaodoan.restaurant.document.PendingDocumentsRestaurant;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;
import vn.giaodoan.restaurant.outbox.RestaurantEventWriter;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.restaurant.RestaurantView;
import vn.giaodoan.restaurant.restaurant.RestaurantViewMapper;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;
import vn.giaodoan.restaurant.web.PageResponse;

/**
 * Các thao tác của Admin trên hàng chờ, giấy tờ và hồ sơ nhà hàng (US2). Mọi thao tác GHI mở một giao dịch và KHÓA dòng
 * {@code restaurants} TRƯỚC ({@code SELECT ... FOR UPDATE} qua {@link RestaurantRepository#findByIdForUpdate}), rồi mới
 * đọc giấy tờ và kiểm trạng thái (data-model.md mục 6, D9): nhờ đó hai Admin đồng thời được xếp hàng, người đến sau đọc
 * lại dữ liệu đã commit và nhận "đã được xử lý". Duyệt hoặc từ chối hồ sơ ghi sự kiện bằng {@link RestaurantEventWriter}
 * TRONG CÙNG giao dịch với việc đổi trạng thái. Không ghi nội dung lý do vào log.
 */
@Service
public class AdminReviewService {

    private final RestaurantRepository restaurants;
    private final RestaurantDocumentRepository documents;
    private final RestaurantViewMapper mapper;
    private final RestaurantEventWriter events;
    private final PublicCacheInvalidator cacheInvalidator;

    public AdminReviewService(RestaurantRepository restaurants, RestaurantDocumentRepository documents,
            RestaurantViewMapper mapper, RestaurantEventWriter events, PublicCacheInvalidator cacheInvalidator) {
        this.restaurants = restaurants;
        this.documents = documents;
        this.mapper = mapper;
        this.events = events;
        this.cacheInvalidator = cacheInvalidator;
    }

    private static Instant now() {
        // khớp độ chính xác micro giây của TIMESTAMPTZ để phản hồi, DB và sự kiện cùng một giá trị
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException restaurantNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND, "Không tìm thấy nhà hàng");
    }

    private Restaurant lockRestaurant(long restaurantId) {
        return restaurants.findByIdForUpdate(restaurantId).orElseThrow(AdminReviewService::restaurantNotFound);
    }

    // ----- đọc: hàng chờ và chi tiết -----

    /** Hàng chờ: chỉ hồ sơ {@code PENDING}, gửi sớm nhất trước; đếm giấy bằng MỘT truy vấn gộp cho cả trang. */
    @Transactional(readOnly = true)
    public PageResponse<PendingRestaurantItem> pending(int page, int size) {
        PageResponse.validate(page, size);
        Page<Restaurant> found = restaurants.findByApprovalStatusOrderByCreatedAtAscIdAsc(ApprovalStatus.PENDING,
                PageRequest.of(page, size));
        List<Long> ids = found.getContent().stream().map(Restaurant::getId).toList();
        Map<Long, Map<DocumentStatus, Long>> counts = new HashMap<>();
        if (!ids.isEmpty()) {
            for (DocumentStatusCount row : documents.countByRestaurantIdsAndStatus(ids, DocumentStatus.SUPERSEDED)) {
                counts.computeIfAbsent(row.restaurantId(), key -> new EnumMap<>(DocumentStatus.class))
                        .put(row.status(), row.count());
            }
        }
        List<PendingRestaurantItem> items = found.getContent().stream().map(restaurant -> {
            Map<DocumentStatus, Long> byStatus = counts.getOrDefault(restaurant.getId(), Map.of());
            return new PendingRestaurantItem(restaurant.getId(), restaurant.getName(), restaurant.getOwnerId(),
                    restaurant.getProvince(), restaurant.getCreatedAt().toString(),
                    new DocumentCounts(count(byStatus, DocumentStatus.PENDING), count(byStatus, DocumentStatus.APPROVED),
                            count(byStatus, DocumentStatus.REJECTED)));
        }).toList();
        return PageResponse.of(found, items);
    }

    private static int count(Map<DocumentStatus, Long> byStatus, DocumentStatus status) {
        return byStatus.getOrDefault(status, 0L).intValue();
    }

    /**
     * Quán {@code APPROVED} có giấy mới chờ xem (FR-032): một truy vấn trang (kèm đếm), một truy vấn nạp mọi giấy
     * {@code PENDING} của các quán trong trang. Chỉ đọc, không khóa.
     */
    @Transactional(readOnly = true)
    public PageResponse<PendingDocumentsItem> listRestaurantsWithPendingDocuments(int page, int size) {
        PageResponse.validate(page, size);
        Page<PendingDocumentsRestaurant> found = documents.findRestaurantsWithPendingDocuments(PageRequest.of(page, size));
        List<Long> ids = found.getContent().stream().map(PendingDocumentsRestaurant::id).toList();
        Map<Long, List<DocumentView>> pendingByRestaurant = new HashMap<>();
        if (!ids.isEmpty()) {
            for (RestaurantDocument document : documents.findByRestaurantIdInAndStatusOrderByUploadedAtAscIdAsc(ids,
                    DocumentStatus.PENDING)) {
                pendingByRestaurant.computeIfAbsent(document.getRestaurantId(), key -> new ArrayList<>())
                        .add(DocumentView.from(document));
            }
        }
        List<PendingDocumentsItem> items = found.getContent().stream()
                .map(row -> new PendingDocumentsItem(row.id(), row.name(), row.ownerId(),
                        row.oldestPendingAt().toString(), pendingByRestaurant.getOrDefault(row.id(), List.of())))
                .toList();
        return PageResponse.of(found, items);
    }

    /** Chi tiết hồ sơ ở mọi trạng thái (không có giấy {@code SUPERSEDED}). */
    @Transactional(readOnly = true)
    public RestaurantView detail(long restaurantId) {
        Restaurant restaurant = restaurants.findById(restaurantId).orElseThrow(AdminReviewService::restaurantNotFound);
        return mapper.toView(restaurant);
    }

    // ----- giấy tờ -----

    /**
     * Duyệt một giấy {@code PENDING} của hồ sơ {@code PENDING} hoặc {@code APPROVED}. Giấy {@code APPROVED} cũ cùng loại
     * chuyển sang {@code SUPERSEDED} và được flush TRƯỚC khi đặt giấy mới {@code APPROVED} (FR-031, FR-014b). Không ghi
     * sự kiện.
     */
    @Transactional
    public DocumentView approveDocument(long adminId, long restaurantId, long documentId) {
        Restaurant restaurant = lockRestaurant(restaurantId);
        RestaurantDocument document = processableDocument(restaurant, restaurantId, documentId);

        List<RestaurantDocument> sameType = documents.findByRestaurantIdAndDocType(restaurantId, document.getDocType());
        List<RestaurantDocument> superseded = DocumentRules.of(sameType).planApproval(document);
        superseded.forEach(old -> old.setStatus(DocumentStatus.SUPERSEDED));
        documents.saveAllAndFlush(superseded);

        document.setStatus(DocumentStatus.APPROVED);
        document.setReviewNote(null);
        document.setReviewedBy(adminId);
        document.setReviewedAt(now());
        return DocumentView.from(documents.saveAndFlush(document));
    }

    /** Từ chối một giấy {@code PENDING} kèm lý do; giấy {@code APPROVED} cũ (nếu có) giữ nguyên. Không ghi sự kiện. */
    @Transactional
    public DocumentView rejectDocument(long adminId, long restaurantId, long documentId, String reason) {
        Restaurant restaurant = lockRestaurant(restaurantId);
        RestaurantDocument document = processableDocument(restaurant, restaurantId, documentId);

        document.setStatus(DocumentStatus.REJECTED);
        document.setReviewNote(reason);
        document.setReviewedBy(adminId);
        document.setReviewedAt(now());
        return DocumentView.from(documents.saveAndFlush(document));
    }

    /**
     * Sau khi đã khóa dòng quán: giấy phải thuộc quán (404), quán {@code PENDING} hoặc {@code APPROVED} (409
     * {@code RESTAURANT_STATE_INVALID}), giấy phải còn {@code PENDING} (409 {@code ALREADY_PROCESSED}).
     */
    private RestaurantDocument processableDocument(Restaurant restaurant, long restaurantId, long documentId) {
        RestaurantDocument document = documents.findByIdAndRestaurantId(documentId, restaurantId).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.DOCUMENT_NOT_FOUND, "Không tìm thấy giấy tờ"));
        if (restaurant.getApprovalStatus() == ApprovalStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_STATE_INVALID,
                    "Hồ sơ đang bị từ chối, chờ chủ quán gửi lại");
        }
        if (document.getStatus() != DocumentStatus.PENDING) {
            throw alreadyProcessed();
        }
        return document;
    }

    // ----- hồ sơ -----

    /**
     * Duyệt hồ sơ {@code PENDING} khi cả hai loại giấy hiện hành đều {@code APPROVED} (không thì 409
     * {@code DOCUMENTS_NOT_APPROVED} kèm từng loại chưa đạt). Đặt {@code APPROVED}, người và thời điểm duyệt, xóa lý do
     * cũ, giữ {@code PAUSED}; ghi {@code RestaurantApproved} trong cùng giao dịch (lỗi ghi sự kiện thì rollback tất cả).
     */
    @Transactional
    public RestaurantView approveRestaurant(long adminId, long restaurantId) {
        Restaurant restaurant = lockRestaurant(restaurantId);
        requirePending(restaurant);

        List<DocumentType> notApproved = DocumentRules.of(documents.findByRestaurantId(restaurantId))
                .missingOrNotApproved();
        if (!notApproved.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.DOCUMENTS_NOT_APPROVED,
                    "Giấy tờ bắt buộc chưa được duyệt",
                    notApproved.stream().map(type -> new FieldError(type.name(), "Giấy tờ chưa đạt")).toList());
        }

        Instant reviewedAt = now();
        restaurant.setApprovalStatus(ApprovalStatus.APPROVED);
        restaurant.setReviewNote(null);
        restaurant.setReviewedBy(adminId);
        restaurant.setReviewedAt(reviewedAt);
        // operatingStatus giữ nguyên PAUSED: chủ quán tự bật nhận đơn sau khi được duyệt
        events.writeApproved(restaurant, reviewedAt);
        Restaurant saved = restaurants.saveAndFlush(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return mapper.toView(saved);
    }

    /**
     * Từ chối hồ sơ {@code PENDING} kèm lý do (không xét giấy). Ghi {@code RestaurantRejected} trong cùng giao dịch.
     */
    @Transactional
    public RestaurantView rejectRestaurant(long adminId, long restaurantId, String reason) {
        Restaurant restaurant = lockRestaurant(restaurantId);
        requirePending(restaurant);

        Instant reviewedAt = now();
        restaurant.setApprovalStatus(ApprovalStatus.REJECTED);
        restaurant.setReviewNote(reason);
        restaurant.setReviewedBy(adminId);
        restaurant.setReviewedAt(reviewedAt);
        events.writeRejected(restaurant, reason, reviewedAt);
        Restaurant saved = restaurants.saveAndFlush(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurantId);
        return mapper.toView(saved);
    }

    private static void requirePending(Restaurant restaurant) {
        if (restaurant.getApprovalStatus() != ApprovalStatus.PENDING) {
            throw alreadyProcessed();
        }
    }

    private static ApiException alreadyProcessed() {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.ALREADY_PROCESSED, "Đã được xử lý");
    }
}
