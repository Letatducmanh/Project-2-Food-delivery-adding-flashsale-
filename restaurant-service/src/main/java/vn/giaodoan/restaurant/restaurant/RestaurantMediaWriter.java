package vn.giaodoan.restaurant.restaurant;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.storage.RestaurantImageStorage;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;

/**
 * Phần ghi DB của logo, ảnh bìa và mô tả quán (tính năng 007, research.md D66, D73): mỗi hàm công khai một giao dịch hẹp. Thứ tự trong
 * giao dịch: (đặt ảnh) đăng ký xóa tệp mới nếu giao dịch không commit, TRƯỚC mọi thao tác DB → khóa dòng quán theo chủ
 * quán ({@code 404}) → {@code version} ({@code 409 STALE_VERSION}, trước trạng thái) → {@code PENDING}
 * ({@code 409 RESTAURANT_LOCKED}) → (xóa ảnh) ảnh chưa có thì trả hồ sơ hiện tại, không ghi, không xóa đệm (C2) → đặt
 * hoặc xóa khóa, {@code updated_at} mới, {@code saveAndFlush} ({@code version} tăng 1) → xóa đệm công khai sau commit →
 * đăng ký xóa tệp cũ sau commit → đọc lại và trả {@link RestaurantView}.
 *
 * <p>Lời gọi {@link PublicCacheInvalidator#invalidateAfterCommit(long)} nằm RIÊNG trong từng hàm (W18 {@link #setLogo},
 * W19 {@link #clearLogo}, W20 {@link #setCover}, W21 {@link #clearCover}, W22 {@link #setDescription}, W23
 * {@link #clearDescription}) để mỗi điểm kiểm đột biến được độc lập. Mô tả (contracts mục 5, bậc 7): giá trị đã chuẩn hóa
 * bằng giá trị đang lưu (kể cả cả hai {@code null}) thì trả hồ sơ hiện tại, không ghi, không xóa đệm. Không ghi sự kiện
 * outbox. Log không chứa khóa tệp hay nội dung mô tả.
 */
@Service
public class RestaurantMediaWriter {

    private static final Logger log = LoggerFactory.getLogger(RestaurantMediaWriter.class);

    private final RestaurantRepository restaurants;
    private final RestaurantViewMapper mapper;
    private final RestaurantImageStorage storage;
    private final PublicCacheInvalidator cacheInvalidator;

    public RestaurantMediaWriter(RestaurantRepository restaurants, RestaurantViewMapper mapper,
            RestaurantImageStorage storage, PublicCacheInvalidator cacheInvalidator) {
        this.restaurants = restaurants;
        this.mapper = mapper;
        this.storage = storage;
        this.cacheInvalidator = cacheInvalidator;
    }

    /** W18: đặt hoặc thay logo bằng tệp {@code newKey} đã ghi sẵn vào kho. */
    @Transactional
    public RestaurantView setLogo(long ownerId, long version, String newKey) {
        deleteUnlessCommitted(newKey);
        Restaurant restaurant = lockWritable(ownerId, version);
        String oldKey = restaurant.getLogoKey();
        restaurant.setLogoKey(newKey);
        save(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurant.getId());
        deleteAfterCommit(restaurant.getId(), oldKey);
        return reload(restaurant);
    }

    /** W19: xóa logo; chưa có logo thì trả hồ sơ hiện tại, không đổi gì. */
    @Transactional
    public RestaurantView clearLogo(long ownerId, long version) {
        Restaurant restaurant = lockWritable(ownerId, version);
        String oldKey = restaurant.getLogoKey();
        if (oldKey == null) {
            return mapper.toView(restaurant);
        }
        restaurant.setLogoKey(null);
        save(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurant.getId());
        deleteAfterCommit(restaurant.getId(), oldKey);
        return reload(restaurant);
    }

    /** W20: đặt hoặc thay ảnh bìa bằng tệp {@code newKey} đã ghi sẵn vào kho. */
    @Transactional
    public RestaurantView setCover(long ownerId, long version, String newKey) {
        deleteUnlessCommitted(newKey);
        Restaurant restaurant = lockWritable(ownerId, version);
        String oldKey = restaurant.getCoverKey();
        restaurant.setCoverKey(newKey);
        save(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurant.getId());
        deleteAfterCommit(restaurant.getId(), oldKey);
        return reload(restaurant);
    }

    /** W21: xóa ảnh bìa; chưa có ảnh bìa thì trả hồ sơ hiện tại, không đổi gì. */
    @Transactional
    public RestaurantView clearCover(long ownerId, long version) {
        Restaurant restaurant = lockWritable(ownerId, version);
        String oldKey = restaurant.getCoverKey();
        if (oldKey == null) {
            return mapper.toView(restaurant);
        }
        restaurant.setCoverKey(null);
        save(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurant.getId());
        deleteAfterCommit(restaurant.getId(), oldKey);
        return reload(restaurant);
    }

    /** W22: đặt hoặc sửa mô tả bằng {@code normalized} (đã chuẩn hóa D74, khác {@code null}); y hệt thì không đổi gì. */
    @Transactional
    public RestaurantView setDescription(long ownerId, long version, String normalized) {
        Restaurant restaurant = lockWritable(ownerId, version);
        if (Objects.equals(restaurant.getDescription(), normalized)) {
            return mapper.toView(restaurant);
        }
        restaurant.setDescription(normalized);
        save(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurant.getId());
        return reload(restaurant);
    }

    /** W23: xóa mô tả (lưu {@code NULL}); chưa có mô tả thì trả hồ sơ hiện tại, không đổi gì. */
    @Transactional
    public RestaurantView clearDescription(long ownerId, long version) {
        Restaurant restaurant = lockWritable(ownerId, version);
        if (restaurant.getDescription() == null) {
            return mapper.toView(restaurant);
        }
        restaurant.setDescription(null);
        save(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurant.getId());
        return reload(restaurant);
    }

    // ----- phần dùng chung (không xóa đệm ở đây) -----

    /** Khóa dòng quán của chủ quán rồi kiểm {@code version} và trạng thái {@code PENDING}, đúng thứ tự hợp đồng. */
    private Restaurant lockWritable(long ownerId, long version) {
        Restaurant restaurant = restaurants.findByOwnerIdForUpdate(ownerId).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
        if (restaurant.getVersion() == null || restaurant.getVersion().longValue() != version) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.STALE_VERSION,
                    "Dữ liệu đã thay đổi, vui lòng mở lại hồ sơ rồi thử lại");
        }
        if (restaurant.getApprovalStatus() == ApprovalStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_LOCKED,
                    "Hồ sơ đang chờ duyệt, không thể sửa");
        }
        return restaurant;
    }

    /** {@code updated_at} chắc chắn lớn hơn giá trị cũ rồi ghi ngay: {@code version} tăng đúng 1. */
    private void save(Restaurant restaurant) {
        restaurant.markUpdated(laterThan(restaurant.getUpdatedAt()));
        restaurants.saveAndFlush(restaurant);
    }

    private RestaurantView reload(Restaurant restaurant) {
        return mapper.toView(restaurants.findById(restaurant.getId()).orElseThrow());
    }

    /** Tệp mới đã nằm trong kho trước giao dịch: mọi kết thúc khác commit đều xóa nó. */
    private void deleteUnlessCommitted(String newKey) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    storage.delete(newKey);
                }
            }
        });
    }

    /**
     * Xóa tệp bị thay hoặc bị xóa SAU commit. Lỗi không được thoát ra: dữ liệu đã lưu; tệp cũ thành mồ côi (hạn chế đã
     * biết, như 005). Log chỉ ghi mã quán và tên lớp ngoại lệ, không ghi khóa.
     */
    private void deleteAfterCommit(long restaurantId, String oldKey) {
        if (oldKey == null) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    storage.delete(oldKey);
                } catch (RuntimeException e) {
                    log.warn("Không xóa được ảnh cũ của quán {} ({})", restaurantId, e.getClass().getSimpleName());
                }
            }
        });
    }

    /** Bây giờ (micro giây) nhưng chắc chắn LỚN HƠN {@code previous} (cùng cách với {@code MerchantRestaurantService}). */
    private static Instant laterThan(Instant previous) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return now.isAfter(previous) ? now : previous.plus(1, ChronoUnit.MICROS);
    }
}
