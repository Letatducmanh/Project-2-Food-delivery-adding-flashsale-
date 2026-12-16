import { StatusBadge } from "@/components/StatusBadge"
import type { RefundView } from "@/features/payments/refundView"
import { formatMoney } from "@/lib/format"
import { cn } from "@/lib/utils"

export interface RefundCardProps {
  /** Kết quả `refundView(order, payment)`; `amount` là `payment.amount` của server (giao diện không tính). */
  view: RefundView
  /** Mã đơn hiển thị (lời nhắn "Chưa hoàn được" yêu cầu khách giữ lại). */
  orderCode: string
  /** Lần tải payments lỗi. Chỉ có tác dụng khi chưa có khối để hiện (không nói nhầm là "chưa hoàn"). */
  loadError?: boolean
  className?: string
}

/** Giá trị `refunds.status` ứng với từng loại khối; nhãn và tông chỉ ở `lib/status.ts` (domain `refund`). */
const STATUS_OF = { pending: "PENDING", success: "SUCCESS", failed: "FAILED" } as const

const LOAD_ERROR_TEXT = "Chưa tải được thông tin hoàn tiền, sẽ thử lại"
const LATE_TEXT = "Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn nên khoản này được hoàn lại."

/**
 * Khối "Hoàn tiền" ở chi tiết đơn VNPAY (FR-552–FR-554, D176; câu theo `error-messages-delta.md` mục 5).
 * Không hứa thời gian hoàn (hạn hoàn thuộc ngân hàng), không liên kết hay số liên hệ: lời nhắn "Chưa hoàn được" chỉ là chữ.
 */
export function RefundCard({ view, orderCode, loadError = false, className }: RefundCardProps) {
  if (view.kind === "none") {
    return loadError ? <p className={cn("text-xs leading-4 text-foreground-muted", className)}>{LOAD_ERROR_TEXT}</p> : null
  }

  const money = formatMoney(view.amount)
  const failed = view.kind === "failed"
  const sentence =
    view.kind === "pending"
      ? `Hệ thống đang hoàn ${money} về phương thức bạn đã thanh toán.`
      : view.kind === "success"
        ? `Đã hoàn ${money} về phương thức bạn đã thanh toán.`
        : `Bạn đã thanh toán ${money} nhưng hệ thống chưa hoàn được tiền tự động. Đơn đang chờ người vận hành xử lý thủ công. Vui lòng giữ lại mã đơn ${orderCode}.`

  return (
    <section
      aria-label="Hoàn tiền"
      className={cn(
        "flex flex-col gap-2 rounded-card border px-4 py-3",
        failed ? "border-destructive bg-tone-danger" : "border-border bg-muted",
        className
      )}
    >
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h3 className="text-base leading-6 font-semibold">Hoàn tiền</h3>
        <StatusBadge domain="refund" value={STATUS_OF[view.kind]} />
      </div>
      <p className="text-sm leading-5">{sentence}</p>
      {view.lateExplanation && !failed ? <p className="text-sm leading-5 text-foreground-muted">{LATE_TEXT}</p> : null}
    </section>
  )
}
