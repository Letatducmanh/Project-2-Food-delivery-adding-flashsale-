import { useState } from "react"
import { Link } from "react-router"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { actionNotice, isOrderMoved, type ActionNotice } from "@/features/merchant-orders/actionNotice"
import type { MerchantOrderDetail, MerchantOrderSummary } from "@/features/merchant-orders/api/types"
import { CompleteOrderDialog } from "@/features/merchant-orders/components/CompleteOrderDialog"
import { useOrderAction } from "@/features/merchant-orders/hooks/useOrderAction"
import { merchantOrderPath } from "@/features/merchant-orders/merchantOrdersParams"
import { nextStep } from "@/features/merchant-orders/nextStep"
import { shortPaymentMethod } from "@/features/merchant-orders/paymentMethod"
import { formatDateTime, formatMoney } from "@/lib/format"

export interface InProgressOrderCardProps {
  order: MerchantOrderSummary
  /** Bắt đầu một thao tác mới: trang xóa thông báo cũ. */
  onStart: () => void
  onDone: (order: MerchantOrderDetail) => void
  onNotice: (order: MerchantOrderSummary, notice: ActionNotice) => void
}

/** Một đơn đang xử lý và nút bước kế tiếp. Các cột bên phải rộng cố định để thẳng hàng giữa các thẻ. */
export function InProgressOrderCard({ order, onStart, onDone, onNotice }: InProgressOrderCardProps) {
  const [dialogOpen, setDialogOpen] = useState(false)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  const { run, pending, locked } = useOrderAction(order, {
    onDone: (updated) => {
      setDialogOpen(false)
      onDone(updated)
    },
    onFailed: (error, action) => {
      const notice = actionNotice(error)
      if (action === "complete" && !isOrderMoved(error)) {
        setDialogError(notice.text)
        return
      }
      setDialogOpen(false)
      onNotice(order, notice)
    },
  })
  const next = nextStep(order.status)

  function start() {
    if (next === null) return
    onStart()
    setDialogError(undefined)
    if (next.action === "complete") setDialogOpen(true)
    else run(next.action)
  }

  return (
    <article className="flex items-center gap-6 rounded-card border border-border bg-surface px-6 py-5">
      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <div className="flex items-center gap-3">
          <h2 className="text-2xl leading-8 font-semibold tabular-nums">{order.orderCode}</h2>
          <StatusBadge domain="order" value={order.status} />
        </div>
        <p className="truncate text-sm leading-5 text-foreground-muted tabular-nums" title={order.recipientName}>
          {formatDateTime(order.createdAt)} · {order.itemCount} món · {order.recipientName}
        </p>
      </div>
      <div className="flex shrink-0 flex-col items-end">
        <p className="text-2xl leading-8 font-semibold tabular-nums">{formatMoney(order.totalAmount)}</p>
        <p className="text-sm leading-5 text-foreground-muted">{shortPaymentMethod(order.paymentMethod)}</p>
      </div>
      <div className="flex shrink-0 items-center gap-3">
        <Button asChild variant="outline">
          <Link to={merchantOrderPath(order.id)}>
            Xem chi tiết
            <span className="sr-only"> đơn {order.orderCode}</span>
          </Link>
        </Button>
        <div className="w-44">
          {next ? (
            <Button className="w-full" disabled={locked} loading={pending !== null} onClick={start}>
              {next.label}
              <span className="sr-only"> đơn {order.orderCode}</span>
            </Button>
          ) : null}
        </div>
      </div>
      <CompleteOrderDialog
        open={dialogOpen && order.status === "DELIVERING"}
        onOpenChange={setDialogOpen}
        order={order}
        pending={pending === "complete"}
        error={dialogError}
        onConfirm={() => {
          setDialogError(undefined)
          run("complete")
        }}
      />
    </article>
  )
}
