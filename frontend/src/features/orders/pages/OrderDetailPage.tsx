import { useEffect, useRef, useState, type ReactNode } from "react"
import { ChevronRight, CircleCheck, CircleX, RefreshCw, SearchX, TriangleAlert } from "lucide-react"
import { Link, useParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { StatusBadge } from "@/components/StatusBadge"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { OrderTotals } from "@/features/cart/components/OrderTotals"
import type { OrderDetail } from "@/features/orders/api/types"
import { CancelOrderDialog } from "@/features/orders/components/CancelOrderDialog"
import { ConfirmCountdown } from "@/features/orders/components/ConfirmCountdown"
import { OrderProgress } from "@/features/orders/components/OrderProgress"
import { useCancelOrder } from "@/features/orders/hooks/useCancelOrder"
import { useOrderDetail } from "@/features/orders/hooks/useOrderDetail"
import { paymentLine } from "@/features/orders/paymentLine"
import { ORDER_POLL_MS, orderPollInterval } from "@/features/orders/pollInterval"
import { isPreparing } from "@/features/payments/api/types"
import { PayButton } from "@/features/payments/components/PayButton"
import { PaymentCountdown } from "@/features/payments/components/PaymentCountdown"
import { RefundCard } from "@/features/payments/components/RefundCard"
import { usePayment } from "@/features/payments/hooks/usePayment"
import { notCharged as paymentNotCharged, refundView, shouldPollRefund } from "@/features/payments/refundView"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"
import { formatDateTime, formatMoney } from "@/lib/format"

/** Mã đơn trên URL: số nguyên dương (an toàn trong JavaScript); sai → `null`, không gọi server. */
function parseOrderId(raw: string | undefined): number | null {
  if (!raw || !/^[1-9]\d{0,15}$/.test(raw)) return null
  const id = Number(raw)
  return Number.isSafeInteger(id) ? id : null
}

/** Đơn không có, hoặc là đơn của người khác: server trả `404 ORDER_NOT_FOUND` như nhau (FR-035). */
function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 404 || error.code === "ORDER_NOT_FOUND")
}

/**
 * `/don-hang/:id` (ảnh 08; FR-004, FR-006, FR-031–FR-035; US3 kịch bản 4–12). Tiến trình, đếm ngược do server tính,
 * tự làm mới 5 giây khi đơn chưa ở trạng thái cuối (`useOrderDetail`), hủy đơn khi còn chờ quán xác nhận.
 * Mọi số tiền và số giây đều lấy từ server; trang không tự cộng trừ.
 * Đơn VNPAY (012, FR-531–FR-537): bảy bước, đồng hồ hạn thanh toán, "Thanh toán" và "Hủy đơn" khi chờ thanh toán. Chỉ đơn VNPAY
 * gọi payment-service; đơn COD không đổi gì.
 */
export function OrderDetailPage() {
  const { id: rawId } = useParams()
  const id = parseOrderId(rawId)
  const detail = useOrderDetail(id)
  const order = detail.data

  if (id === null || (!order && isNotFound(detail.error))) return <OrderNotFound />

  if (!order) {
    if (detail.isError) {
      const error = detail.error
      return (
        <div className="rounded-card border border-border bg-surface">
          <ErrorState
            title="Không tải được đơn"
            message={error instanceof ApiError ? commerceErrorMessage(error, "browse") : "Không tải được đơn, vui lòng thử lại"}
            traceId={error instanceof ApiError ? error.traceId : undefined}
            onRetry={() => void detail.refetch()}
            className="max-w-md items-center py-10 text-center"
          />
        </div>
      )
    }
    return <OrderDetailSkeleton />
  }

  // Lỗi khi làm mới định kỳ: giữ dữ liệu đang có, báo nhỏ, lần sau tự thử lại.
  return <OrderDetailView key={order.id} order={order} refreshFailed={detail.isError} onRefresh={() => void detail.refetch()} />
}

function OrderDetailView({ order, refreshFailed, onRefresh }: { order: OrderDetail; refreshFailed: boolean; onRefresh: () => void }) {
  const cancel = useCancelOrder(order.id)
  const [dialogOpen, setDialogOpen] = useState(false)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  const [conflict, setConflict] = useState<string | null>(null)
  const [cancelled, setCancelled] = useState(false)

  const pending = order.status === "PENDING_CONFIRMATION"
  const awaitingPayment = order.status === "PENDING_PAYMENT"
  const isVnpay = order.paymentMethod === "VNPAY"
  // Chỉ đơn VNPAY gọi payment-service (FR-514). Khi chờ thanh toán thì làm mới 5 giây để đồng hồ neo lại (D174).
  // Đơn VNPAY đã hủy: cần payments để biết có phải hoàn tiền không (FR-552, D176); làm mới cả khi đơn đã ở trạng thái cuối.
  const refundRelevant = isVnpay && order.status === "CANCELLED"
  // Khi chờ thanh toán hoặc đơn đã hủy mà chưa có dữ liệu (kể cả lần đầu lỗi) thì hỏi lại theo chu kỳ, khách khỏi tải lại trang (D175).
  // Theo dõi hoàn tiền: hỏi tiếp khi lệnh hoàn còn `pending`, dừng ở `success`, `failed`, hoặc khi tab ẩn (FR-554).
  const payment = usePayment(isVnpay ? order.id : null, {
    pollMs: awaitingPayment || refundRelevant ? ORDER_POLL_MS : undefined,
    retry: false,
    pollUntilLoaded: awaitingPayment || refundRelevant,
    alsoPollWhile: (data) => shouldPollRefund(order, data),
  })
  const paymentView = payment.data && !isPreparing(payment.data) ? payment.data : undefined
  const remaining = paymentView?.paymentRemainingSeconds ?? null
  // Đang tải hoặc PREPARING (chưa có bản ghi): chưa biết hạn, hiện cùng một dòng, không để trống (D175).
  const paymentLoading = (payment.data === undefined && !payment.isError) || (payment.data !== undefined && isPreparing(payment.data))
  /** Số giây của server mà đồng hồ đã đếm về 0 trong lúc xem (không dùng giờ máy khách để quyết hạn). */
  const [expiredFor, setExpiredFor] = useState<number | null>(null)
  const expired = remaining !== null && (remaining === 0 || expiredFor === remaining)
  const canPay = awaitingPayment && paymentView !== undefined && paymentView.paymentStatus === "PENDING" && !expired
  /** Chỉ khẳng định "chưa bị trừ tiền" khi payment-service xác nhận chưa nhận tiền (FR-537); lỗi hay thiếu dữ liệu thì im lặng. */
  const notCharged =
    order.status === "CANCELLED" &&
    (order.cancelReason === "PAYMENT_FAILED" || order.cancelReason === "PAYMENT_TIMEOUT") &&
    paymentView !== undefined &&
    (paymentView.paymentStatus === "FAILED" || paymentView.paymentStatus === "CANCELLED") &&
    paymentView.paidAt === null &&
    paymentView.refund === null
  const refund = refundView(order, payment.data)
  /** Lỗi 4xx (trừ 408, 429) không tự khỏi (ví dụ chưa từng có thanh toán): không nói "sẽ thử lại". */
  const errorStatus = payment.error instanceof ApiError ? (payment.error.status ?? 0) : 0
  const permanentPaymentError = errorStatus >= 400 && errorStatus < 500 && errorStatus !== 408 && errorStatus !== 429
  const refundLoadError = refundRelevant && payment.data === undefined && payment.isError && !permanentPaymentError
  /** Đơn hủy khác (khách hủy khi chưa trả, quán từ chối...): payments xác nhận chưa nhận tiền thì nói rõ, không có khối hoàn tiền. */
  const notChargedOther =
    refundRelevant &&
    !notCharged &&
    order.cancelReason !== "PAYMENT_FAILED" &&
    order.cancelReason !== "PAYMENT_TIMEOUT" &&
    refund.kind === "none" &&
    paymentNotCharged(payment.data)
  const polling = orderPollInterval(order.status) !== false
  // Đơn VNPAY tự sang trạng thái cuối khi khách đang xem (hết hạn thanh toán, quán không xác nhận...): hỏi lại payments đúng một lần
  // ngay lúc đó để câu "chưa bị trừ tiền" và khối "Hoàn tiền" hiện ra mà không chờ nhịp sau hay tải lại trang. Không thêm vòng thăm dò:
  // nhịp 5 giây vẫn do `pollMs` và `alsoPollWhile` ở trên quyết. Mở trang khi đơn đã cuối thì không hỏi thêm (đã có lần tải đầu).
  const orderIsFinal = !polling
  const wasFinal = useRef(orderIsFinal)
  const refetchPayment = payment.refetch
  useEffect(() => {
    if (orderIsFinal && !wasFinal.current && isVnpay) void refetchPayment()
    wasFinal.current = orderIsFinal
  }, [orderIsFinal, isVnpay, refetchPayment])

  function openDialog() {
    cancel.reset()
    setDialogError(undefined)
    setConflict(null)
    setDialogOpen(true)
  }

  function confirmCancel(reason?: string) {
    setDialogError(undefined)
    cancel.mutate(reason, {
      onSuccess: () => {
        setDialogOpen(false)
        setCancelled(true)
      },
      onError: (raw) => {
        const error = normalizeAxiosError(raw)
        if (error.code === "INVALID_STATUS_TRANSITION") {
          // Quán vừa xác nhận (hoặc đơn đã hủy): đóng hộp thoại, báo câu của server; hook đã làm mới đơn.
          setDialogOpen(false)
          setConflict(error.serverMessage ?? commerceErrorMessage(error, "cancelOrder"))
        } else {
          setDialogError(commerceErrorMessage(error, "cancelOrder"))
        }
      },
    })
  }

  return (
    <section className="flex flex-col gap-6">
      <div className="flex flex-col gap-3">
        <nav aria-label="Đường dẫn">
          <ol className="flex items-center gap-1.5 text-sm leading-5 text-foreground-muted">
            <li>
              <Link to="/don-hang" className="hover:text-foreground hover:underline">
                Đơn của tôi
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
        <p className="text-base leading-6 text-foreground-muted">
          <Link to={`/quan/${order.restaurant.id}`} className="text-foreground hover:text-action-hover hover:underline">
            {order.restaurant.name}
          </Link>{" "}
          · Đặt lúc <span className="tabular-nums">{formatDateTime(order.createdAt)}</span>
        </p>
      </div>

      <div aria-live="polite" className="empty:hidden">
        {cancelled && order.status === "CANCELLED" ? (
          <Alert variant="success" role="none">
            <CircleCheck aria-hidden="true" />
            <AlertDescription>Đã hủy đơn</AlertDescription>
          </Alert>
        ) : null}
      </div>
      {conflict ? (
        <Alert variant="destructive">
          <TriangleAlert aria-hidden="true" />
          <AlertDescription>{conflict}</AlertDescription>
        </Alert>
      ) : null}

      <Card
        title="Trạng thái đơn"
        aside={
          polling ? (
            <span className="inline-flex items-center gap-1.5 text-sm leading-5 text-foreground-muted">
              <RefreshCw className="size-4" aria-hidden="true" />
              Tự cập nhật mỗi 5 giây
            </span>
          ) : null
        }
      >
        <OrderProgress
          order={order}
          payment={paymentView ? { paidAt: paymentView.paidAt } : undefined}
          currentExtra={
            pending ? (
              <ConfirmCountdown remainingSeconds={order.confirmRemainingSeconds} />
            ) : awaitingPayment && isVnpay ? (
              remaining !== null ? (
                <PaymentCountdown remainingSeconds={remaining} variant="block" onExpire={() => setExpiredFor(remaining)} />
              ) : paymentLoading ? (
                <p className="text-xs leading-4 text-foreground-muted">Đang tải hạn thanh toán…</p>
              ) : payment.isError && !paymentView ? (
                <p className="text-xs leading-4 text-foreground-muted">Chưa tải được hạn thanh toán</p>
              ) : null
            ) : null
          }
        />
        {refund.kind !== "none" || refundLoadError ? (
          <RefundCard view={refund} orderCode={order.orderCode} loadError={refundLoadError} className="mt-4" />
        ) : null}
        {notCharged ? (
          <p className="mt-4 text-sm leading-5 text-foreground-muted">Đơn đã bị hủy và bạn chưa bị trừ tiền.</p>
        ) : null}
        {notChargedOther ? <p className="mt-4 text-sm leading-5 text-foreground-muted">Bạn chưa bị trừ tiền cho đơn này.</p> : null}
        {refreshFailed ? (
          <p role="status" className="mt-4 text-sm leading-5 text-foreground-muted">
            Chưa cập nhật được trạng thái, sẽ thử lại
          </p>
        ) : null}
        {pending || awaitingPayment ? (
          <div className="mt-5 flex flex-wrap items-center justify-between gap-3 border-t border-border pt-4">
            <p className="text-sm leading-5 text-foreground-muted">
              {awaitingPayment
                ? "Bạn có thể hủy đơn trước khi thanh toán xong."
                : "Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được."}
            </p>
            <div className="flex flex-wrap items-start gap-3">
              <Button
                variant="outline"
                className="border-destructive text-destructive hover:bg-tone-danger"
                onClick={openDialog}
              >
                <CircleX aria-hidden="true" />
                Hủy đơn
              </Button>
              {canPay ? (
                <PayButton orderId={order.id} amount={paymentView.amount} onStale={() => {
                    void payment.refetch()
                    onRefresh()
                  }}
                />
              ) : null}
            </div>
          </div>
        ) : null}
      </Card>

      <div className="grid grid-cols-2 items-start gap-6">
        <Card title="Giao tới">
          <dl className="flex flex-col gap-2 text-base leading-6">
            <div>
              <dt className="inline">Người nhận: </dt>
              <dd className="inline">
                {order.recipient.name} · <span className="tabular-nums">{order.recipient.phone}</span>
              </dd>
            </div>
            <div className="break-words">
              <dt className="inline">Địa chỉ: </dt>
              <dd className="inline">
                {order.delivery.street}, {order.delivery.ward}, {order.delivery.province}
              </dd>
            </div>
            {order.delivery.note ? (
              <div className="break-words text-foreground-muted">
                <dt className="inline">Ghi chú giao hàng: </dt>
                <dd className="inline">{order.delivery.note}</dd>
              </div>
            ) : null}
          </dl>
        </Card>

        <Card title="Món đã đặt">
          <ul className="flex flex-col gap-3 border-b border-border pb-4">
            {order.items.map((item, index) => (
              <li key={`${item.dishId}-${index}`} className="flex items-start justify-between gap-4">
                <div className="flex min-w-0 flex-col gap-0.5">
                  <span className="text-base leading-6 break-words">
                    <span className="tabular-nums">{item.quantity}</span> × {item.name}
                  </span>
                  {item.note ? (
                    <span className="text-sm leading-5 break-words text-foreground-muted">Ghi chú: {item.note}</span>
                  ) : null}
                </div>
                <span className="shrink-0 text-base leading-6 font-semibold tabular-nums">{formatMoney(item.lineTotal)}</span>
              </li>
            ))}
          </ul>
          <OrderTotals subtotal={order.subtotal} shippingFee={order.shippingFee} total={order.totalAmount} className="pt-4" />
          <p className="mt-2 text-sm leading-5 text-foreground-muted">
            {paymentLine(order.paymentMethod, order.paymentStatus)}
          </p>
        </Card>
      </div>

      <CancelOrderDialog
        open={dialogOpen}
        onOpenChange={(open) => {
          if (!cancel.isPending) setDialogOpen(open)
        }}
        orderCode={order.orderCode}
        pending={cancel.isPending}
        error={dialogError}
        awaitingPayment={awaitingPayment}
        onConfirm={confirmCancel}
      />
    </section>
  )
}

function Card({ title, aside, children }: { title: string; aside?: ReactNode; children: ReactNode }) {
  return (
    <section className="rounded-card border border-border bg-surface p-5" aria-label={title}>
      <div className="mb-4 flex items-center justify-between gap-3 border-b border-border pb-3">
        <h2 className="text-lg leading-7 font-semibold">{title}</h2>
        {aside}
      </div>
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
        title="Không tìm thấy đơn"
        description="Đơn không tồn tại hoặc không thuộc tài khoản của bạn."
        action={
          <Button asChild variant="outline">
            <Link to="/don-hang">Về Đơn của tôi</Link>
          </Button>
        }
      />
    </div>
  )
}

function OrderDetailSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải đơn" className="flex flex-col gap-6">
      <div className="flex flex-col gap-3">
        <Skeleton className="h-5 w-48" />
        <Skeleton className="h-9 w-80" />
        <Skeleton className="h-5 w-72" />
      </div>
      <Skeleton className="h-52 w-full rounded-card" />
      <div className="grid grid-cols-2 gap-6">
        <Skeleton className="h-40 rounded-card" />
        <Skeleton className="h-64 rounded-card" />
      </div>
    </div>
  )
}
