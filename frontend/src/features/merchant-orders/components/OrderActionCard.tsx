import { CircleX, Clock } from "lucide-react"
import type { ReactNode } from "react"
import { formatCountdown } from "@/components/useCountdown"
import { Button } from "@/components/ui/button"
import type { MerchantOrderDetail, OrderAction } from "@/features/merchant-orders/api/types"
import { useConfirmCountdown } from "@/features/merchant-orders/hooks/useConfirmCountdown"
import { nextStep } from "@/features/merchant-orders/nextStep"
import { isRefunding } from "@/features/merchant-orders/pollInterval"
import type { OrderStatus } from "@/features/orders/api/types"
import { formatDateTime } from "@/lib/format"
import { MERCHANT_CANCEL_REASON_LABELS } from "@/lib/status"
import { cn } from "@/lib/utils"

export interface OrderActionCardProps {
  order: MerchantOrderDetail
  pending: OrderAction | null
  locked: boolean
  onReject: () => void
  /** Xác nhận hoặc bước kế tiếp ("Hoàn tất" được trang hỏi lại trước khi gửi). */
  onStep: (action: OrderAction) => void
}

const TODO: Partial<Record<OrderStatus, string>> = {
  CONFIRMED: "Đơn đã nhận. Bấm khi bếp bắt đầu làm món.",
  PREPARING: "Bếp đang làm món. Bấm khi món đã đưa cho người giao.",
  DELIVERING: "Đơn đang trên đường giao. Bấm khi khách đã nhận món.",
}

/** Phần nổi bật nhất của trang chi tiết: việc cần làm với đơn ở trạng thái hiện tại. */
export function OrderActionCard({ order, pending, locked, onReject, onStep }: OrderActionCardProps) {
  const next = nextStep(order.status)
  return (
    <section aria-label="Việc cần làm" className="flex items-center justify-between gap-6 rounded-card border border-border bg-surface p-6">
      {order.status === "PENDING_CONFIRMATION" ? (
        <>
          <ConfirmClock order={order} />
          <div className="flex shrink-0 gap-3">
            <Button
              variant="outline"
              className="border-destructive text-destructive hover:bg-tone-danger"
              disabled={locked}
              onClick={onReject}
            >
              Từ chối đơn
            </Button>
            <Button disabled={locked} loading={pending === "confirm"} onClick={() => onStep("confirm")}>
              Xác nhận đơn
            </Button>
          </div>
        </>
      ) : next ? (
        <>
          <p className="text-lg leading-7 font-medium">{TODO[order.status]}</p>
          <Button disabled={locked} loading={pending === next.action} onClick={() => onStep(next.action)}>
            {next.label}
          </Button>
        </>
      ) : order.status === "COMPLETED" ? (
        <Outcome title="Đơn đã hoàn tất" at={order.completedAt} />
      ) : order.status === "CANCELLED" ? (
        <Outcome title={MERCHANT_CANCEL_REASON_LABELS[order.cancelReason ?? ""] ?? "Đơn đã hủy"} at={order.cancelledAt} icon={<CircleX className="size-6 shrink-0 text-foreground-muted" aria-hidden="true" />}>
          {order.cancelNote ? <p className="text-base leading-6 break-words">Lý do: {order.cancelNote}</p> : null}
          {isRefunding(order) ? <p className="text-base leading-6 font-medium">Đang hoàn tiền cho khách</p> : null}
          {order.paymentMethod === "VNPAY" && order.paymentStatus === "REFUNDED" ? (
            <p className="text-base leading-6 font-medium">Đã hoàn tiền cho khách</p>
          ) : null}
        </Outcome>
      ) : (
        <p className="text-lg leading-7 font-medium">Khách chưa thanh toán. Đơn chưa cần xử lý.</p>
      )}
    </section>
  )
}

function ConfirmClock({ order }: { order: MerchantOrderDetail }) {
  const { seconds, urgent, expired } = useConfirmCountdown(order.confirmRemainingSeconds, order.receivedAt)
  if (expired) {
    return <p className="text-lg leading-7 font-semibold text-tone-danger-foreground">Đã quá hạn. Đơn sắp tự hủy.</p>
  }
  return (
    <div className="flex flex-col gap-1">
      <p
        role="timer"
        className={cn(
          "inline-flex items-center gap-3 text-3xl leading-9 font-bold tabular-nums",
          urgent ? "text-tone-danger-foreground" : "text-tone-warning-foreground"
        )}
      >
        <Clock className="size-7 shrink-0" aria-hidden="true" />
        <span>{formatCountdown(seconds)}</span>
      </p>
      <p className="text-base leading-6 text-foreground-muted">Còn lại để xác nhận. Quá hạn, đơn sẽ tự hủy.</p>
    </div>
  )
}

function Outcome({ title, at, icon, children }: { title: string; at: string | null; icon?: ReactNode; children?: ReactNode }) {
  return (
    <div className="flex min-w-0 gap-3">
      {icon}
      <div className="flex min-w-0 flex-col gap-1">
        <p className="text-lg leading-7 font-semibold">{title}</p>
        {at ? <p className="text-sm leading-5 text-foreground-muted tabular-nums">{formatDateTime(at)}</p> : null}
        {children}
      </div>
    </div>
  )
}
