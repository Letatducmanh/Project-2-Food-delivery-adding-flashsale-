package vn.giaodoan.restaurant.restaurant;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.config.DocumentProperties;
import vn.giaodoan.restaurant.cuisine.CuisineType;
import vn.giaodoan.restaurant.cuisine.CuisineTypeRepository;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.restaurant.RestaurantSubmitWriter.Created;
import vn.giaodoan.restaurant.restaurant.RestaurantSubmitWriter.NewDocument;
import vn.giaodoan.restaurant.restaurant.RestaurantSubmitWriter.NewRestaurant;
import vn.giaodoan.restaurant.security.CurrentUser;
import vn.giaodoan.restaurant.storage.DetectedType;
import vn.giaodoan.restaurant.storage.DocumentStorage;
import vn.giaodoan.restaurant.storage.FileTypeDetector;
import vn.giaodoan.restaurant.storage.StoredFile;
import vn.giaodoan.restaurant.web.ApiException;
import vn.giaodoan.restaurant.web.ErrorCode;
import vn.giaodoan.restaurant.web.FieldError;

/**
 * Các thao tác của chủ quán trên hồ sơ nhà hàng của chính mình (quán suy ra từ {@code X-User-Id}, không nhận mã quán
 * từ người gọi). Phần nộp hồ sơ ({@link #submit}) theo research.md D2: kiểm tra và ghi tệp NGOÀI giao dịch DB (hàm này
 * không gắn {@code @Transactional}), phần ghi DB ở bean riêng {@link RestaurantSubmitWriter} trong một giao dịch hẹp.
 */
@Service
public class MerchantRestaurantService {

    private static final Logger log = LoggerFactory.getLogger(MerchantRestaurantService.class);

    static final String LICENSE_FIELD = "businessLicense";
    static final String CERTIFICATE_FIELD = "foodSafetyCertificate";
    private static final long MAX_DELIVERY_FEE = 1_000_000L;

    private final RestaurantRepository restaurants;
    private final CuisineTypeRepository cuisineTypes;
    private final FileTypeDetector detector;
    private final DocumentStorage storage;
    private final DocumentProperties documentProperties;
    private final RestaurantSubmitWriter writer;
    private final RestaurantViewMapper mapper;

    public MerchantRestaurantService(RestaurantRepository restaurants, CuisineTypeRepository cuisineTypes,
            FileTypeDetector detector, DocumentStorage storage, DocumentProperties documentProperties,
            RestaurantSubmitWriter writer, RestaurantViewMapper mapper) {
        this.restaurants = restaurants;
        this.cuisineTypes = cuisineTypes;
        this.detector = detector;
        this.storage = storage;
        this.documentProperties = documentProperties;
        this.writer = writer;
        this.mapper = mapper;
    }

    // ----- xem hồ sơ của tôi -----

    /** Hồ sơ của chủ quán; chưa nộp thì {@code 404 RESTAURANT_NOT_FOUND}. */
    @Transactional(readOnly = true)
    public RestaurantView getMine(CurrentUser user) {
        Restaurant restaurant = restaurants.findByOwnerId(user.userId()).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
        return mapper.toView(restaurant);
    }

    // ----- nộp hồ sơ lần đầu -----

    /** Dữ liệu chữ đã kiểm tra và chuẩn hóa, cùng các loại hình đã tra trong DB. */
    private record Validated(NewRestaurant data, Map<Short, CuisineType> cuisineTypes) {
    }

    /**
     * Nộp hồ sơ lần đầu. Thứ tự kiểm (contracts/restaurant-api.md mục 2): trường chữ, {@code cuisineIds} và sự có mặt
     * của tệp (400) → kích thước từng tệp (413) → loại từng tệp theo nội dung (400) → đã có nhà hàng (409) → ghi tệp →
     * giao dịch DB. Mọi kiểm tra xong trước khi ghi bất kỳ tệp nào. Lỗi ở bất kỳ bước nào sau khi ghi tệp đều xóa các
     * tệp của lần nộp này; hàm này KHÔNG gắn {@code @Transactional}.
     */
    public RestaurantView submit(CurrentUser user, SubmitRestaurantForm form) {
        Validated validated = validateFields(form);
        checkSizes(form);
        DetectedType licenseType = detectType(form.businessLicense());
        DetectedType certificateType = detectType(form.foodSafetyCertificate());
        throwIfFieldErrors(collectTypeErrors(form, licenseType, certificateType));

        if (restaurants.findByOwnerId(user.userId()).isPresent()) {
            throw alreadyExists();
        }

        List<StoredFile> stored = new ArrayList<>();
        try {
            stored.add(store(form.businessLicense(), licenseType));
            stored.add(store(form.foodSafetyCertificate(), certificateType));
            Created created = writer.write(user.userId(), validated.data(), List.of(
                    new NewDocument(DocumentType.BUSINESS_LICENSE,
                            storage.sanitizeFileName(form.businessLicense().getOriginalFilename()), stored.get(0)),
                    new NewDocument(DocumentType.FOOD_SAFETY_CERTIFICATE,
                            storage.sanitizeFileName(form.foodSafetyCertificate().getOriginalFilename()),
                            stored.get(1))));
            return mapper.toView(created.restaurant(), created.cuisines(), validated.cuisineTypes(),
                    created.documents());
        } catch (DataIntegrityViolationException e) {
            deleteAll(stored);
            if (violatesOwnerUniqueness(e)) {
                throw alreadyExists();
            }
            throw e;
        } catch (RuntimeException e) {
            deleteAll(stored);
            throw e;
        }
    }

    private StoredFile store(MultipartFile file, DetectedType type) {
        try (InputStream in = file.getInputStream()) {
            return storage.store(in, type);
        } catch (IOException e) {
            log.error("Không đọc được tệp tải lên ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
    }

    private void deleteAll(List<StoredFile> stored) {
        for (StoredFile file : stored) {
            try {
                storage.delete(file.key());
            } catch (RuntimeException e) {
                log.error("Không dọn được tệp của lần nộp lỗi ({})", e.getClass().getSimpleName());
            }
        }
    }

    private static ApiException alreadyExists() {
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_ALREADY_EXISTS,
                "Tài khoản đã có nhà hàng");
    }

    /** Vi phạm đúng ràng buộc duy nhất của chủ quán (không nhầm với ràng buộc khác của DB). */
    private static boolean violatesOwnerUniqueness(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.contains("uq_restaurants_owner")) {
                return true;
            }
        }
        return false;
    }

    // ----- kiểm trường chữ và loại hình (400) -----

    private Validated validateFields(SubmitRestaurantForm form) {
        List<FieldError> errors = new ArrayList<>();

        String name = InputNormalizer.text(form.name());
        requireText(errors, "name", name, 150, "Tên quán");
        String street = InputNormalizer.text(form.street());
        requireText(errors, "street", street, 255, "Số nhà, đường");
        String ward = InputNormalizer.text(form.ward());
        requireText(errors, "ward", ward, 100, "Phường/xã");
        String province = InputNormalizer.text(form.province());
        requireText(errors, "province", province, 100, "Tỉnh/thành");

        Optional<String> phone = InputNormalizer.phone(form.phone());
        if (phone.isEmpty()) {
            errors.add(new FieldError("phone", "Số điện thoại phải gồm 10 chữ số, bắt đầu bằng 0"));
        }

        long deliveryFee = 0;
        if (form.deliveryFee() != null) {
            deliveryFee = form.deliveryFee();
            if (deliveryFee < 0 || deliveryFee > MAX_DELIVERY_FEE) {
                errors.add(new FieldError("deliveryFee", "Phí giao phải là số nguyên từ 0 đến 1000000"));
            }
        }

        List<Short> cuisineIds = form.cuisineIds() == null ? List.of() : form.cuisineIds();
        Map<Short, CuisineType> types = Map.of();
        if (cuisineIds.isEmpty() || cuisineIds.size() > 2 || cuisineIds.contains(null)) {
            errors.add(new FieldError("cuisineIds", "Chọn 1 hoặc 2 loại hình"));
        } else if (new HashSet<>(cuisineIds).size() != cuisineIds.size()) {
            errors.add(new FieldError("cuisineIds", "Loại hình không được trùng nhau"));
        } else {
            types = cuisineTypes.findAllByIdInAndActiveTrue(cuisineIds).stream()
                    .collect(Collectors.toMap(CuisineType::getId, Function.identity()));
            if (types.size() != cuisineIds.size()) {
                errors.add(new FieldError("cuisineIds", "Loại hình không tồn tại hoặc không còn hoạt động"));
            }
        }

        requireFilePresent(errors, form.businessLicense(), LICENSE_FIELD, "giấy phép kinh doanh");
        requireFilePresent(errors, form.foodSafetyCertificate(), CERTIFICATE_FIELD,
                "giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm");

        throwIfFieldErrors(errors);
        return new Validated(new NewRestaurant(name, phone.orElseThrow(), street, ward, province, deliveryFee,
                List.copyOf(cuisineIds)), new LinkedHashMap<>(types));
    }

    private static void requireText(List<FieldError> errors, String field, String value, int max, String label) {
        if (value.isEmpty()) {
            errors.add(new FieldError(field, label + " không được để trống"));
        } else if (value.codePointCount(0, value.length()) > max) {
            errors.add(new FieldError(field, label + " tối đa " + max + " ký tự"));
        }
    }

    private static void requireFilePresent(List<FieldError> errors, MultipartFile file, String field, String label) {
        if (file == null) {
            errors.add(new FieldError(field, "Thiếu tệp " + label));
        }
    }

    // ----- kích thước tệp (413) và loại tệp (400) -----

    private void checkSizes(SubmitRestaurantForm form) {
        long max = documentProperties.maxFileBytes();
        List<FieldError> tooLarge = new ArrayList<>();
        if (form.businessLicense().getSize() > max) {
            tooLarge.add(new FieldError(LICENSE_FIELD, "Tệp vượt quá " + describeLimit(max)));
        }
        if (form.foodSafetyCertificate().getSize() > max) {
            tooLarge.add(new FieldError(CERTIFICATE_FIELD, "Tệp vượt quá " + describeLimit(max)));
        }
        if (!tooLarge.isEmpty()) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, ErrorCode.PAYLOAD_TOO_LARGE,
                    "Tệp tải lên quá lớn", tooLarge);
        }
    }

    private static String describeLimit(long bytes) {
        long mib = 1024L * 1024L;
        return bytes % mib == 0 ? (bytes / mib) + " MiB" : bytes + " byte";
    }

    /** Loại theo nội dung thật; {@code null} nếu tệp rỗng, không nhận diện được hoặc khai báo mâu thuẫn. */
    private DetectedType detectType(MultipartFile file) {
        if (file.isEmpty()) {
            return null;
        }
        try (InputStream in = file.getInputStream()) {
            return detector.detect(in, file.getContentType()).orElse(null);
        } catch (IOException | UncheckedIOException e) {
            log.error("Không đọc được tệp tải lên ({})", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                    "Đã xảy ra lỗi, vui lòng thử lại sau");
        }
    }

    private List<FieldError> collectTypeErrors(SubmitRestaurantForm form, DetectedType licenseType,
            DetectedType certificateType) {
        List<FieldError> errors = new ArrayList<>();
        addTypeError(errors, LICENSE_FIELD, form.businessLicense(), licenseType);
        addTypeError(errors, CERTIFICATE_FIELD, form.foodSafetyCertificate(), certificateType);
        return errors;
    }

    private static void addTypeError(List<FieldError> errors, String field, MultipartFile file, DetectedType type) {
        if (file.isEmpty()) {
            errors.add(new FieldError(field, "Tệp không được rỗng"));
        } else if (type == null) {
            errors.add(new FieldError(field, "Tệp phải là PDF, JPEG hoặc PNG"));
        }
    }

    private static void throwIfFieldErrors(List<FieldError> errors) {
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ", errors);
        }
    }
}
