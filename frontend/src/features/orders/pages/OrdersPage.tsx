import { ChevronRight, CircleX, ReceiptText } from "lucide-react"
import { useState } from "react"
import { Link, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Pagination } from "@/components/Pagination"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { OrderSummary } from "@/features/orders/api/types"
import { CancelOrderDialog } from "@/features/orders/components/CancelOrderDialog"
import { useCancelOrder } from "@/features/orders/hooks/useCancelOrder"
import { useOrders } from "@/features/orders/hooks/useOrders"
import {
  ORDER_FILTER_STATUSES,
  parseOrdersParams,
  toOrdersSearch,
  withStatus,
  type OrderFilterStatus,
} from "@/features/orders/ordersParams"
import { PayButton } from "@/features/payments/components/PayButton"
import { PaymentCountdown } from "@/features/payments/components/PaymentCountdown"
import { LIST_POLL_MS } from "@/features/payments/constants"
import { isPreparing } from "@/features/payments/api/types"
import { usePayment } from "@/features/payments/hooks/usePayment"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"
import { formatDateTime, formatMoney } from "@/lib/format"
import { getStatusInfo } from "@/lib/status"
import { cn } from "@/lib/utils"

/**
 * `/don-hang` (ảnh 07; FR-004, FR-008, FR-009, FR-030; US3 kịch bản 1–3). Bộ lọc và trang trên URL (D107).
 * Danh sách làm mới 5 giây CHỈ khi trang có đơn chờ thanh toán (012, D173; điều chỉnh FR-034 của 009). Mỗi mục không có ảnh nhỏ.
 * Hàng đơn VNPAY chờ thanh toán (FR-531–FR-533) nổi bật, có đồng hồ, "Hủy đơn" và "Thanh toán"; chỉ hàng đó gọi payment-service.
 */
export function OrdersPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const params = parseOrdersParams(searchParams)
  const orders = useOrders(params)
  const data = orders.data

  function selectStatus(status: OrderFilterStatus | null) {
    setSearchParams(toOrdersSearch(withStatus(params, status)))
  }

  function changePage(page: number) {
    setSearchParams(toOrdersSearch({ ...params, page }))
    window.scrollTo({ top: 0 })
  }

  return (
    <section className="flex flex-col gap-6">
      <h1 className="text-3xl leading-9 font-bold tracking-tight">Đơn của tôi</h1>

      <ul className="flex flex-wrap gap-2" aria-label="Lọc theo trạng thái">
        <li>
          <FilterChip label="Tất cả" active={params.status === null} onClick={() => selectStatus(null)} />
        </li>
        {ORDER_FILTER_STATUSES.map((status) => (
          <li key={status}>
            <FilterChip
              label={getStatusInfo("order", status).label}
              active={params.status === status}
              onClick={() => selectStatus(status)}
            />
          </li>
        ))}
      </ul>

      {orders.isError && !data ? (
        <div className="rounded-card border border-border bg-surface">
          <ErrorState
            title="Không tải được đơn"
            message={
              orders.error instanceof ApiError
                ? commerceErrorMessage(orders.error, "browse")
                : "Không tải được danh sách đơn, vui lòng thử lại"
            }
            traceId={orders.error instanceof ApiError ? orders.error.traceId : undefined}
            onRetry={() => void orders.refetch()}
            className="max-w-md items-center py-10 text-center"
          />
        </div>
      ) : !data ? (
        <OrdersSkeleton />
      ) : data.content.length === 0 ? (
        <div className="rounded-card border border-border bg-surface">
          {params.page > 1 && data.totalElements > 0 ? (
            <EmptyState
              icon={ReceiptText}
              title="Không có trang này"
              description={`Danh sách chỉ có ${data.totalPages} trang.`}
              action={<Button onClick={() => changePage(1)}>Về trang 1</Button>}
            />
          ) : params.status ? (
            <EmptyState
              icon={ReceiptText}
              title="Không có đơn ở trạng thái này"
              action={<Button onClick={() => selectStatus(null)}>Xem tất cả</Button>}
            />
          ) : (
            <EmptyState
              icon={ReceiptText}
              title="Bạn chưa có đơn nào"
              description="Chọn một quán và đặt món, đơn sẽ hiện ở đây."
              action={
                <Button asChild>
                  <Link to="/">Xem quán</Link>
                </Button>
              }
            />
          )}
        </div>
      ) : (
        <>
          <ul className="flex flex-col gap-3" aria-busy={orders.isPlaceholderData || undefined}>
            {data.content.map((order) => (
              <li key={order.id}>
                {order.status === "PENDING_PAYMENT" && order.paymentMethod === "VNPAY" ? (
                  <PendingPaymentRow order={order} onStale={() => void orders.refetch()} />
                ) : (
                  <OrderRow order={order} />
                )}
              </li>
            ))}
          </ul>
          <Pagination page={params.page} totalPages={data.totalPages} onPageChange={changePage} className="mt-2" />
        </>
      )}
    </section>
  )
}

function FilterChip({ label, active, onClick }: { label: string; active: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        "flex h-10 items-center rounded-full border px-4 text-sm leading-5 font-medium whitespace-nowrap transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring",
        active ? "border-action bg-action text-on-action" : "border-border bg-surface text-foreground hover:bg-background"
      )}
    >
      {label}
    </button>
  )
}

function OrderRow({ order }: { order: OrderSummary }) {
  return (
    <article className="flex items-center justify-between gap-6 rounded-card border border-border bg-surface px-5 py-3.5">
      <div className="flex min-w-0 flex-col gap-0.5">
        <h2 className="truncate text-base leading-6 font-semibold">{order.restaurantName}</h2>
        <p className="text-sm leading-5 text-foreground-muted tabular-nums">
          {order.orderCode} · {formatDateTime(order.createdAt)} · {order.itemCount} món
        </p>
        <div className="mt-1.5 flex items-center gap-3">
          <StatusBadge domain="order" value={order.status} />
          <span className="text-base leading-6 font-bold tabular-nums">{formatMoney(order.totalAmount)}</span>
        </div>
      </div>
      <Button asChild variant="outline" className="shrink-0">
        <Link to={`/don-hang/${order.id}`}>
          Xem chi tiết
          <span className="sr-only"> đơn {order.orderCode}</span>
          <ChevronRight aria-hidden="true" />
        </Link>
      </Button>
    </article>
  )
}

/**
 * Hàng đơn VNPAY đang chờ thanh toán (FR-531–FR-533, FR-536, D173). Chỉ hàng này gọi payment-service
 * (`usePayment` 5 giây, không thử lại). Số giây còn lại chỉ lấy từ `paymentRemainingSeconds` của server.
 */
function PendingPaymentRow({ order, onStale }: { order: OrderSummary; onStale: () => void }) {
  const payment = usePayment(order.id, { pollMs: LIST_POLL_MS, retry: false, pollUntilLoaded: true })
  const cancel = useCancelOrder(order.id)
  const [dialogOpen, setDialogOpen] = useState(false)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  /** Số giây của server mà đồng hồ đã đếm về 0 trong lúc xem (không dùng giờ máy khách để quyết hạn). */
  const [expiredFor, setExpiredFor] = useState<number | null>(null)

  const view = payment.data && !isPreparing(payment.data) ? payment.data : undefined
  // PREPARING (chưa có bản ghi thanh toán) cũng là "đang tải": chưa biết hạn nên không để trống (D175).
  const loading = (payment.data === undefined && !payment.isError) || (payment.data !== undefined && isPreparing(payment.data))
  const remaining = view?.paymentRemainingSeconds ?? null
  const expired = remaining !== null && (remaining === 0 || expiredFor === remaining)
  const canPay = view !== undefined && view.paymentStatus === "PENDING" && !expired

  function openDialog() {
    cancel.reset()
    setDialogError(undefined)
    setDialogOpen(true)
  }

  function confirmCancel(reason?: string) {
    setDialogError(undefined)
    cancel.mutate(reason, {
      onSuccess: () => setDialogOpen(false),
      onError: (raw) => setDialogError(commerceErrorMessage(normalizeAxiosError(raw), "cancelOrder")),
    })
  }

  return (
    <article className="flex items-center justify-between gap-6 rounded-card border border-action bg-action-tint px-5 py-3.5">
      <div className="flex min-w-0 flex-col gap-0.5">
        <h2 className="truncate text-base leading-6 font-semibold">{order.restaurantName}</h2>
        <p className="text-sm leading-5 text-foreground-muted tabular-nums">
          {order.orderCode} · {formatDateTime(order.createdAt)} · {order.itemCount} món
        </p>
        <div className="mt-1.5 flex flex-wrap items-center gap-3">
          <StatusBadge domain="order" value={order.status} />
          <span className="text-base leading-6 font-bold tabular-nums">{formatMoney(order.totalAmount)}</span>
        </div>
        <div className="mt-1.5">
          {loading ? (
            <p className="text-sm leading-5 text-foreground-muted">Đang tải hạn thanh toán…</p>
          ) : view ? (
            remaining !== null ? (
              <PaymentCountdown remainingSeconds={remaining} variant="inline" onExpire={() => setExpiredFor(remaining)} />
            ) : null
          ) : payment.data === undefined ? (
            <p className="text-sm leading-5 text-foreground-muted">Chưa tải được hạn thanh toán</p>
          ) : null}
        </div>
      </div>
      <div className="flex shrink-0 items-center gap-2">
        <Button asChild variant="outline">
          <Link to={`/don-hang/${order.id}`}>
            Xem chi tiết
            <span className="sr-only"> đơn {order.orderCode}</span>
            <ChevronRight aria-hidden="true" />
          </Link>
        </Button>
        <Button variant="outline" className="border-destructive text-destructive hover:bg-tone-danger" onClick={openDialog}>
          <CircleX aria-hidden="true" />
          Hủy đơn
        </Button>
        {canPay ? <PayButton orderId={order.id} amount={view.amount} variant="inline" onStale={onStale} /> : null}
      </div>
      <CancelOrderDialog
        open={dialogOpen}
        onOpenChange={(open) => {
          if (!cancel.isPending) setDialogOpen(open)
        }}
        orderCode={order.orderCode}
        pending={cancel.isPending}
        error={dialogError}
        awaitingPayment
        onConfirm={confirmCancel}
      />
    </article>
  )
}

function OrdersSkeleton() {
  return (
    <div className="flex flex-col gap-3" aria-busy="true" aria-label="Đang tải đơn">
      {Array.from({ length: 5 }, (_, index) => (
        <div key={index} className="flex items-center justify-between gap-6 rounded-card border border-border bg-surface px-5 py-3.5">
          <div className="flex flex-1 flex-col gap-1.5">
            <Skeleton className="h-6 w-56" />
            <Skeleton className="h-4 w-72" />
            <Skeleton className="h-6 w-44" />
          </div>
          <Skeleton className="h-11 w-40" />
        </div>
      ))}
    </div>
  )
}
