package vn.giaodoan.order.order;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import vn.giaodoan.order.cart.CartContents;
import vn.giaodoan.order.cart.CartLine;
import vn.giaodoan.order.cart.CartService;
import vn.giaodoan.order.cart.CartStore;
import vn.giaodoan.order.config.OrderProperties;
import vn.giaodoan.order.restaurant.OrderLookupResult;
import vn.giaodoan.order.restaurant.RestaurantLookup;
import vn.giaodoan.order.web.ApiException;
import vn.giaodoan.order.web.ErrorCode;

/**
 * Đặt hàng COD hoặc VNPAY (UC14), đúng mười bước của research.md D88; từ 011 bước 5 (từ chối VNPAY) bỏ đi và đơn VNPAY
 * vào {@code PENDING_PAYMENT} với hạn thanh toán X (D156). Lời gọi {@code order-lookup} chạy NGOÀI giao dịch; chỉ bước 9
 * ({@link OrderWriter}) ghi database. Chống đặt trùng theo D87: tìm đơn theo khóa trước; trùng khóa lúc chèn thì đọc lại
 * và trả đơn đó. Từ củng cố sau 011 (việc 1) trả đơn cũ chỉ khi vân tay thân khớp ({@link OrderFingerprint}), khác thì
 * {@code 409 IDEMPOTENCY_KEY_REUSED}.
 */
@Service
public class PlaceOrderService {

    static final int CODE_RETRIES = 3;
    static final String PRICE_CHANGED_MESSAGE = "Giá món hoặc phí giao đã thay đổi, vui lòng xem lại giỏ hàng";

    private static final Logger log = LoggerFactory.getLogger(PlaceOrderService.class);

    /** Kết quả: chi tiết đơn và đơn có vừa được tạo không ({@code 201}) hay là đơn sẵn có của khóa ({@code 200}). */
    public record Result(OrderDetail detail, boolean created) {
    }

    private final OrderRepository orders;
    private final PlaceOrderValidator validator;
    private final CartStore cartStore;
    private final CartService cartService;
    private final RestaurantLookup restaurants;
    private final OrderCodeGenerator codes;
    private final OrderWriter writer;
    private final OrderDetailMapper mapper;
    private final OrderProperties properties;
    private final Clock clock;

    PlaceOrderService(OrderRepository orders, PlaceOrderValidator validator, CartStore cartStore,
            CartService cartService, RestaurantLookup restaurants, OrderCodeGenerator codes, OrderWriter writer,
            OrderDetailMapper mapper, OrderProperties properties, Clock clock) {
        this.orders = orders;
        this.validator = validator;
        this.cartStore = cartStore;
        this.cartService = cartService;
        this.restaurants = restaurants;
        this.codes = codes;
        this.writer = writer;
        this.mapper = mapper;
        this.properties = properties;
        this.clock = clock;
    }

    /** Bước 2–10 của D88 (bước 1, danh tính và vai trò, do interceptor làm). */
    public Result place(long customerId, String keyHeader, String rawBody) {
        // 2. định dạng khóa
        String key = IdempotencyKey.parse(keyHeader);
        // 3. đơn sẵn có theo khóa
        Optional<Order> existing = orders.findByCustomerIdAndIdempotencyKey(customerId, key);
        if (existing.isPresent()) {
            return replay(existing.get(), rawBody);
        }
        // 4. thân yêu cầu
        PlaceOrderRequest request = validator.validate(rawBody);
        String fingerprint = OrderFingerprint.of(request);
        // 5. (011, FR-101) VNPAY không còn bị từ chối: đi tiếp như COD; chỉ khác trạng thái và hạn ở bước 9
        // 6. giỏ
        CartContents cart = cartStore.read(customerId);
        if (cart.isEmpty()) {
            // Một yêu cầu cùng khóa có thể vừa tạo đơn và xóa giỏ sau bước 3 của yêu cầu này
            existing = orders.findByCustomerIdAndIdempotencyKey(customerId, key);
            if (existing.isPresent()) {
                return sameBodyOrConflict(existing.get(), fingerprint);
            }
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.CART_EMPTY, "Giỏ hàng trống");
        }
        // 7. một lời gọi order-lookup, ngoài giao dịch
        OrderLookupResult lookup = restaurants.findLookup(CartService.dishIds(cart));
        long restaurantId = cart.restaurantId() == null ? 0 : cart.restaurantId();
        // 8a. quán
        OrderLookupResult.Restaurant restaurant = lookup.restaurant(restaurantId)
                .filter(OrderLookupResult.Restaurant::acceptingOrders)
                .orElseThrow(CartService::notAcceptingOrders);
        // 8b. món
        List<CartLine> unavailable = cart.lines().stream()
                .filter(line -> lookup.dish(line.dishId()).map(d -> !d.sellableIn(restaurantId)).orElse(true))
                .toList();
        if (!unavailable.isEmpty()) {
            throw dishUnavailable(customerId, unavailable, lookup);
        }
        // 8c. tổng tiền
        List<OrderPricing.Line> priced = new ArrayList<>();
        List<OrderWriter.ItemDraft> drafts = new ArrayList<>();
        for (CartLine line : cart.lines()) {
            OrderLookupResult.Dish dish = lookup.dish(line.dishId()).orElseThrow();
            priced.add(new OrderPricing.Line(dish.price(), line.quantity()));
        }
        OrderPricing pricing = OrderPricing.of(priced, restaurant.deliveryFee());
        if (pricing.total() != request.expectedTotal()) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.PRICE_CHANGED, PRICE_CHANGED_MESSAGE, List.of(),
                    Map.of("cart", cartService.build(cart, lookup)));
        }
        for (int i = 0; i < cart.lines().size(); i++) {
            CartLine line = cart.lines().get(i);
            OrderLookupResult.Dish dish = lookup.dish(line.dishId()).orElseThrow();
            drafts.add(new OrderWriter.ItemDraft(dish.id(), dish.name(), dish.imageUrl(), dish.price(),
                    line.quantity(), line.note(), pricing.lineTotals().get(i)));
        }
        // 9. mã đơn rồi giao dịch ghi
        Order saved = null;
        for (int attempt = 0; saved == null; attempt++) {
            Instant now = clock.instant();
            Order order = request.paymentMethod() == PaymentMethod.VNPAY
                    ? Order.newVnpay(codes.next(), customerId, restaurant.id(), restaurant.name(), restaurant.ownerId(),
                            request.delivery(), pricing, now, now.plus(properties.paymentTimeout()), key,
                            fingerprint)
                    : Order.newCod(codes.next(), customerId, restaurant.id(), restaurant.name(), restaurant.ownerId(),
                            request.delivery(), pricing, now, now.plus(properties.confirmTimeout()), key,
                            fingerprint);
            try {
                saved = writer.insert(order, drafts);
            } catch (OrderWriter.DuplicateIdempotencyKeyException ex) {
                Order winner = orders.findByCustomerIdAndIdempotencyKey(customerId, key).orElseThrow(() -> ex);
                return sameBodyOrConflict(winner, fingerprint);
            } catch (OrderWriter.DuplicateOrderCodeException ex) {
                if (attempt >= CODE_RETRIES) {
                    log.error("Trùng mã đơn {} lần liên tiếp: bộ đếm Redis có thể đã bị đặt lại", attempt + 1);
                    throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR,
                            "Đã xảy ra lỗi, vui lòng thử lại sau");
                }
                log.warn("Trùng mã đơn, lấy mã mới và thử lại (lần {})", attempt + 1);
            }
        }
        // 10. xóa giỏ sau khi đã xác nhận giao dịch; lỗi chỉ ghi log (FR-028)
        try {
            cartStore.clear(customerId);
        } catch (RuntimeException ex) {
            log.warn("Đơn {} đã tạo nhưng chưa xóa được giỏ ({})", saved.getId(), ex.getClass().getSimpleName());
        }
        return new Result(mapper.toDetail(saved), true);
    }

    /**
     * Bước 3: gửi lại cùng khóa. Đơn cũ chưa có vân tay (tạo trước V3) coi như khớp, trả {@code 200} mà không kiểm thân.
     * Đơn có vân tay: thân phải hợp lệ ({@code 400 VALIDATION_ERROR} nếu không) và có cùng vân tay, nếu khác thì
     * {@code 409 IDEMPOTENCY_KEY_REUSED}.
     */
    private Result replay(Order existing, String rawBody) {
        if (existing.getRequestFingerprint() == null) {
            return new Result(mapper.toDetail(existing), false);
        }
        return sameBodyOrConflict(existing, OrderFingerprint.of(validator.validate(rawBody)));
    }

    /** {@code 200} đơn cũ nếu cùng vân tay (hoặc đơn cũ chưa có vân tay), ngược lại {@code 409 IDEMPOTENCY_KEY_REUSED}. */
    private Result sameBodyOrConflict(Order existing, String fingerprint) {
        String stored = existing.getRequestFingerprint();
        if (stored != null && !stored.equals(fingerprint)) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.IDEMPOTENCY_KEY_REUSED,
                    "Khóa chống đặt trùng này đã dùng cho một đơn có nội dung khác");
        }
        return new Result(mapper.toDetail(existing), false);
    }

    /** 8b: loại các dòng không còn bán khỏi giỏ (một script) rồi báo {@code 409 DISH_UNAVAILABLE}. */
    private ApiException dishUnavailable(long customerId, List<CartLine> unavailable, OrderLookupResult lookup) {
        cartStore.removeLines(customerId, unavailable.stream().map(CartLine::key).toList());
        List<Map<String, Object>> removed = new ArrayList<>();
        for (CartLine line : unavailable) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("lineId", line.lineId());
            entry.put("dishId", line.dishId());
            entry.put("name", lookup.dish(line.dishId()).map(OrderLookupResult.Dish::name).orElse(null));
            entry.put("note", line.note());
            removed.add(entry);
        }
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("removedLines", removed);
        details.put("cart", cartService.build(cartStore.read(customerId), lookup));
        return new ApiException(HttpStatus.CONFLICT, ErrorCode.DISH_UNAVAILABLE,
                "Một số món không còn bán và đã được bỏ khỏi giỏ", List.of(), details);
    }
}
