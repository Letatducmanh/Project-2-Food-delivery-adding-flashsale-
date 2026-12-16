import { useEffect, useRef } from "react"
import { Button } from "@/components/ui/button"
import { useStartPayment } from "@/features/payments/hooks/useStartPayment"
import { PAYMENT_LINK_TIMED_OUT_MESSAGE } from "@/features/payments/constants"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { formatMoney } from "@/lib/format"

export interface PayButtonProps {
  orderId: number
  /** Tổng tiền của thanh toán, lấy từ server (không tự tính). Không có thì nhãn chỉ là "Thanh toán". */
  amount?: number
  /** `inline`: nút nhỏ ở hàng danh sách. */
  variant?: "block" | "inline"
  /** Gọi khi server nói đơn không còn chờ thanh toán (đã trả, đã hủy, hết hạn): cha làm mới đơn. */
  onStale?: () => void
}

/** Mã lỗi nghĩa là thanh toán không còn hợp lệ để bấm: ẩn nút và làm mới đơn (D172). */
const STALE_CODES = new Set(["PAYMENT_NOT_PENDING", "PAYMENT_EXPIRED", "PAYMENT_NOT_FOUND"])

/**
 * Nút "Thanh toán" của đơn chờ thanh toán (FR-533, D172). KHÔNG tự lấy liên kết khi gắn vào trang: chỉ lấy khi khách bấm,
 * đúng một lần mỗi lúc (khóa từ lúc bấm đến khi chuyển trang). Lỗi hiện dưới nút; bấm lại chỉ gọi lại `payment-link`.
 */
export function PayButton({ orderId, amount, variant = "block", onStale }: PayButtonProps) {
  const { phase, error, start } = useStartPayment()
  const onStaleRef = useRef(onStale)
  useEffect(() => {
    onStaleRef.current = onStale
  })

  const stale = phase === "failed" && error?.code !== undefined && STALE_CODES.has(error.code)
  useEffect(() => {
    if (stale) onStaleRef.current?.()
  }, [stale])

  if (stale) return null

  const busy = phase === "creating" || phase === "preparing" || phase === "redirecting"
  const message =
    phase === "timedOut"
      ? PAYMENT_LINK_TIMED_OUT_MESSAGE
      : phase === "failed" && error
        ? commerceErrorMessage(error, "payment")
        : null

  return (
    <div className="flex flex-col items-start gap-1">
      <Button
        size={variant === "inline" ? "sm" : "lg"}
        disabled={busy}
        loading={busy}
        onClick={() => void start(orderId)}
      >
        {amount !== undefined ? `Thanh toán ${formatMoney(amount)}` : "Thanh toán"}
      </Button>
      {message ? (
        <p role="alert" className="text-sm leading-5 text-destructive">
          {message}
        </p>
      ) : null}
    </div>
  )
}
