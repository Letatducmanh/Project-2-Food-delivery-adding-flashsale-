package vn.giaodoan.order.order;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;
import vn.giaodoan.order.security.CurrentUser;
import vn.giaodoan.order.web.PageResponse;

/**
 * Quán xử lý đơn của mình (contracts/merchant-order-api.md); vai trò {@code MERCHANT} do {@code RoleInterceptor} kiểm,
 * phạm vi {@code merchant_id = X-User-Id}.
 */
@RestController
@RequestMapping("/merchant/orders")
public class MerchantOrderController {

    private final OrderQueryService queries;
    private final OrderTransitionService transitions;
    private final JsonMapper jsonMapper;

    MerchantOrderController(OrderQueryService queries, OrderTransitionService transitions, JsonMapper jsonMapper) {
        this.queries = queries;
        this.transitions = transitions;
        this.jsonMapper = jsonMapper;
    }

    @GetMapping("/pending")
    public PageResponse<MerchantOrderSummary> pending(CurrentUser user, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return queries.merchantPending(user.userId(), page, size);
    }

    @GetMapping("/in-progress")
    public PageResponse<MerchantOrderSummary> inProgress(CurrentUser user, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + PageResponse.DEFAULT_SIZE) int size) {
        return queries.merchantInProgress(user.userId(), page, size);
    }

    @GetMapping("/{orderId}")
    public OrderDetail detail(CurrentUser user, @PathVariable long orderId) {
        return queries.merchantDetail(user.userId(), orderId);
    }

    @PostMapping("/{orderId}/confirm")
    public OrderDetail confirm(CurrentUser user, @PathVariable long orderId) {
        return transitions.apply(OrderAction.CONFIRM, user.userId(), orderId, null);
    }

    /** Lý do kiểm TRƯỚC trạng thái: thân sai thì {@code 400} dù đơn ở trạng thái nào. */
    @PostMapping("/{orderId}/reject")
    public OrderDetail reject(CurrentUser user, @PathVariable long orderId,
            @RequestBody(required = false) String body) {
        RejectRequest request = RejectRequest.parse(jsonMapper, body);
        return transitions.apply(OrderAction.REJECT, user.userId(), orderId, request.reason());
    }

    @PostMapping("/{orderId}/start-preparing")
    public OrderDetail startPreparing(CurrentUser user, @PathVariable long orderId) {
        return transitions.apply(OrderAction.START_PREPARING, user.userId(), orderId, null);
    }

    @PostMapping("/{orderId}/start-delivering")
    public OrderDetail startDelivering(CurrentUser user, @PathVariable long orderId) {
        return transitions.apply(OrderAction.START_DELIVERING, user.userId(), orderId, null);
    }

    @PostMapping("/{orderId}/complete")
    public OrderDetail complete(CurrentUser user, @PathVariable long orderId) {
        return transitions.apply(OrderAction.COMPLETE, user.userId(), orderId, null);
    }
}
