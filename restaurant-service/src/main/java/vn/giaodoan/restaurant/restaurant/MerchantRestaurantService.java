package vn.giaodoan.restaurant.restaurant;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import vn.giaodoan.restaurant.cache.PublicCacheInvalidator;
import vn.giaodoan.restaurant.config.DocumentProperties;
import vn.giaodoan.restaurant.cuisine.CuisineType;
import vn.giaodoan.restaurant.cuisine.CuisineTypeRepository;
import tools.jackson.databind.JsonNode;
import vn.giaodoan.restaurant.document.DocumentRules;
import vn.giaodoan.restaurant.document.DocumentType;
import vn.giaodoan.restaurant.document.RestaurantDocumentRepository;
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
    private final RestaurantCuisineRepository restaurantCuisines;
    private final RestaurantDocumentRepository documents;
    private final PublicCacheInvalidator cacheInvalidator;

    public MerchantRestaurantService(RestaurantRepository restaurants, CuisineTypeRepository cuisineTypes,
            FileTypeDetector detector, DocumentStorage storage, DocumentProperties documentProperties,
            RestaurantSubmitWriter writer, RestaurantViewMapper mapper, RestaurantCuisineRepository restaurantCuisines,
            RestaurantDocumentRepository documents, PublicCacheInvalidator cacheInvalidator) {
        this.cacheInvalidator = cacheInvalidator;
        this.restaurants = restaurants;
        this.restaurantCuisines = restaurantCuisines;
        this.documents = documents;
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

    // ----- sửa thông tin và loại hình -----

    /** Dữ liệu sửa đã kiểm tra và chuẩn hóa; {@code deliveryFee} là {@code null} khi người gọi không gửi (giữ nguyên). */
    private record ValidatedUpdate(long version, String name, String phone, String street, String ward,
            String province, Long deliveryFee, List<Short> cuisineIds) {
    }

    /**
     * Sửa thông tin và loại hình (contracts/restaurant-api.md mục 4; FR-017, FR-022, FR-025, FR-042). Thứ tự: kiểm dữ
     * liệu (400, không ghi DB) → KHÓA dòng quán theo chủ quán ({@code SELECT ... FOR UPDATE}; chưa có quán thì 404)
     * → {@code version} khác giá trị đang lưu thì {@code 409 STALE_VERSION} (TRƯỚC trạng thái) → quán {@code PENDING} thì
     * {@code 409 RESTAURANT_LOCKED} → ghi. Quán {@code REJECTED} hoặc {@code APPROVED} cùng một nhánh; không đổi trạng
     * thái duyệt hay nhận đơn, không ghi sự kiện.
     *
     * <p>{@code version} LUÔN tăng đúng 1 khi sửa được chấp nhận, kể cả khi chỉ {@code cuisineIds} đổi: {@code updated_at}
     * được đặt tường minh bằng một thời điểm lớn hơn giá trị đang lưu nên thực thể luôn "đã đổi" và Hibernate tăng
     * {@code @Version}, không dựa vào việc cột nào khác đổi. Thứ tự ghi (data-model.md mục 5, T066): đặt xong mọi thay đổi
     * của {@code Restaurant} rồi {@code saveAndFlush}, SAU ĐÓ mới {@code deleteByRestaurantId} (xóa hàng loạt, flush, bỏ
     * thực thể đã nạp), rồi thêm lại các dòng loại hình theo thứ tự mới và flush. Phản hồi dựng từ dữ liệu ĐỌC LẠI sau
     * khi ghi nên {@code version} mới có trong phản hồi.
     */
    @Transactional
    public RestaurantView update(CurrentUser user, UpdateRestaurantRequest request) {
        ValidatedUpdate input = validateUpdate(request);

        Restaurant restaurant = lockMine(user);
        requireCurrentVersion(restaurant, input.version());
        if (restaurant.getApprovalStatus() == ApprovalStatus.PENDING) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_LOCKED,
                    "Hồ sơ đang chờ duyệt, không thể sửa");
        }

        restaurant.setName(input.name());
        restaurant.setPhone(input.phone());
        restaurant.setStreet(input.street());
        restaurant.setWard(input.ward());
        restaurant.setProvince(input.province());
        if (input.deliveryFee() != null) {
            restaurant.setDeliveryFee(input.deliveryFee());
        }
        restaurant.markUpdated(laterThan(restaurant.getUpdatedAt()));
        restaurants.saveAndFlush(restaurant);

        long restaurantId = restaurant.getId();
        restaurantCuisines.deleteByRestaurantId(restaurantId);
        List<RestaurantCuisine> links = new ArrayList<>();
        for (int i = 0; i < input.cuisineIds().size(); i++) {
            links.add(new RestaurantCuisine(restaurantId, input.cuisineIds().get(i), (short) (i + 1)));
        }
        restaurantCuisines.saveAllAndFlush(links);
        cacheInvalidator.invalidateAfterCommit(restaurantId);

        Restaurant reread = restaurants.findById(restaurantId).orElseThrow();
        return mapper.toView(reread);
    }

    private ValidatedUpdate validateUpdate(UpdateRestaurantRequest request) {
        List<FieldError> errors = new ArrayList<>();

        OptionalLong version = JsonValues.integral(request.version());
        if (version.isEmpty()) {
            errors.add(new FieldError("version", "Thiếu số phiên bản hoặc không hợp lệ"));
        }

        String name = InputNormalizer.text(request.name());
        requireText(errors, "name", name, 150, "Tên quán");
        String street = InputNormalizer.text(request.street());
        requireText(errors, "street", street, 255, "Số nhà, đường");
        String ward = InputNormalizer.text(request.ward());
        requireText(errors, "ward", ward, 100, "Phường/xã");
        String province = InputNormalizer.text(request.province());
        requireText(errors, "province", province, 100, "Tỉnh/thành");

        Optional<String> phone = InputNormalizer.phone(request.phone());
        if (phone.isEmpty()) {
            errors.add(new FieldError("phone", "Số điện thoại phải gồm 10 chữ số, bắt đầu bằng 0"));
        }

        Long deliveryFee = null;
        if (!JsonValues.isAbsent(request.deliveryFee())) {
            OptionalLong fee = JsonValues.integral(request.deliveryFee());
            if (fee.isEmpty() || fee.getAsLong() < 0 || fee.getAsLong() > MAX_DELIVERY_FEE) {
                errors.add(new FieldError("deliveryFee", "Phí giao phải là số nguyên từ 0 đến 1000000"));
            } else {
                deliveryFee = fee.getAsLong();
            }
        }

        List<Short> cuisineIds = readCuisineIds(request.cuisineIds());
        if (cuisineIds == null) {
            errors.add(new FieldError("cuisineIds", "Chọn 1 hoặc 2 loại hình"));
        } else {
            resolveCuisines(errors, cuisineIds);
        }

        throwIfFieldErrors(errors);
        return new ValidatedUpdate(version.getAsLong(), name, phone.orElseThrow(), street, ward, province, deliveryFee,
                List.copyOf(cuisineIds));
    }

    /**
     * Đọc {@code cuisineIds} dạng mảng số nguyên nhỏ; {@code null} nếu không phải mảng hoặc có phần tử không phải số
     * nguyên hợp lệ (số thực, chuỗi, {@code null}, ngoài phạm vi). Mảng rỗng hoặc quá dài để {@link #resolveCuisines}
     * báo lỗi.
     */
    private static List<Short> readCuisineIds(JsonNode node) {
        if (JsonValues.isAbsent(node) || !node.isArray()) {
            return null;
        }
        List<Short> ids = new ArrayList<>();
        for (JsonNode element : node) {
            OptionalLong id = JsonValues.integral(element);
            if (id.isEmpty() || id.getAsLong() < 0 || id.getAsLong() > Short.MAX_VALUE) {
                return null;
            }
            ids.add((short) id.getAsLong());
        }
        return ids;
    }

    // ----- bật hoặc tạm ngưng nhận đơn -----

    /**
     * Bật hoặc tạm ngưng nhận đơn (contracts/restaurant-api.md mục 8; FR-024, FR-042, UC23.1). Thứ tự: kiểm thân (400 tại
     * {@code status}) → KHÓA dòng quán theo chủ quán (chưa có quán thì 404) → {@code OPEN} khi chưa {@code APPROVED} thì
     * {@code 409 RESTAURANT_STATE_INVALID} (mã chặn trước {@code ck_restaurants_open_only_approved}, không để CHECK của DB
     * báo lỗi) → ghi. {@code PAUSED} luôn hợp lệ. Không đòi {@code version}.
     *
     * <p>Đặt đúng trạng thái đang có thì KHÔNG ghi gì (không {@code save}, không {@code markUpdated}): {@code version} và
     * {@code updated_at} đều không đổi, trả hồ sơ hiện có. Khi trạng thái đổi thật: đổi {@code operating_status} rồi
     * {@code saveAndFlush} (thực thể "đã đổi" nên Hibernate tăng {@code @Version} đúng 1 lần) và đọc lại bằng
     * {@code findById} để phản hồi mang {@code version} mới. Không sự kiện, không đụng trạng thái duyệt, {@code review_*},
     * giấy tờ hay loại hình.
     */
    @Transactional
    public RestaurantView setOperatingStatus(CurrentUser user, OperatingStatusRequest request) {
        OperatingStatus target = (request == null ? Optional.<OperatingStatus>empty() : request.parsed()).orElseThrow(
                () -> new ApiException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_ERROR, "Dữ liệu không hợp lệ",
                        List.of(new FieldError("status", "Trạng thái phải là OPEN hoặc PAUSED"))));

        Restaurant restaurant = lockMine(user);
        if (target == OperatingStatus.OPEN && restaurant.getApprovalStatus() != ApprovalStatus.APPROVED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_STATE_INVALID,
                    "Chỉ quán đã duyệt mới được nhận đơn");
        }
        if (restaurant.getOperatingStatus() == target) {
            return mapper.toView(restaurant);
        }

        restaurant.setOperatingStatus(target);
        restaurants.saveAndFlush(restaurant);
        cacheInvalidator.invalidateAfterCommit(restaurant.getId());
        return mapper.toView(restaurants.findById(restaurant.getId()).orElseThrow());
    }

    // ----- gửi lại hồ sơ bị từ chối -----

    /**
     * Gửi lại hồ sơ bị từ chối (contracts/restaurant-api.md mục 5; FR-018 đến FR-020, FR-042). Thứ tự: kiểm
     * {@code version} có mặt và đúng kiểu (400) → KHÓA dòng quán theo chủ quán (chưa có quán thì 404) → {@code version}
     * lệch thì {@code 409 STALE_VERSION} (TRƯỚC trạng thái) → quán không {@code REJECTED} thì
     * {@code 409 RESTAURANT_STATE_INVALID} → giấy hiện hành {@code REJECTED} (theo {@link DocumentRules}) thì
     * {@code 409 DOCUMENTS_REJECTED} kèm từng loại → đặt {@code PENDING} và xóa {@code review_note},
     * {@code reviewed_by}, {@code reviewed_at}. {@code created_at} giữ nguyên nên hồ sơ về đúng vị trí cũ ở hàng chờ.
     * Không giới hạn số lần, không ghi sự kiện. {@code version} tăng đúng 1 (cùng cách với {@link #update}).
     */
    @Transactional
    public RestaurantView resubmit(CurrentUser user, ResubmitRequest request) {
        OptionalLong version = JsonValues.integral(request.version());
        if (version.isEmpty()) {
            throwIfFieldErrors(List.of(new FieldError("version", "Thiếu số phiên bản hoặc không hợp lệ")));
        }

        Restaurant restaurant = lockMine(user);
        requireCurrentVersion(restaurant, version.getAsLong());
        if (restaurant.getApprovalStatus() != ApprovalStatus.REJECTED) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.RESTAURANT_STATE_INVALID,
                    "Chỉ hồ sơ bị từ chối mới gửi lại được");
        }
        List<DocumentType> rejected = DocumentRules.of(documents.findByRestaurantId(restaurant.getId()))
                .rejectedCurrent();
        if (!rejected.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.DOCUMENTS_REJECTED,
                    "Còn giấy tờ chưa đạt, hãy tải lại trước khi gửi lại",
                    rejected.stream().map(type -> new FieldError(type.name(), "Giấy tờ chưa đạt, hãy tải lại"))
                            .toList());
        }

        restaurant.setApprovalStatus(ApprovalStatus.PENDING);
        restaurant.setReviewNote(null);
        restaurant.setReviewedBy(null);
        restaurant.setReviewedAt(null);
        restaurant.markUpdated(laterThan(restaurant.getUpdatedAt()));
        return mapper.toView(restaurants.saveAndFlush(restaurant));
    }

    // ----- dùng chung cho các đường ghi của chủ quán -----

    /** Khóa dòng quán của người gọi ({@code SELECT ... FOR UPDATE}); chưa nộp hồ sơ thì {@code 404}. Chỉ gọi trong giao dịch. */
    private Restaurant lockMine(CurrentUser user) {
        return restaurants.findByOwnerIdForUpdate(user.userId()).orElseThrow(
                () -> new ApiException(HttpStatus.NOT_FOUND, ErrorCode.RESTAURANT_NOT_FOUND,
                        "Bạn chưa nộp hồ sơ nhà hàng"));
    }

    /** {@code version} khác giá trị đang lưu (đã đọc dưới khóa dòng): {@code 409 STALE_VERSION}. */
    private static void requireCurrentVersion(Restaurant restaurant, long version) {
        if (restaurant.getVersion() == null || restaurant.getVersion().longValue() != version) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.STALE_VERSION,
                    "Dữ liệu đã thay đổi, vui lòng mở lại hồ sơ rồi thử lại");
        }
    }

    /** Bây giờ (micro giây) nhưng chắc chắn LỚN HƠN {@code previous}: để {@code updated_at} luôn đổi và {@code version} luôn tăng. */
    private static Instant laterThan(Instant previous) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return now.isAfter(previous) ? now : previous.plus(1, ChronoUnit.MICROS);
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
        Map<Short, CuisineType> types = resolveCuisines(errors, cuisineIds);

        requireFilePresent(errors, form.businessLicense(), LICENSE_FIELD, "giấy phép kinh doanh");
        requireFilePresent(errors, form.foodSafetyCertificate(), CERTIFICATE_FIELD,
                "giấy chứng nhận cơ sở đủ điều kiện an toàn thực phẩm");

        throwIfFieldErrors(errors);
        return new Validated(new NewRestaurant(name, phone.orElseThrow(), street, ward, province, deliveryFee,
                List.copyOf(cuisineIds)), new LinkedHashMap<>(types));
    }

    /**
     * Kiểm {@code cuisineIds} (1 hoặc 2 mã, không trùng, tồn tại và đang hoạt động) và trả các loại hình đã tra; lỗi thêm
     * vào {@code errors} tại trường {@code cuisineIds}. Dùng chung cho nộp hồ sơ và sửa hồ sơ.
     */
    private Map<Short, CuisineType> resolveCuisines(List<FieldError> errors, List<Short> cuisineIds) {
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
        return types;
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
