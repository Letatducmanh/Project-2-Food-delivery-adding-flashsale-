import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { listOrders } from "@/features/orders/api/ordersApi"
import { ordersQueryKey } from "@/features/orders/hooks/orderKeys"
import type { OrdersParams } from "@/features/orders/ordersParams"

export const ORDERS_PAGE_SIZE = 10

/** Danh sách đơn (O2; D102, FR-030). Không làm mới định kỳ (FR-034); giữ trang cũ khi chuyển trang. */
export function useOrders(params: OrdersParams) {
  const { userId, isCustomer } = useCustomer()
  return useQuery({
    queryKey: ordersQueryKey(userId, params),
    queryFn: () =>
      listOrders({ status: params.status ?? undefined, page: params.page - 1, size: ORDERS_PAGE_SIZE }),
    enabled: isCustomer,
    placeholderData: keepPreviousData,
  })
}
