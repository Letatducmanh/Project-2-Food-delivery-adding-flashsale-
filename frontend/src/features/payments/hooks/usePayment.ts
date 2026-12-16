import { useQuery } from "@tanstack/react-query"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { getPayment } from "@/features/payments/api/paymentsApi"
import type { PaymentResponse } from "@/features/payments/api/types"

/** Khóa truy vấn có `userId` để đổi tài khoản không lẫn dữ liệu (quy ước 009); chỉ chứa kết quả của GET. */
export function paymentQueryKey(userId: number | null, orderId: number | null) {
  return ["payment", userId, orderId] as const
}

export interface UsePaymentOptions {
  /** Chu kỳ hỏi lại (ms) khi trạng thái chưa cuối; không có thì chỉ hỏi một lần. */
  pollMs?: number
  /** Cửa sổ chờ đã hết: ngừng hỏi định kỳ và không hỏi lại khi tab hiện lại (trang kết quả, D169). */
  windowExpired?: boolean
  /** Thử lại khi lỗi (mặc định không). Lỗi 4xx không bao giờ thử lại. */
  retry?: boolean
}

/** Còn chờ kết quả: chưa có bản ghi (`PREPARING`) hoặc đang `PENDING`. */
function isOngoing(data: PaymentResponse | undefined): boolean {
  return data?.paymentStatus === "PREPARING" || data?.paymentStatus === "PENDING"
}

/**
 * Trạng thái thanh toán của một đơn (GET `/payments/orders/{id}`; D168, D169, D173, D174). Nguồn duy nhất quyết kết quả
 * thanh toán. Chỉ GET, không bao giờ giữ liên kết thanh toán. Tab ẩn thì không hỏi; tab hiện lại thì hỏi ngay nếu còn
 * chờ. `orderId` null (sai trên địa chỉ hoặc chưa có mã đơn) → không gọi server.
 */
export function usePayment(orderId: number | null, options: UsePaymentOptions = {}) {
  const { pollMs, windowExpired = false, retry = false } = options
  const { userId, isCustomer } = useCustomer()
  return useQuery({
    queryKey: paymentQueryKey(userId, orderId),
    queryFn: () => getPayment(orderId as number),
    enabled: isCustomer && orderId !== null,
    retry: (failureCount, error) => {
      const status = (error as { status?: number }).status
      if (status !== undefined && status >= 400 && status < 500) return false
      return retry && failureCount < 2
    },
    refetchInterval: (query) =>
      pollMs !== undefined && !windowExpired && isOngoing(query.state.data) ? pollMs : false,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: (query) => pollMs !== undefined && !windowExpired && isOngoing(query.state.data),
  })
}
