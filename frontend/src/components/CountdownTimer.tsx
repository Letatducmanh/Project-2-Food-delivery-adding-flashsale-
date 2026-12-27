import { Clock } from "lucide-react"
import { formatCountdown, useCountdown } from "@/components/useCountdown"
import { cn } from "@/lib/utils"

export interface CountdownTimerProps {
  /** Hạn (ISO UTC) từ máy chủ. */
  expiresAt?: string
  /** Giờ máy chủ (ISO UTC) lúc trả dữ liệu; thiếu thì hiện trạng thái chờ đồng bộ. */
  serverNow?: string
  /** Không lấy được giờ máy chủ. */
  syncError?: boolean
  /** `flash`: viên tối Flash Sale; `inline`: dòng chữ thường (hạn thanh toán, hạn quán xác nhận). */
  variant?: "flash" | "inline"
  /** Nhãn ngắn phía trước, ví dụ "Kết thúc sau". */
  label?: string
  /** Chữ kèm khi còn ≤60 giây (mặc định "Sắp hết"), ví dụ "Sắp mở" cho đồng hồ chờ mở phiên. */
  urgentText?: string
  /** Chữ thay đồng hồ khi về 0 (mặc định "Đã hết hạn"). */
  expiredText?: string
  /** `sm`: `flash` là viên tối thấp có biểu tượng đồng hồ; `inline` là chữ nhỏ, màu phụ, số không đậm. */
  size?: "sm" | "md"
  className?: string
}

/**
 * Đếm ngược có 5 trạng thái: chờ đồng bộ, đang chạy, sắp hết (≤60 giây, kèm chữ), đã hết hạn, lỗi đồng bộ.
 * Không hoạt ảnh; số dùng tabular-nums để không nhảy độ rộng.
 */
export function CountdownTimer({
  expiresAt,
  serverNow,
  syncError = false,
  variant = "inline",
  label,
  urgentText = "Sắp hết",
  expiredText = "Đã hết hạn",
  size = "md",
  className,
}: CountdownTimerProps) {
  const { status, remainingSeconds } = useCountdown(expiresAt, serverNow, syncError)
  const flash = variant === "flash"
  const smallPill = flash && size === "sm"
  const quiet = !flash && size === "sm"

  const digits =
    status === "syncing" || status === "syncError" ? "--:--" : status === "expired" ? null : formatCountdown(remainingSeconds)

  const note =
    status === "urgent"
      ? urgentText
      : status === "expired"
        ? expiredText
        : status === "syncError"
          ? "Không tải được giờ"
          : null

  const accessibleLabel =
    status === "syncing"
      ? "Đang đồng bộ giờ"
      : status === "syncError"
        ? "Không tải được giờ máy chủ"
        : status === "expired"
          ? expiredText
          : `Còn ${digits}${status === "urgent" ? `, ${urgentText.charAt(0).toLowerCase()}${urgentText.slice(1)}` : ""}`

  return (
    <div
      role="timer"
      aria-label={accessibleLabel}
      data-status={status}
      className={cn(
        flash
          ? "inline-flex w-fit items-center gap-2 rounded-full bg-flash-surface px-4 py-2 text-on-flash-surface"
          : "inline-flex w-fit items-baseline gap-2 text-base leading-6 text-foreground",
        smallPill && "px-3.5 py-1.5",
        quiet && "gap-1",
        className
      )}
    >
      {smallPill ? <Clock className="size-4 shrink-0" aria-hidden="true" /> : null}
      {label && status !== "expired" ? (
        <span className={cn("text-sm leading-5", flash ? "text-flash-surface-muted" : "text-foreground-muted")}>
          {label}
        </span>
      ) : null}
      {digits ? (
        <span
          className={cn(
            "tabular-nums",
            quiet ? "text-sm leading-5 text-foreground-muted" : "font-bold",
            flash && !smallPill ? "text-2xl leading-8" : !quiet && "text-base leading-6",
            status === "urgent" && (flash ? "text-flash-warn" : "text-flash"),
            (status === "syncing" || status === "syncError") && "opacity-60",
            status === "syncing" && "animate-skeleton"
          )}
        >
          {digits}
        </span>
      ) : null}
      {note ? (
        <span
          className={cn(
            "text-sm leading-5 font-medium",
            status === "urgent" && (flash ? "text-flash-warn" : "text-flash"),
            status === "expired" && (flash ? "text-flash-surface-muted" : "text-foreground-muted"),
            status === "syncError" && (flash ? "text-flash-surface-muted" : "text-foreground-muted")
          )}
        >
          {note}
        </span>
      ) : null}
    </div>
  )
}
