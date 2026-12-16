import { Clock } from "lucide-react"
import { useEffect, useRef } from "react"
import { formatCountdown, useCountdown } from "@/components/useCountdown"
import { anchorFromRemaining } from "@/features/orders/confirmCountdown"
import { cn } from "@/lib/utils"

export interface PaymentCountdownProps {
  /** `paymentRemainingSeconds` của server (D166). Không có giá trị thì đừng dựng thành phần này. */
  remainingSeconds: number
  /** `block`: số lớn ở tiến trình đơn và chi tiết; `inline`: một dòng ở hàng danh sách và trang Mock. */
  variant: "block" | "inline"
  /** Gọi một lần khi đếm về 0 (hoặc nhận 0 từ server): cha ẩn nút "Thanh toán". */
  onExpire?: () => void
  className?: string
}

const EXPIRED_TEXT = "Đã quá hạn thanh toán. Đơn sắp tự hủy."

/**
 * Đếm ngược hạn thanh toán (D174, FR-534). Cùng cách với `ConfirmCountdown` của 009: số giây còn lại do SERVER tính,
 * neo vào đồng hồ đơn điệu qua `useCountdown`, neo lại mỗi lần giá trị mới tới. Không đọc giờ máy khách và không nêu
 * cứng số phút (hạn lấy từ server).
 */
export function PaymentCountdown({ remainingSeconds, variant, onExpire, className }: PaymentCountdownProps) {
  const anchor = anchorFromRemaining(remainingSeconds)
  const { status, remainingSeconds: left } = useCountdown(anchor.expiresAt, anchor.serverNow)
  const expired = status === "expired" || left <= 0

  const onExpireRef = useRef(onExpire)
  useEffect(() => {
    onExpireRef.current = onExpire
  })
  useEffect(() => {
    if (expired) onExpireRef.current?.()
  }, [expired])

  if (variant === "inline") {
    return (
      <p
        className={cn(
          "inline-flex items-center gap-1.5 rounded-control px-2 py-1 text-sm leading-5 font-medium tabular-nums",
          expired ? "bg-muted text-foreground-muted" : "bg-tone-warning text-tone-warning-foreground",
          className
        )}
      >
        <Clock className="size-4 shrink-0" aria-hidden="true" />
        {expired ? EXPIRED_TEXT : `Còn ${formatCountdown(left)} để thanh toán`}
      </p>
    )
  }

  return (
    <div
      className={cn(
        "flex flex-col items-center gap-1 rounded-card px-4 py-3 text-center",
        expired ? "bg-muted text-foreground-muted" : "bg-tone-warning text-tone-warning-foreground",
        className
      )}
    >
      {expired ? (
        <p className="text-sm leading-5 font-medium">{EXPIRED_TEXT}</p>
      ) : (
        <>
          <p className="text-3xl leading-9 font-bold tabular-nums">{formatCountdown(left)}</p>
          <p className="text-xs leading-4">Hết thời gian này đơn sẽ tự động hủy</p>
        </>
      )}
    </div>
  )
}
