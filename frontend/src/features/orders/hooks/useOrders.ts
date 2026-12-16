import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { listOrders } from "@/features/orders/api/ordersApi"
import type { Page } from "@/features/restaurants/api/types"
import type { OrderSummary } from "@/features/orders/api/types"
import { ordersQueryKey } from "@/features/orders/hooks/orderKeys"
import type { OrdersParams } from "@/features/orders/ordersParams"
import { LIST_POLL_MS } from "@/features/payments/constants"

export const ORDERS_PAGE_SIZE = 10

/** Trang có ít nhất một đơn đang chờ thanh toán (đơn VNPAY chưa trả). */
function hasPendingPayment(data: Page<OrderSummary> | undefined): boolean {
  return data?.content.some((order) => order.status === "PENDING_PAYMENT") ?? false
}

/**
 * Danh sách đơn (O2; D102, FR-030); giữ trang cũ khi chuyển trang.
 * Điều chỉnh FR-034 của 009 có chủ đích (012, D173): trang có đơn `PENDING_PAYMENT` thì làm mới mỗi 5 giây (để đơn chờ
 * thanh toán tự chuyển trạng thái khi trả xong hoặc hết hạn); trang không có thì KHÔNG làm mới như 009. Tab ẩn không làm mới.
 */
export function useOrders(params: OrdersParams) {
  const { userId, isCustomer } = useCustomer()
  return useQuery({
    queryKey: ordersQueryKey(userId, params),
    queryFn: () =>
      listOrders({ status: params.status ?? undefined, page: params.page - 1, size: ORDERS_PAGE_SIZE }),
    enabled: isCustomer,
    placeholderData: keepPreviousData,
    refetchInterval: (query) => (hasPendingPayment(query.state.data) ? LIST_POLL_MS : false),
    refetchIntervalInBackground: false,
  })
}
