import { useMutation, useQueryClient } from "@tanstack/react-query"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { cancelOrder } from "@/features/orders/api/ordersApi"
import { orderQueryKey, ordersQueryKey } from "@/features/orders/hooks/orderKeys"
import { normalizeAxiosError } from "@/lib/errors"

/**
 * Hủy đơn (O4; FR-033). Thành công: ghi `OrderDetail` mới vào `["order", userId, id]`, làm mất hiệu lực
 * `["orders", userId]`. `409 INVALID_STATUS_TRANSITION` (quán vừa xác nhận, hoặc đơn đã hủy): làm mới đơn.
 */
export function useCancelOrder(id: number) {
  const { userId } = useCustomer()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (reason?: string) => cancelOrder(id, reason),
    onSuccess: (order) => {
      queryClient.setQueryData(orderQueryKey(userId, id), order)
      void queryClient.invalidateQueries({ queryKey: ordersQueryKey(userId) })
    },
    onError: (raw) => {
      if (normalizeAxiosError(raw).code === "INVALID_STATUS_TRANSITION") {
        void queryClient.invalidateQueries({ queryKey: orderQueryKey(userId, id) })
        void queryClient.invalidateQueries({ queryKey: ordersQueryKey(userId) })
      }
    },
  })
}
