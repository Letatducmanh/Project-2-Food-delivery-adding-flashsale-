package vn.giaodoan.restaurant.support;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import vn.giaodoan.restaurant.document.DocumentStatus;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.RestaurantDocument;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;
import vn.giaodoan.restaurant.restaurant.ApprovalStatus;
import vn.giaodoan.restaurant.restaurant.OperatingStatus;
import vn.giaodoan.restaurant.restaurant.Restaurant;
import vn.giaodoan.restaurant.restaurant.RestaurantCuisine;
import vn.giaodoan.restaurant.restaurant.RestaurantCuisineRepository;
import vn.giaodoan.restaurant.restaurant.RestaurantRepository;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;

/**
 * Tạo trực tiếp bằng repository một nhà hàng ở trạng thái bất kỳ ({@code PENDING}, {@code APPROVED}, {@code REJECTED})
 * cùng hai loại giấy tờ ở trạng thái tùy chọn, mỗi giấy có tệp thật trong thư mục kho, để test các story sau không phải
 * đi qua đủ luồng nộp, duyệt, từ chối.
 *
 * <p>Mặc định: loại hình {@code [1]}; mỗi loại giấy có đúng một dòng, trạng thái theo trạng thái quán
 * ({@code PENDING} và {@code REJECTED}: giấy {@code PENDING}; {@code APPROVED}: giấy {@code APPROVED}); quán
 * {@code APPROVED} hoặc {@code REJECTED} có {@code reviewedBy = 1} và {@code reviewedAt}, quán {@code REJECTED} có lý do.
 * Quán {@code PENDING} và {@code REJECTED} luôn {@code PAUSED} (ràng buộc {@code ck_restaurants_open_only_approved}).
 * Mỗi loại giấy nhận danh sách trạng thái: dòng đầu cũ nhất; thêm dòng {@code SUPERSEDED} để dựng lịch sử.
 */
public final class RestaurantFixtures {

    private final RestaurantRepository restaurants;
    private final RestaurantCuisineRepository cuisines;
    private final RestaurantDocumentRepository documents;
    private final Path documentsDir;

    public RestaurantFixtures(RestaurantRepository restaurants, RestaurantCuisineRepository cuisines,
            RestaurantDocumentRepository documents, Path documentsDir) {
        this.restaurants = restaurants;
        this.cuisines = cuisines;
        this.documents = documents;
        this.documentsDir = documentsDir;
    }

    /** Bắt đầu dựng nhà hàng của chủ quán có mã {@code ownerId}. */
    public Builder restaurant(long ownerId) {
        return new Builder(ownerId);
    }

    /** Kết quả: nhà hàng đã lưu và các giấy tờ đã tạo (theo thứ tự tạo). */
    public record Created(Restaurant restaurant, List<RestaurantDocument> documents) {

        /** Giấy đầu tiên khớp loại và trạng thái, hoặc {@code null}. */
        public RestaurantDocument document(DocumentType type, DocumentStatus status) {
            return documents.stream().filter(d -> d.getDocType() == type && d.getStatus() == status).findFirst()
                    .orElse(null);
        }
    }

    public final class Builder {

        private final long ownerId;
        private String name;
        private ApprovalStatus approval = ApprovalStatus.PENDING;
        private OperatingStatus operating = OperatingStatus.PAUSED;
        private long deliveryFee;
        private Instant createdAt = Instant.now();
        private String reviewNote;
        private String description;
        private String logoKey;
        private String coverKey;
        private RestaurantImageStorage logoImageStore;
        private RestaurantImageStorage coverImageStore;
        private short[] cuisineIds = { 1 };
        private final Map<DocumentType, List<DocumentStatus>> documentStatuses = new EnumMap<>(DocumentType.class);

        private Builder(long ownerId) {
            this.ownerId = ownerId;
            this.name = "Quán thử " + ownerId;
        }

        public Builder name(String name) {
            this.name = name;
            return this;
        }

        public Builder approval(ApprovalStatus approval) {
            this.approval = approval;
            return this;
        }

        public Builder operating(OperatingStatus operating) {
            this.operating = operating;
            return this;
        }

        public Builder deliveryFee(long deliveryFee) {
            this.deliveryFee = deliveryFee;
            return this;
        }

        /** Thời điểm gửi hồ sơ lần đầu (để thử thứ tự hàng chờ). */
        public Builder createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        /** Lý do từ chối hồ sơ (chỉ có nghĩa khi {@code REJECTED}). */
        public Builder reviewNote(String reviewNote) {
            this.reviewNote = reviewNote;
            return this;
        }

        /** Mô tả quán (tính năng 007); mặc định {@code null}. Ghi thẳng, không chuẩn hóa. */
        public Builder description(String description) {
            this.description = description;
            return this;
        }

        /** Khóa tệp logo ghi thẳng vào cột {@code logo_url}, KHÔNG tạo tệp (tính năng 007). */
        public Builder logoKey(String logoKey) {
            this.logoKey = logoKey;
            return this;
        }

        /** Khóa tệp ảnh bìa ghi thẳng vào cột {@code cover_image_url}, KHÔNG tạo tệp (tính năng 007). */
        public Builder coverKey(String coverKey) {
            this.coverKey = coverKey;
            return this;
        }

        /**
         * Logo THẬT: ghi một JPEG nhỏ vào kho con {@code restaurants/} qua {@code storage} lúc {@link #create()} rồi đặt
         * khóa tệp trả về vào {@code logo_url} (tính năng 007).
         */
        public Builder logoImage(RestaurantImageStorage storage) {
            this.logoImageStore = storage;
            return this;
        }

        /** Ảnh bìa THẬT, như {@link #logoImage}. */
        public Builder coverImage(RestaurantImageStorage storage) {
            this.coverImageStore = storage;
            return this;
        }

        /** Mã loại hình theo thứ tự: mã đầu là loại chính ({@code position 1}), mã thứ hai là phụ. */
        public Builder cuisines(int... ids) {
            this.cuisineIds = new short[ids.length];
            for (int i = 0; i < ids.length; i++) {
                this.cuisineIds[i] = (short) ids[i];
            }
            return this;
        }

        /** Trạng thái các dòng giấy phép kinh doanh theo thứ tự tạo (cũ nhất trước). */
        public Builder license(DocumentStatus... statuses) {
            documentStatuses.put(DocumentType.BUSINESS_LICENSE, List.of(statuses));
            return this;
        }

        /** Trạng thái các dòng giấy chứng nhận ATTP theo thứ tự tạo (cũ nhất trước). */
        public Builder safetyCertificate(DocumentStatus... statuses) {
            documentStatuses.put(DocumentType.FOOD_SAFETY_CERTIFICATE, List.of(statuses));
            return this;
        }

        public Created create() {
            Restaurant restaurant = Restaurant.newPending(ownerId, name, "0901234567", "12 Nguyễn Trãi",
                    "Phường Bến Thành", "TP. Hồ Chí Minh", deliveryFee, createdAt);
            restaurant.setApprovalStatus(approval);
            restaurant.setOperatingStatus(approval == ApprovalStatus.APPROVED ? operating : OperatingStatus.PAUSED);
            if (approval != ApprovalStatus.PENDING) {
                restaurant.setReviewedBy(1L);
                restaurant.setReviewedAt(createdAt.plusSeconds(60));
            }
            if (approval == ApprovalStatus.REJECTED) {
                restaurant.setReviewNote(reviewNote != null ? reviewNote : "Hồ sơ chưa đạt yêu cầu");
            }
            restaurant.setDescription(description);
            restaurant.setLogoKey(logoImageStore != null ? storeSmallJpeg(logoImageStore) : logoKey);
            restaurant.setCoverKey(coverImageStore != null ? storeSmallJpeg(coverImageStore) : coverKey);
            Restaurant saved = restaurants.saveAndFlush(restaurant);

            List<RestaurantCuisine> links = new ArrayList<>();
            for (int i = 0; i < cuisineIds.length; i++) {
                links.add(new RestaurantCuisine(saved.getId(), cuisineIds[i], (short) (i + 1)));
            }
            cuisines.saveAllAndFlush(links);

            DocumentStatus defaultStatus = approval == ApprovalStatus.APPROVED ? DocumentStatus.APPROVED
                    : DocumentStatus.PENDING;
            List<RestaurantDocument> created = new ArrayList<>();
            for (DocumentType type : List.of(DocumentType.BUSINESS_LICENSE, DocumentType.FOOD_SAFETY_CERTIFICATE)) {
                List<DocumentStatus> statuses = documentStatuses.getOrDefault(type, List.of(defaultStatus));
                for (int i = 0; i < statuses.size(); i++) {
                    created.add(createDocument(saved.getId(), type, statuses.get(i), createdAt.plusSeconds(i)));
                }
            }
            return new Created(saved, created);
        }

        private String storeSmallJpeg(RestaurantImageStorage storage) {
            return storage.store(new ByteArrayInputStream(TestFiles.jpeg()), DetectedType.JPEG).key();
        }

        private RestaurantDocument createDocument(long restaurantId, DocumentType type, DocumentStatus status,
                Instant uploadedAt) {
            String key = UUID.randomUUID() + ".pdf";
            try {
                Files.write(documentsDir.resolve(key), TestFiles.pdf());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            RestaurantDocument document = RestaurantDocument.pending(restaurantId, type,
                    type == DocumentType.BUSINESS_LICENSE ? "gpkd.pdf" : "attp.pdf", key, "application/pdf",
                    TestFiles.pdf().length, uploadedAt);
            document.setStatus(status);
            if (status == DocumentStatus.APPROVED || status == DocumentStatus.REJECTED) {
                document.setReviewedBy(1L);
                document.setReviewedAt(uploadedAt.plusSeconds(30));
            }
            if (status == DocumentStatus.REJECTED) {
                document.setReviewNote("Giấy tờ không đạt");
            }
            return documents.saveAndFlush(document);
        }
    }
}
