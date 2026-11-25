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
  className,
}: CountdownTimerProps) {
  const { status, remainingSeconds } = useCountdown(expiresAt, serverNow, syncError)
  const flash = variant === "flash"

  const digits =
    status === "syncing" || status === "syncError" ? "--:--" : status === "expired" ? null : formatCountdown(remainingSeconds)

  const note =
    status === "urgent"
      ? "Sắp hết"
      : status === "expired"
        ? "Đã hết hạn"
        : status === "syncError"
          ? "Không tải được giờ"
          : null

  const accessibleLabel =
    status === "syncing"
      ? "Đang đồng bộ giờ"
      : status === "syncError"
        ? "Không tải được giờ máy chủ"
        : status === "expired"
          ? "Đã hết hạn"
          : `Còn ${digits}${status === "urgent" ? ", sắp hết" : ""}`

  return (
    <div
      role="timer"
      aria-label={accessibleLabel}
      data-status={status}
      className={cn(
        flash
          ? "inline-flex w-fit items-center gap-2 rounded-full bg-flash-surface px-4 py-2 text-on-flash-surface"
          : "inline-flex w-fit items-baseline gap-2 text-base leading-6 text-foreground",
        className
      )}
    >
      {label && status !== "expired" ? (
        <span className={cn("text-sm leading-5", flash ? "text-flash-surface-muted" : "text-foreground-muted")}>
          {label}
        </span>
      ) : null}
      {digits ? (
        <span
          className={cn(
            "font-bold tabular-nums",
            flash ? "text-2xl leading-8" : "text-base leading-6",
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
