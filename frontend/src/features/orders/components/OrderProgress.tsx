import { Check, CircleX, X } from "lucide-react"
import type { ReactNode } from "react"
import type { OrderDetail } from "@/features/orders/api/types"
import { orderSteps, type OrderStep, type PaymentTiming } from "@/features/orders/orderSteps"
import { formatDateTime, formatTime } from "@/lib/format"
import { cn } from "@/lib/utils"

export interface OrderProgressProps {
  order: OrderDetail
  /** Thời điểm trả tiền của payment-service (đơn VNPAY); thiếu thì dùng mốc dự phòng trong `timeline`. */
  payment?: PaymentTiming
  /** Nội dung đặt ngay dưới bước hiện tại (đếm ngược khi chờ xác nhận hoặc chờ thanh toán). */
  currentExtra?: ReactNode
}

/**
 * Tiến trình đơn (ảnh 08; D120, FR-006, FR-031, FR-535): năm bước (đơn COD) hoặc bảy bước (đơn VNPAY) ngang từ
 * `orderSteps`, giờ `HH:mm` giờ Việt Nam dưới bước đã qua. Đơn hủy: các bước đã qua và khối hủy (nhãn lý do, ghi chú, thời điểm).
 */
export function OrderProgress({ order, payment, currentExtra }: OrderProgressProps) {
  const { steps, cancel } = orderSteps(order, payment)
  // Số cột cố định theo loại đơn (không theo số bước còn lại): đơn hủy giữ các bước đã qua ở đúng vị trí.
  const columns = order.paymentMethod === "VNPAY" ? 7 : 5

  return (
    <div className="flex flex-col gap-5">
      {steps.length > 0 ? (
        // Đơn hủy giữ các bước đã qua ở đúng vị trí, rồi một bước cuối "Đã hủy".
        <ol className="grid" style={{ gridTemplateColumns: `repeat(${columns}, minmax(0, 1fr))` }}>
          {steps.map((step, index) => (
            <StepItem
              key={step.label}
              step={step}
              first={index === 0}
              last={!cancel && index === steps.length - 1}
              beforeCancel={cancel !== null && index === steps.length - 1}
              finished={order.status === "COMPLETED"}
              extra={step.state === "current" ? currentExtra : null}
            />
          ))}
          {cancel ? <CancelledStep at={cancel.at} first={false} /> : null}
        </ol>
      ) : null}

      {cancel ? (
        <div className="flex gap-3 rounded-control border border-border bg-muted px-4 py-3">
          <CircleX className="mt-0.5 size-5 shrink-0 text-foreground-muted" aria-hidden="true" />
          <div className="flex min-w-0 flex-col gap-1 text-sm leading-5">
            <p className="flex flex-wrap items-center gap-x-2">
              <span className="font-semibold">{cancel.reasonLabel ?? "Đơn đã hủy"}</span>
              {cancel.at ? <span className="text-foreground-muted tabular-nums">· {formatDateTime(cancel.at)}</span> : null}
            </p>
            {cancel.note ? <p className="break-words text-foreground-muted">Lý do: {cancel.note}</p> : null}
          </div>
        </div>
      ) : null}
    </div>
  )
}

function StepItem({
  step,
  first,
  last,
  beforeCancel = false,
  finished = false,
  extra,
}: {
  step: OrderStep
  first: boolean
  last: boolean
  /** Bước ngay trước bước "Đã hủy": nửa đường nối bên phải để xám. */
  beforeCancel?: boolean
  /** Đơn hoàn tất: bước hiện tại (bước cuối) vẽ dấu tích như bước đã qua. */
  finished?: boolean
  extra: ReactNode
}) {
  const reached = step.state !== "todo"
  const ticked = step.state === "done" || (finished && step.state === "current")
  return (
    <li className="relative flex flex-col items-center gap-2 text-center" aria-current={step.state === "current" ? "step" : undefined}>
      {/* Đường nối hai bên vòng tròn; nửa trái tô màu khi bước này đã tới. */}
      {first ? null : (
        <span aria-hidden="true" className={cn("absolute top-3 right-1/2 left-0 h-0.5 -translate-y-1/2", reached ? "bg-action" : "bg-border")} />
      )}
      {last ? null : (
        <span
          aria-hidden="true"
          className={cn("absolute top-3 right-0 left-1/2 h-0.5 -translate-y-1/2", step.state === "done" && !beforeCancel ? "bg-action" : "bg-border")}
        />
      )}
      <span
        className={cn(
          "relative z-10 inline-flex size-6 items-center justify-center rounded-full border-2",
          ticked && "border-action bg-action text-on-action",
          step.state === "current" && !ticked && "border-action bg-surface ring-4 ring-action-tint",
          step.state === "todo" && "border-border bg-surface"
        )}
      >
        {ticked ? <Check className="size-3.5" aria-hidden="true" strokeWidth={3} /> : null}
        {step.state === "current" && !ticked ? <span className="size-2.5 rounded-full bg-action" aria-hidden="true" /> : null}
      </span>
      <span className={cn("px-1 text-sm leading-5", step.state === "current" ? "font-semibold text-foreground" : reached ? "text-foreground" : "text-foreground-muted")}>
        {step.label}
        <span className="sr-only">{step.state === "done" ? " (đã qua)" : ticked ? " (đã xong)" : step.state === "current" ? " (hiện tại)" : " (chưa tới)"}</span>
      </span>
      {step.at ? <span className="text-xs leading-4 text-foreground-muted tabular-nums">{formatTime(step.at)}</span> : null}
      {extra}
    </li>
  )
}

/** Bước cuối của đơn hủy: dấu X đỏ, nhãn "Đã hủy", giờ hủy. */
function CancelledStep({ at, first }: { at: string | null; first: boolean }) {
  return (
    <li className="relative flex flex-col items-center gap-2 text-center" aria-current="step">
      {first ? null : <span aria-hidden="true" className="absolute top-3 right-1/2 left-0 h-0.5 -translate-y-1/2 bg-border" />}
      <span className="relative z-10 inline-flex size-6 items-center justify-center rounded-full border-2 border-destructive bg-surface text-destructive">
        <X className="size-3.5" aria-hidden="true" strokeWidth={3} />
      </span>
      <span className="px-1 text-sm leading-5 font-semibold text-destructive">Đã hủy</span>
      {at ? <span className="text-xs leading-4 text-foreground-muted tabular-nums">{formatTime(at)}</span> : null}
    </li>
  )
}
