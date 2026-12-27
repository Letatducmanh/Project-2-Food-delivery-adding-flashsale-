import { useMemo } from "react"
import { useCountdown } from "@/components/useCountdown"
import { isUrgent, remainingNow } from "@/features/merchant-orders/remaining"
import { anchorFromRemaining } from "@/features/orders/confirmCountdown"

export interface ConfirmCountdown {
  /** Số giây còn lại, làm tròn lên. */
  seconds: number
  urgent: boolean
  expired: boolean
}

/**
 * Đồng hồ hạn xác nhận. Mốc chỉ tính lại khi dữ liệu máy chủ đổi: tính ở mỗi lần render thì chuỗi đổi liên tục và
 * `useCountdown` đặt state khi render không dứt.
 */
export function useConfirmCountdown(confirmRemainingSeconds: number | null, receivedAt: number): ConfirmCountdown {
  const anchor = useMemo(
    () => anchorFromRemaining(remainingNow(confirmRemainingSeconds, receivedAt)),
    [confirmRemainingSeconds, receivedAt]
  )
  const { status, remainingSeconds } = useCountdown(anchor.expiresAt, anchor.serverNow)
  return { seconds: remainingSeconds, urgent: isUrgent(remainingSeconds), expired: status === "expired" }
}
