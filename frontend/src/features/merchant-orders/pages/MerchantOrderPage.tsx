import { ChevronRight, SearchX } from "lucide-react"
import { useState, type ReactNode } from "react"
import { Link, useParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { OrderTotals } from "@/features/cart/components/OrderTotals"
import { actionNotice, isOrderMoved, type ActionNotice } from "@/features/merchant-orders/actionNotice"
import type { MerchantOrderDetail, OrderAction } from "@/features/merchant-orders/api/types"
import { ActionNoticeAlert } from "@/features/merchant-orders/components/ActionNoticeAlert"
import { CompleteOrderDialog } from "@/features/merchant-orders/components/CompleteOrderDialog"
import { OrderActionCard } from "@/features/merchant-orders/components/OrderActionCard"
import { OrderHistoryList } from "@/features/merchant-orders/components/OrderHistoryList"
import { RejectOrderDialog } from "@/features/merchant-orders/components/RejectOrderDialog"
import { useMerchantOrder } from "@/features/merchant-orders/hooks/useMerchantOrders"
import { useOrderAction } from "@/features/merchant-orders/hooks/useOrderAction"
import { merchantOrdersPath, parseMerchantOrderId, tabOfStatus } from "@/features/merchant-orders/merchantOrdersParams"
import { orderHistory } from "@/features/merchant-orders/orderHistory"
import type { OrderItem, OrderStatus } from "@/features/orders/api/types"
import { commerceErrorMessage, orderMovedMessage } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"
import { formatDateTime, formatMoney } from "@/lib/format"
import { gatewayUrl } from "@/lib/imageUrls"

/** Không có đơn (404) và đơn của quán khác (403) hiện như nhau. */
function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 404 || error.status === 403)
}

/** `/nha-hang/don-hang/:id` (017): việc cần làm, món, nơi giao và lịch sử của một đơn, xem được ở mọi trạng thái. */
export function MerchantOrderPage() {
  const { id: rawId } = useParams()
  const id = parseMerchantOrderId(rawId)
  const query = useMerchantOrder(id)
  const order = query.data

  if (order) return <OrderView key={order.id} order={order} refreshFailed={query.isError} />
  if (id === null || isNotFound(query.error)) return <OrderNotFound />
  if (!query.isError) return <OrderSkeleton />
  const error = normalizeAxiosError(query.error)
  return (
    <div className="rounded-card border border-border bg-surface">
      <ErrorState
        title="Không tải được đơn"
        message={commerceErrorMessage(error, "browse")}
        traceId={error.traceId}
        onRetry={() => void query.refetch()}
        className="max-w-md items-center py-10 text-center"
      />
    </div>
  )
}

type OpenDialog = "reject" | "complete"

/** Trạng thái mà hộp thoại còn ý nghĩa; đơn rời trạng thái này thì hộp thoại tự đóng. */
const DIALOG_STATUS: Record<OpenDialog, OrderStatus> = { reject: "PENDING_CONFIRMATION", complete: "DELIVERING" }

function OrderView({ order, refreshFailed }: { order: MerchantOrderDetail; refreshFailed: boolean }) {
  const [dialog, setDialog] = useState<OpenDialog | null>(null)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  const [notice, setNotice] = useState<ActionNotice | null>(null)
  const { run, pending, locked } = useOrderAction(order, {
    onDone: () => setDialog(null),
    onFailed: (error, action) => {
      const result = actionNotice(error)
      if ((action === "reject" || action === "complete") && !isOrderMoved(error)) {
        setDialogError(result.text)
        return
      }
      setDialog(null)
      setNotice(result)
    },
  })

  // Đơn đổi trạng thái khi hộp thoại đang mở (tự hủy, khách hủy, tab khác): đóng và báo (điều chỉnh state khi render).
  if (dialog !== null && pending === null && order.status !== DIALOG_STATUS[dialog]) {
    setDialog(null)
    setNotice({ tone: "info", text: orderMovedMessage(order.status) })
  }

  function openDialog(next: OpenDialog) {
    setNotice(null)
    setDialogError(undefined)
    setDialog(next)
  }

  function send(action: OrderAction, reason?: string) {
    setNotice(null)
    setDialogError(undefined)
    run(action, reason)
  }

  /** Đơn đã xong hoặc đã hủy: bếp không còn gì phải làm. */
  const closed = order.status === "COMPLETED" || order.status === "CANCELLED"

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-col gap-3">
        <nav aria-label="Đường dẫn">
          <ol className="flex items-center gap-1.5 text-sm leading-5 text-foreground-muted">
            <li>
              <Link to={merchantOrdersPath(tabOfStatus(order.status))} className="hover:text-foreground hover:underline">
                Đơn hàng
              </Link>
            </li>
            <li aria-hidden="true">
              <ChevronRight className="size-4" />
            </li>
            <li aria-current="page" className="text-foreground">
              {order.orderCode}
            </li>
          </ol>
        </nav>
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="text-3xl leading-9 font-bold tracking-tight">Đơn {order.orderCode}</h1>
          <StatusBadge domain="order" value={order.status} />
        </div>
        <p className="text-base leading-6 text-foreground-muted tabular-nums">Đặt lúc {formatDateTime(order.createdAt)}</p>
      </div>

      {notice ? <ActionNoticeAlert notice={notice} /> : null}
      {refreshFailed ? (
        <p role="status" className="text-sm leading-5 text-foreground-muted">
          Chưa cập nhật được đơn, sẽ tự thử lại.
        </p>
      ) : null}

      <OrderActionCard
        order={order}
        pending={pending}
        locked={locked}
        onReject={() => openDialog("reject")}
        onStep={(action) => (action === "complete" ? openDialog("complete") : send(action))}
      />

      <div className="grid grid-cols-[minmax(0,1fr)_360px] items-start gap-6">
        <Card title={closed ? "Món trong đơn" : "Món cần làm"}>
          <ul className="flex flex-col gap-5">
            {order.items.map((item, index) => (
              <DishLine key={`${item.dishId}-${index}`} item={item} />
            ))}
          </ul>
          <OrderTotals
            subtotal={order.subtotal}
            shippingFee={order.shippingFee}
            total={order.totalAmount}
            className="mt-5 border-t border-border pt-5"
          />
          <PaymentLine order={order} />
        </Card>
        <div className="flex flex-col gap-6">
          <Card title="Giao tới">
            <div className="flex flex-col gap-1 text-base leading-6 break-words">
              <p className="font-semibold">{order.recipient.name}</p>
              <p className="tabular-nums">{order.recipient.phone}</p>
              <p>{[order.delivery.street, order.delivery.ward, order.delivery.province].join(", ")}</p>
              {order.delivery.note ? <p className="mt-1 text-sm leading-5 text-foreground-muted">Ghi chú: {order.delivery.note}</p> : null}
            </div>
          </Card>
          <Card title="Lịch sử">
            <OrderHistoryList rows={orderHistory(order)} />
          </Card>
        </div>
      </div>

      <RejectOrderDialog
        open={dialog === "reject"}
        onOpenChange={(open) => (open ? undefined : setDialog(null))}
        order={order}
        pending={pending === "reject"}
        error={dialogError}
        onConfirm={(reason) => send("reject", reason)}
      />
      <CompleteOrderDialog
        open={dialog === "complete"}
        onOpenChange={(open) => (open ? undefined : setDialog(null))}
        order={order}
        pending={pending === "complete"}
        error={dialogError}
        onConfirm={() => send("complete")}
      />
    </section>
  )
}

/** Một dòng món. Ghi chú của khách phải đập vào mắt người làm bếp. */
function DishLine({ item }: { item: OrderItem }) {
  return (
    <li className="flex items-start gap-4">
      <ImageWithFallback src={gatewayUrl(item.imageUrl)} alt={item.name} className="size-20 shrink-0 rounded-control" />
      <div className="flex min-w-0 flex-1 flex-col items-start gap-2 pt-1">
        <p className="text-lg leading-7 break-words">
          <span className="font-bold tabular-nums">{item.quantity} ×</span> <span className="font-medium">{item.name}</span>
        </p>
        {item.note ? (
          <p className="max-w-full rounded-badge bg-tone-warning px-2.5 py-1 text-base leading-6 font-medium break-words text-tone-warning-foreground">
            Ghi chú: {item.note}
          </p>
        ) : null}
      </div>
      <p className="shrink-0 pt-1 text-lg leading-7 font-semibold tabular-nums">{formatMoney(item.lineTotal)}</p>
    </li>
  )
}

function codLine(status: OrderStatus): string {
  if (status === "COMPLETED") return "COD · đã thu tiền"
  return status === "CANCELLED" ? "COD" : "COD · thu tiền khi giao"
}

function PaymentLine({ order }: { order: MerchantOrderDetail }) {
  if (order.paymentMethod === "COD") {
    return <p className="mt-3 text-base leading-6 text-foreground-muted">{codLine(order.status)}</p>
  }
  return (
    <p className="mt-3 flex items-center gap-2 text-base leading-6 text-foreground-muted">
      VNPay
      <StatusBadge domain="orderPayment" value={order.paymentStatus} />
    </p>
  )
}

function Card({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="rounded-card border border-border bg-surface p-6" aria-label={title}>
      <h2 className="mb-4 text-xl leading-7 font-semibold">{title}</h2>
      {children}
    </section>
  )
}

function OrderNotFound() {
  return (
    <div className="rounded-card border border-border bg-surface">
      <h1 className="sr-only">Không tìm thấy đơn</h1>
      <EmptyState
        icon={SearchX}
        title="Không tìm thấy đơn này trong quán của bạn."
        action={
          <Button asChild variant="outline">
            <Link to={merchantOrdersPath("pending")}>Về danh sách đơn</Link>
          </Button>
        }
      />
    </div>
  )
}

function OrderSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải đơn" className="flex flex-col gap-6">
      <div className="flex flex-col gap-3">
        <Skeleton className="h-5 w-48" />
        <Skeleton className="h-9 w-80" />
        <Skeleton className="h-6 w-56" />
      </div>
      <Skeleton className="h-28 w-full rounded-card" />
      <div className="grid grid-cols-[minmax(0,1fr)_360px] items-start gap-6">
        <Skeleton className="h-80 rounded-card" />
        <Skeleton className="h-64 rounded-card" />
      </div>
    </div>
  )
}
