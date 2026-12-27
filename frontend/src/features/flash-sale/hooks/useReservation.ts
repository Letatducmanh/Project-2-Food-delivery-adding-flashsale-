import { useQuery, useQueryClient } from "@tanstack/react-query"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { getReservation } from "@/features/flash-sale/api/flashSaleApi"
import type { Reservation } from "@/features/flash-sale/api/types"
import { isPaid, reservationPollInterval } from "@/features/flash-sale/reservationView"
import type { OrderDetail } from "@/features/orders/api/types"
import { orderQueryKey } from "@/features/orders/hooks/orderKeys"
import type { PaymentResponse } from "@/features/payments/api/types"
import { paymentQueryKey } from "@/features/payments/hooks/usePayment"
import { ApiError } from "@/lib/errors"

export function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && error.status === 404
}

/**
 * Lượt giữ của chính khách, tự hỏi lại tới khi xong. Tab ẩn thì ngừng, tab hiện lại thì hỏi ngay.
 * Đơn đã trả tiền thì ngừng hỏi; trạng thái đó đọc từ bộ nhớ đệm của đơn và thanh toán vì mã đơn chỉ có sau khi tải lượt giữ.
 */
export function useReservation(id: string | null, slow: boolean) {
  const { userId, isCustomer } = useCustomer()
  const client = useQueryClient()

  const interval = (data: Reservation | undefined, error: unknown) => {
    const orderId = data?.orderId ?? null
    const paid =
      orderId !== null &&
      isPaid(
        client.getQueryData<OrderDetail>(orderQueryKey(userId, orderId)),
        client.getQueryData<PaymentResponse>(paymentQueryKey(userId, orderId))
      )
    return reservationPollInterval({ status: data?.status, notFound: isNotFound(error), slow, paid })
  }

  return useQuery({
    queryKey: ["flash-sale", "reservation", userId, id],
    queryFn: () => getReservation(id as string),
    enabled: isCustomer && id !== null,
    refetchInterval: (query) => interval(query.state.data, query.state.error),
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: (query) => interval(query.state.data, query.state.error) !== false,
  })
}
