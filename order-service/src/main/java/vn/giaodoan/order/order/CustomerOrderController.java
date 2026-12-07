package vn.giaodoan.order.order;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.order.security.CurrentUser;
import vn.giaodoan.order.web.PageResponse;

/**
 * Đơn hàng của khách (contracts/order-api.md); vai trò {@code CUSTOMER} do {@code RoleInterceptor} kiểm. Thân của
 * {@code POST /orders} nhận dạng chuỗi và được đọc sau bước kiểm khóa (research.md D88).
 */
@RestController
@RequestMapping("/orders")
public class CustomerOrderController {

    /** Đường công khai qua Gateway của chi tiết đơn (header {@code Location}). */
    static final String PUBLIC_ORDER_PATH = "/api/order-service/orders/";

    private final PlaceOrderService placeOrders;
    private final OrderQueryService queries;
    private final OrderTransitionService transitions;
    private final JsonMapper jsonMapper;

    CustomerOrderController(PlaceOrderService placeOrders, OrderQueryService queries,
            OrderTransitionService transitions, JsonMapper jsonMapper) {
        this.placeOrders = placeOrders;
        this.queries = queries;
        this.transitions = transitions;
        this.jsonMapper = jsonMapper;
    }

    @GetMapping
    public PageResponse<OrderSummary> list(CurrentUser user, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return queries.list(user.userId(), status, page, size);
    }

    @GetMapping("/{orderId}")
    public OrderDetail detail(CurrentUser user, @PathVariable long orderId) {
        return queries.detail(user.userId(), orderId);
    }

    @PostMapping
    public ResponseEntity<OrderDetail> place(CurrentUser user,
            @RequestHeader(value = IdempotencyKey.HEADER, required = false) String idempotencyKey,
            @RequestBody(required = false) String body) {
        PlaceOrderService.Result result = placeOrders.place(user.userId(), idempotencyKey, body);
        if (result.created()) {
            return ResponseEntity.created(URI.create(PUBLIC_ORDER_PATH + result.detail().id())).body(result.detail());
        }
        return ResponseEntity.ok(result.detail());
    }

    /**
     * Khách hủy đơn khi quán chưa xác nhận (contracts/order-api.md mục 4). Đơn của khách khác trả {@code 404} như đơn
     * không tồn tại; thân kiểm trước trạng thái.
     */
    @PostMapping("/{orderId}/cancel")
    public OrderDetail cancel(CurrentUser user, @PathVariable long orderId,
            @RequestBody(required = false) String body) {
        CancelRequest request = CancelRequest.parse(jsonMapper, body);
        return transitions.apply(OrderAction.CANCEL, user.userId(), orderId, request.reason());
    }
}
