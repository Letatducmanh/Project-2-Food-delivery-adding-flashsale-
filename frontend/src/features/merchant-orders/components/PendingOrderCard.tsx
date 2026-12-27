import { Clock } from "lucide-react"
import { Link } from "react-router"
import { formatCountdown } from "@/components/useCountdown"
import { Button } from "@/components/ui/button"
import type { MerchantOrderSummary } from "@/features/merchant-orders/api/types"
import { shortPaymentMethod } from "@/features/merchant-orders/paymentMethod"
import { useConfirmCountdown } from "@/features/merchant-orders/hooks/useConfirmCountdown"
import { merchantOrderPath } from "@/features/merchant-orders/merchantOrdersParams"
import { formatDateTime, formatMoney } from "@/lib/format"
import { cn } from "@/lib/utils"

/** Một đơn chờ xác nhận. Cả thẻ đổi kiểu đúng lúc đồng hồ qua mốc gấp. */
export function PendingOrderCard({ order, receivedAt }: { order: MerchantOrderSummary; receivedAt: number }) {
  const { seconds, urgent, expired } = useConfirmCountdown(order.confirmRemainingSeconds, receivedAt)
  return (
    <article
      className={cn(
        "grid grid-cols-[1fr_auto_1fr] gap-x-6 rounded-card border px-6 py-5",
        urgent ? "border-action bg-action-tint" : "border-border bg-surface"
      )}
    >
      <div className="flex min-w-0 flex-col">
        <h2 className="text-2xl leading-8 font-semibold tabular-nums">{order.orderCode}</h2>
        <p className="text-sm leading-5 text-foreground-muted tabular-nums">
          {formatDateTime(order.createdAt)} · {order.itemCount} món
        </p>
        <p className="mt-auto truncate pt-4 text-base leading-6" title={order.recipientName}>
          {order.recipientName}
        </p>
      </div>
      <p
        role="timer"
        className={cn(
          "inline-flex h-8 items-center gap-1.5 self-start rounded-full px-3 text-sm leading-5 font-medium whitespace-nowrap tabular-nums",
          urgent ? "bg-tone-danger text-tone-danger-foreground" : "bg-tone-warning text-tone-warning-foreground"
        )}
      >
        <Clock className="size-4 shrink-0" aria-hidden="true" />
        <span>{expired ? "Đã quá hạn, sắp tự hủy" : `Còn ${formatCountdown(seconds)}`}</span>
      </p>
      <div className="flex flex-col items-end">
        <p className="text-2xl leading-8 font-semibold tabular-nums">{formatMoney(order.totalAmount)}</p>
        <p className="text-sm leading-5 text-foreground-muted">{shortPaymentMethod(order.paymentMethod)}</p>
        <Button asChild className="mt-3">
          <Link to={merchantOrderPath(order.id)}>
            Xem và xác nhận
            <span className="sr-only"> đơn {order.orderCode}</span>
          </Link>
        </Button>
      </div>
    </article>
  )
}
