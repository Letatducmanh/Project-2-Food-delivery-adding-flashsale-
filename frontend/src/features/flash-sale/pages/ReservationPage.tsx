import { useQueryClient } from "@tanstack/react-query"
import { Check, CircleCheck, CircleX, Clock, SearchX, Undo2 } from "lucide-react"
import { useEffect, useState, type ReactNode } from "react"
import { Link, useLocation, useParams } from "react-router"
import { ErrorState } from "@/components/ErrorState"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { OrderTotals } from "@/features/cart/components/OrderTotals"
import type { ReleaseReason } from "@/features/flash-sale/api/types"
import { DishRow } from "@/features/flash-sale/components/DishRow"
import { FlashCountdown } from "@/features/flash-sale/components/FlashCountdown"
import { HoldSteps } from "@/features/flash-sale/components/HoldSteps"
import { StatusCard } from "@/features/flash-sale/components/StatusCard"
import { readHeldItem, type HeldItem } from "@/features/flash-sale/heldItem"
import { useFlashSaleSessions } from "@/features/flash-sale/hooks/useFlashSaleSessions"
import { isNotFound, useReservation } from "@/features/flash-sale/hooks/useReservation"
import { useServerCountdown } from "@/features/flash-sale/hooks/useServerCountdown"
import { reservationScreen, SLOW_AFTER_MS, WAITING_POLL_MS } from "@/features/flash-sale/reservationView"
import { parseReservationId } from "@/features/flash-sale/routeParams"
import type { OrderDetail } from "@/features/orders/api/types"
import { useOrderDetail } from "@/features/orders/hooks/useOrderDetail"
import { isPreparing } from "@/features/payments/api/types"
import { PayButton } from "@/features/payments/components/PayButton"
import { PaymentCountdown } from "@/features/payments/components/PaymentCountdown"
import { usePayment } from "@/features/payments/hooks/usePayment"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"
import { formatMoney } from "@/lib/format"

/** `/flash-sale/giu-suat/:reservationId`: theo dõi lượt giữ tới khi có đơn và thanh toán (khu khách hàng). */
export function ReservationPage() {
  const id = parseReservationId(useParams().reservationId)
  if (id === null) return <NotFoundCard />
  return <ReservationView key={id} id={id} />
}

function ReservationView({ id }: { id: string }) {
  const [slow, setSlow] = useState(false)
  const reservation = useReservation(id, slow)
  const sessions = useFlashSaleSessions(false)
  const held = readHeldItem(useLocation().state)
  const data = reservation.data
  const orderId = data?.orderId ?? null
  const order = useOrderDetail(orderId)
  const payment = usePayment(orderId, { pollMs: WAITING_POLL_MS, pollUntilLoaded: true })

  const reserved = data?.status === "RESERVED"
  useEffect(() => {
    if (!reserved) return
    const timer = setTimeout(() => setSlow(true), SLOW_AFTER_MS)
    return () => clearTimeout(timer)
  }, [reserved])

  // Vừa có đơn: danh sách "Đơn của tôi" đang đệm đã cũ.
  const client = useQueryClient()
  const { userId } = useCustomer()
  useEffect(() => {
    if (orderId !== null) void client.invalidateQueries({ queryKey: ["orders", userId] })
  }, [orderId, userId, client])

  const holdExpired = useServerCountdown(data?.expiresAt, sessions.data).status === "expired"
  const paymentView = payment.data && !isPreparing(payment.data) ? payment.data : undefined
  const remaining = paymentView?.paymentRemainingSeconds ?? null
  /** Số giây của máy chủ mà đồng hồ đã đếm về 0 trong lúc xem (cùng cách với `OrderDetailPage`). */
  const [expiredFor, setExpiredFor] = useState<number | null>(null)
  const payExpired = remaining !== null && (remaining === 0 || expiredFor === remaining)

  if (isNotFound(reservation.error)) return <NotFoundCard />
  if (!data) {
    if (!reservation.isError) return <LoadingCard />
    const error = reservation.error
    return (
      <div className="rounded-card border border-border bg-surface">
        <ErrorState
          title="Không tải được lượt giữ"
          message={error instanceof ApiError ? commerceErrorMessage(error, "browse") : "Không tải được lượt giữ, vui lòng thử lại"}
          traceId={error instanceof ApiError ? error.traceId : undefined}
          onRetry={() => void reservation.refetch()}
          className="max-w-md items-center py-10 text-center"
        />
      </div>
    )
  }

  const screen = reservationScreen({
    reservation: data,
    order: order.data,
    orderFailed: order.isError,
    payment: payment.data,
    holdExpired,
    payExpired,
    slow,
  })

  switch (screen.kind) {
    case "creating":
      return (
        <StatusCard icon={Check} tone="success" title="Đã giữ suất cho bạn" description="Đang tạo đơn hàng, thường mất vài giây.">
          <HoldSteps current={2} busy />
          <div className="flex justify-center">
            <FlashCountdown
              variant="flash"
              size="sm"
              label="Suất được giữ trong"
              expiresAt={data.expiresAt}
              clock={sessions.data}
              syncError={sessions.isError && !sessions.data}
            />
          </div>
          <HeldRow held={held} />
          <div className="flex flex-col gap-1 text-center text-sm leading-5 text-foreground-muted" aria-live="polite">
            {screen.slow ? <p>Tạo đơn lâu hơn thường lệ. Suất vẫn đang được giữ cho bạn.</p> : null}
            <p>Trang tự cập nhật. Bạn không cần bấm mua lại.</p>
          </div>
        </StatusCard>
      )

    case "expiring":
      return (
        <StatusCard icon={Clock} title="Đã hết thời gian giữ suất" description="Đang trả lại suất…">
          <OrderOrHeld order={order.data} held={held} />
        </StatusCard>
      )

    case "orderLoading":
      return (
        <StatusCard title="Đã tạo đơn" description="Đang tải đơn của bạn…">
          <HoldSteps current={3} busy />
          <HeldRow held={held} />
        </StatusCard>
      )

    case "orderFailed":
      return (
        <StatusCard title="Đã tạo đơn" description="Chưa tải được đơn. Bạn có thể thử lại hoặc mở trang đơn.">
          <HoldSteps current={3} />
          <HeldRow held={held} />
          <Actions>
            <Button loading={order.isFetching} onClick={() => void order.refetch()}>
              Thử lại
            </Button>
            <OrderLink orderId={orderId} outline />
          </Actions>
        </StatusCard>
      )

    case "ready": {
      const current = order.data
      if (!current) return null
      const amount = paymentView?.amount ?? current.totalAmount
      const label = `Thanh toán qua VNPay · ${formatMoney(amount)}`
      return (
        <StatusCard title="Đơn đã sẵn sàng" description="Thanh toán trước khi hết giờ để giữ suất.">
          <HoldSteps current={3} />
          <div className="flex justify-center">
            {remaining !== null ? (
              <PaymentCountdown
                variant="inline"
                remainingSeconds={remaining}
                onExpire={() => setExpiredFor(remaining)}
                className="rounded-full bg-flash-surface px-3.5 py-1.5 text-on-flash-surface"
              />
            ) : (
              <p className="text-sm leading-5 text-foreground-muted">
                {payment.isError && !payment.data ? "Chưa tải được hạn thanh toán. Trang sẽ tự thử lại." : "Đang tải hạn thanh toán…"}
              </p>
            )}
          </div>
          <OrderSummaryBlock order={current} />
          <div className="flex flex-col items-stretch gap-4">
            {paymentView?.paymentStatus === "PENDING" && remaining !== null ? (
              <PayButton
                orderId={current.id}
                amount={amount}
                label={label}
                fullWidth
                onStale={() => {
                  void payment.refetch()
                  void order.refetch()
                  void reservation.refetch()
                }}
              />
            ) : (
              <Button size="lg" disabled>
                {label}
              </Button>
            )}
            <Link
              to={`/don-hang/${current.id}`}
              className="self-center rounded-control text-sm leading-5 text-foreground-muted underline hover:text-foreground focus-visible:outline-2 focus-visible:outline-ring"
            >
              Xem chi tiết đơn
            </Link>
          </div>
        </StatusCard>
      )
    }

    case "paid":
      return (
        <StatusCard icon={CircleCheck} tone="success" title="Đơn đã được thanh toán" description="Theo dõi đơn ở trang chi tiết đơn.">
          <OrderOrHeld order={order.data} held={held} />
          <Actions>
            <OrderLink orderId={orderId} />
          </Actions>
        </StatusCard>
      )

    case "cancelled":
      return (
        <StatusCard
          icon={CircleX}
          title="Đơn đã hủy"
          description={
            <>
              <p>Đang trả lại suất…</p>
              {screen.notCharged ? <p>Bạn chưa bị trừ tiền.</p> : null}
            </>
          }
        >
          <Actions>
            <OrderLink orderId={orderId} />
          </Actions>
        </StatusCard>
      )

    case "released": {
      const { title, description } = RELEASED[screen.reason ?? "UNKNOWN"]
      return (
        <StatusCard
          icon={Undo2}
          title={title}
          description={
            <>
              <p>{description}</p>
              {screen.notCharged ? <p>Bạn chưa bị trừ tiền.</p> : null}
            </>
          }
        >
          <OrderOrHeld order={order.data} held={held} />
          <Actions>
            <Button asChild>
              <Link to="/flash-sale">Về Flash Sale</Link>
            </Button>
            {screen.reason === "ORDER_CANCELLED" ? <OrderLink orderId={orderId} outline /> : null}
          </Actions>
          <p className="text-center text-sm leading-5 text-foreground-muted">
            Nếu phiên còn mở và còn suất, bạn có thể mua lại.
          </p>
        </StatusCard>
      )
    }
  }
}

const RELEASED: Record<ReleaseReason | "UNKNOWN", { title: string; description: string }> = {
  PAYMENT_TIMEOUT: { title: "Suất đã được trả lại", description: "Đơn đã quá hạn thanh toán." },
  ORDER_CANCELLED: { title: "Suất đã được trả lại", description: "Đơn của suất này đã hủy." },
  ORDER_NOT_CREATED: { title: "Chưa tạo được đơn", description: "Suất của bạn đã được trả lại." },
  UNKNOWN: { title: "Suất đã được trả lại", description: "Lượt giữ này không còn hiệu lực." },
}

function Actions({ children }: { children: ReactNode }) {
  return <div className="grid auto-cols-fr grid-flow-col gap-4">{children}</div>
}

function OrderLink({ orderId, outline = false }: { orderId: number | null; outline?: boolean }) {
  if (orderId === null) return null
  return (
    <Button asChild variant={outline ? "outline" : "default"}>
      <Link to={`/don-hang/${orderId}`}>Xem đơn</Link>
    </Button>
  )
}

/** Món lấy từ dữ liệu chuyển trang; mở lại trang từ nơi khác thì không có. */
function HeldRow({ held }: { held: HeldItem | undefined }) {
  if (!held) return null
  return (
    <div className="rounded-control bg-muted p-4">
      <DishRow
        imageUrl={held.imageUrl}
        name={held.dishName}
        note={held.restaurantName}
        aside={
          <>
            <span className="text-base leading-6 font-semibold tabular-nums">{`${held.quantity} suất`}</span>
            <span className="text-sm leading-5 text-flash tabular-nums">{`${formatMoney(held.unitPrice)} / suất`}</span>
          </>
        }
      />
    </div>
  )
}

function OrderOrHeld({ order, held }: { order: OrderDetail | undefined; held: HeldItem | undefined }) {
  return order ? <OrderSummaryBlock order={order} /> : <HeldRow held={held} />
}

/** Đơn và các số tiền do order-service trả; không cộng trừ ở đây. */
function OrderSummaryBlock({ order }: { order: OrderDetail }) {
  return (
    <div className="flex flex-col gap-4 rounded-control bg-muted p-4">
      <div className="flex items-center justify-between gap-4">
        <p className="text-base leading-6 font-semibold">{`Đơn ${order.orderCode}`}</p>
        <StatusBadge domain="order" value={order.status} />
      </div>
      {order.items.map((line, index) => (
        <DishRow
          key={`${line.dishId}-${index}`}
          imageUrl={line.imageUrl}
          name={`${line.quantity} × ${line.name}`}
          aside={<span className="text-base leading-6 font-semibold tabular-nums">{formatMoney(line.lineTotal)}</span>}
        />
      ))}
      <OrderTotals
        subtotal={order.subtotal}
        shippingFee={order.shippingFee}
        total={order.totalAmount}
        className="border-t border-border pt-4"
      />
    </div>
  )
}

function NotFoundCard() {
  return (
    <StatusCard icon={SearchX} title="Không tìm thấy lượt giữ này" description="Lượt giữ không tồn tại hoặc không thuộc tài khoản của bạn.">
      <Actions>
        <Button asChild>
          <Link to="/flash-sale">Về Flash Sale</Link>
        </Button>
        <Button asChild variant="outline">
          <Link to="/don-hang">Đơn của tôi</Link>
        </Button>
      </Actions>
    </StatusCard>
  )
}

function LoadingCard() {
  return (
    <div
      role="status"
      aria-busy="true"
      aria-label="Đang tải lượt giữ"
      className="mx-auto my-6 flex w-full max-w-xl flex-col items-center gap-6 rounded-card border border-border bg-surface p-8"
    >
      <Skeleton className="size-20 rounded-full" />
      <Skeleton className="h-8 w-64" />
      <Skeleton className="h-16 w-full" />
      <Skeleton className="h-24 w-full" />
    </div>
  )
}
