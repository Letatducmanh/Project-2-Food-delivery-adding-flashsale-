import { useQuery } from "@tanstack/react-query"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { getOrder } from "@/features/orders/api/ordersApi"
import { orderQueryKey } from "@/features/orders/hooks/orderKeys"
import { orderPollInterval } from "@/features/orders/pollInterval"

/**
 * Chi tiết đơn (O3; D102, D108, FR-031, FR-034). Tự làm mới 5 giây khi đơn chưa ở trạng thái cuối và tab đang hiện;
 * tab hiện lại thì làm mới ngay. `id` null (sai trên URL) → không gọi server.
 */
export function useOrderDetail(id: number | null) {
  const { userId, isCustomer } = useCustomer()
  return useQuery({
    queryKey: orderQueryKey(userId, id),
    queryFn: () => getOrder(id as number),
    enabled: isCustomer && id !== null,
    refetchInterval: (query) => orderPollInterval(query.state.data?.status),
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: (query) => orderPollInterval(query.state.data?.status) !== false,
  })
}
