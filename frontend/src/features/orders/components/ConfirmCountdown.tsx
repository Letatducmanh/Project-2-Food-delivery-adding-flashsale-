import { Clock } from "lucide-react"
import { formatCountdown, useCountdown } from "@/components/useCountdown"
import { anchorFromRemaining } from "@/features/orders/confirmCountdown"
import { cn } from "@/lib/utils"

/**
 * Thời gian còn lại để quán xác nhận (D109, FR-007, FR-032). Lấy từ `confirmRemainingSeconds` của server, neo vào
 * đồng hồ đơn điệu qua `useCountdown`; mỗi lần làm mới đơn số giây mới đặt lại mốc. Không đọc giờ máy khách.
 */
export function ConfirmCountdown({ remainingSeconds }: { remainingSeconds: number | null }) {
  const anchor = anchorFromRemaining(remainingSeconds)
  const { status, remainingSeconds: left } = useCountdown(anchor.expiresAt, anchor.serverNow)
  const expired = status === "expired" || left <= 0

  return (
    <p
      className={cn(
        "inline-flex items-center gap-1.5 rounded-control px-2 py-1 text-xs leading-4 font-medium whitespace-nowrap tabular-nums",
        expired ? "bg-muted text-foreground-muted" : "bg-tone-warning text-tone-warning-foreground"
      )}
    >
      <Clock className="size-3.5 shrink-0" aria-hidden="true" />
      {expired ? "Đã quá thời gian chờ quán xác nhận" : `Quán còn ${formatCountdown(left)} để xác nhận`}
    </p>
  )
}
