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
  /**
   * Mặc định `false`. Khi `true` và có `pollMs`: chưa có dữ liệu (kể cả lần gọi đầu bị lỗi) thì vẫn hỏi lại theo
   * `pollMs`, để danh sách và chi tiết đơn tự khỏi sau lỗi tạm (012, D175). Lỗi 4xx (trừ 408, 429) là lỗi không tự khỏi
   * nên không hỏi lại.
   */
  pollUntilLoaded?: boolean
  /**
   * Điều kiện hỏi lại thêm cho dữ liệu đã có (có `pollMs`): ngoài `PREPARING`/`PENDING`, còn hỏi khi hàm này trả `true`.
   * Dùng để theo dõi lệnh hoàn tiền sau khi thanh toán đã `PAID` (012, D176): dừng khi lệnh hoàn ở trạng thái cuối.
   */
  alsoPollWhile?: (data: PaymentResponse | undefined) => boolean
}

/** Còn chờ kết quả: chưa có bản ghi (`PREPARING`) hoặc đang `PENDING`. */
function isOngoing(data: PaymentResponse | undefined): boolean {
  return data?.paymentStatus === "PREPARING" || data?.paymentStatus === "PENDING"
}

/** Lỗi 4xx (trừ 408, 429) không tự khỏi khi hỏi lại. */
function isPermanentError(error: unknown): boolean {
  const status = (error as { status?: number } | null)?.status
  return status !== undefined && status >= 400 && status < 500 && status !== 408 && status !== 429
}

/**
 * Trạng thái thanh toán của một đơn (GET `/payments/orders/{id}`; D168, D169, D173, D174). Nguồn duy nhất quyết kết quả
 * thanh toán. Chỉ GET, không bao giờ giữ liên kết thanh toán. Tab ẩn thì không hỏi; tab hiện lại thì hỏi ngay nếu còn
 * chờ. `orderId` null (sai trên địa chỉ hoặc chưa có mã đơn) → không gọi server.
 */
export function usePayment(orderId: number | null, options: UsePaymentOptions = {}) {
  const { pollMs, windowExpired = false, retry = false, pollUntilLoaded = false, alsoPollWhile } = options
  const { userId, isCustomer } = useCustomer()
  const shouldPoll = (data: PaymentResponse | undefined, error: unknown) => {
    if (pollMs === undefined || windowExpired) return false
    if (isOngoing(data) || (alsoPollWhile?.(data) ?? false)) return true
    return pollUntilLoaded && data === undefined && !isPermanentError(error)
  }
  return useQuery({
    queryKey: paymentQueryKey(userId, orderId),
    queryFn: () => getPayment(orderId as number),
    enabled: isCustomer && orderId !== null,
    retry: (failureCount, error) => {
      const status = (error as { status?: number }).status
      if (status !== undefined && status >= 400 && status < 500) return false
      return retry && failureCount < 2
    },
    refetchInterval: (query) => (shouldPoll(query.state.data, query.state.error) ? pollMs : false),
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: (query) => shouldPoll(query.state.data, query.state.error),
  })
}
