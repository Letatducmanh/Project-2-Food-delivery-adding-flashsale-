import { useRef, useState } from "react"
import { CircleAlert, Loader2, ShoppingBag } from "lucide-react"
import { Link, useNavigate } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { CartView } from "@/features/cart/api/types"
import { cartReadiness, READINESS_ALERTS } from "@/features/cart/cartReadiness"
import { CheckoutSteps } from "@/features/cart/components/CheckoutSteps"
import { OrderTotals } from "@/features/cart/components/OrderTotals"
import { useCart } from "@/features/cart/hooks/useCart"
import type { PaymentMethod, RemovedLine } from "@/features/orders/api/types"
import { toPlaceOrderBody, type CheckoutValues } from "@/features/orders/checkoutSchema"
import { CheckoutForm } from "@/features/orders/components/CheckoutForm"
import { PriceChangedDialog, RemovedLinesDialog } from "@/features/orders/components/CheckoutDialogs"
import { usePlaceOrder, type PlaceOrderResult } from "@/features/orders/hooks/usePlaceOrder"
import { PaymentStartPanel } from "@/features/payments/components/PaymentStartPanel"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"
import { formatMoney } from "@/lib/format"

const FORM_ID = "checkout-form"
const VNPAY_NOTE =
  "Bạn sẽ được chuyển sang cổng VNPay để thanh toán. Đơn chỉ được gửi tới quán sau khi thanh toán thành công."

interface Failure {
  error: ApiError
  retryable: boolean
}

/**
 * `/thanh-toan` (ảnh 06; D105, D119; FR-004, FR-007, FR-010, FR-027–FR-029; US2 kịch bản 17–25).
 * Vào trang là gọi lại `GET /cart` (`staleTime` 0). `expectedTotal` = `cart.total` đang hiển thị; không tự tính tiền.
 */
export function CheckoutPage() {
  const cart = useCart()

  return (
    <section className="flex flex-col gap-6">
      <h1 className="sr-only">Đặt hàng</h1>
      <div className="flex justify-center">
        <CheckoutSteps current={2} />
      </div>
      {cart.data ? (
        <CheckoutContent cart={cart.data} onReloadCart={() => void cart.refetch()} />
      ) : cart.isError ? (
        <div className="rounded-card border border-border bg-surface">
          <ErrorState
            title="Không tải được giỏ hàng"
            message={
              cart.error instanceof ApiError
                ? commerceErrorMessage(cart.error, "editCart")
                : "Không tải được giỏ hàng, vui lòng thử lại"
            }
            traceId={cart.error instanceof ApiError ? cart.error.traceId : undefined}
            onRetry={() => void cart.refetch()}
            className="max-w-md items-center py-10 text-center"
          />
        </div>
      ) : (
        <CheckoutSkeleton />
      )}
    </section>
  )
}

function CheckoutContent({ cart, onReloadCart }: { cart: CartView; onReloadCart: () => void }) {
  const navigate = useNavigate()
  const order = usePlaceOrder()
  const [failure, setFailure] = useState<Failure | null>(null)
  const [priceChange, setPriceChange] = useState<{ previousTotal: number; newTotal: number | null } | null>(null)
  const [removed, setRemoved] = useState<{ lines: RemovedLine[]; cartEmpty: boolean } | null>(null)
  const [paymentMethod, setPaymentMethod] = useState<PaymentMethod>("COD")
  /** Mã đơn VNPAY vừa đặt xong; có giá trị thì hiện `PaymentStartPanel` thay cho biểu mẫu (D172). */
  const [startedOrderId, setStartedOrderId] = useState<number | null>(null)
  /** Phương thức của lần gửi gần nhất: "Thử lại" gửi lại thân cũ nên không được dùng lựa chọn hiện tại. */
  const submittedMethod = useRef<PaymentMethod>("COD")
  const readiness = cartReadiness(cart)
  const closedByServer = failure?.error.code === "RESTAURANT_NOT_ACCEPTING_ORDERS"

  /** Kết quả đặt hàng theo D119 và contracts/error-messages.md mục 4; trả lỗi theo trường cho biểu mẫu. */
  function handle(result: PlaceOrderResult): ApiError | null {
    switch (result.kind) {
      case "placed":
        // VNPAY: giỏ đã bị xóa ngay khi đặt xong nên không `navigate`; hiện bảng bắt đầu thanh toán (FR-503).
        if (submittedMethod.current === "VNPAY") setStartedOrderId(result.id)
        else navigate(`/don-hang/${result.id}`, { replace: true })
        return null
      case "priceChanged":
        if (!result.cart) onReloadCart()
        setPriceChange({ previousTotal: result.previousTotal, newTotal: result.cart?.total ?? null })
        return null
      case "dishUnavailable":
        if (!result.cart) onReloadCart()
        setRemoved({ lines: result.removedLines, cartEmpty: result.cart !== null && result.cart.items.length === 0 })
        return null
      case "error": {
        const { error, retryable } = result
        if (error.code === "VALIDATION_ERROR" && Object.keys(error.fieldErrors).length > 0) return error
        if (error.code === "RESTAURANT_NOT_ACCEPTING_ORDERS" || error.code === "CART_EMPTY") onReloadCart()
        setFailure({ error, retryable })
        return null
      }
    }
  }

  async function onPlace(values: CheckoutValues): Promise<ApiError | null> {
    setFailure(null)
    submittedMethod.current = paymentMethod
    return handle(await order.place(toPlaceOrderBody(values, cart.total, paymentMethod)))
  }

  async function onRetry() {
    setFailure(null)
    const result = await order.retry()
    if (result) handle(result)
  }

  const dialogs = (
    <>
      <PriceChangedDialog
        open={priceChange !== null}
        previousTotal={priceChange?.previousTotal ?? 0}
        newTotal={priceChange?.newTotal ?? null}
        onClose={() => setPriceChange(null)}
      />
      <RemovedLinesDialog
        open={removed !== null}
        removedLines={removed?.lines ?? []}
        onClose={() => {
          const goCart = removed?.cartEmpty ?? false
          setRemoved(null)
          if (goCart) navigate("/gio-hang")
        }}
      />
    </>
  )

  // Phải đứng TRƯỚC nhánh "giỏ trống": đặt xong là giỏ về `EMPTY_CART` (D172).
  if (startedOrderId !== null) return <PaymentStartPanel orderId={startedOrderId} />

  if (readiness === "empty" || cart.restaurant === null) {
    const expired = failure?.error.code === "CART_EMPTY"
    return (
      <div className="rounded-card border border-border bg-surface">
        <EmptyState
          icon={ShoppingBag}
          title={expired ? "Giỏ hàng trống hoặc đã hết hạn" : "Giỏ hàng trống"}
          description="Chọn món ở một quán trước khi đặt hàng."
          action={
            expired ? (
              <div className="flex gap-3">
                <Button asChild>
                  <Link to="/gio-hang">Về giỏ hàng</Link>
                </Button>
                <Button asChild variant="outline">
                  <Link to="/don-hang">Đơn của tôi</Link>
                </Button>
              </div>
            ) : (
              <Button asChild>
                <Link to="/">Xem quán</Link>
              </Button>
            )
          }
        />
        {dialogs}
      </div>
    )
  }

  const blocked = readiness !== "ready" || closedByServer
  const failureText = failure ? commerceErrorMessage(failure.error, "placeOrder") : null
  const showTrace = failure !== null && !failure.retryable && (failure.error.status ?? 0) >= 500

  return (
    <div className="grid grid-cols-[1fr_340px] items-start gap-6">
      <div className="flex flex-col gap-6">
        {readiness !== "ready" ? (
          <Alert variant="destructive">
            <CircleAlert aria-hidden="true" />
            <AlertDescription className="flex flex-wrap items-center justify-between gap-3">
              <span>{READINESS_ALERTS[readiness]}</span>
              <Link to="/gio-hang" className="font-medium text-action underline hover:text-action-hover">
                Quay lại giỏ hàng
              </Link>
            </AlertDescription>
          </Alert>
        ) : null}

        <CheckoutForm
          formId={FORM_ID}
          disabled={order.isPending || blocked}
          onPlace={onPlace}
          paymentMethod={paymentMethod}
          onPaymentMethodChange={setPaymentMethod}
        />

        <section aria-labelledby="checkout-order-title" className="flex flex-col rounded-card border border-border bg-surface px-5">
          <div className="flex items-center justify-between gap-4 border-b border-border py-4">
            <h2 id="checkout-order-title" className="text-xl leading-7 font-semibold">
              Đơn hàng · {cart.restaurant.name}
            </h2>
            <Link
              to="/gio-hang"
              className="shrink-0 rounded-control text-sm leading-5 font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring"
            >
              Sửa giỏ hàng
            </Link>
          </div>
          <ul className="flex flex-col">
            {cart.items.map((line) => (
              <li key={line.lineId} className="flex items-baseline justify-between gap-4 border-b border-border py-3 last:border-b-0">
                <div className="flex min-w-0 flex-col">
                  <span className="text-base leading-6 break-words">
                    {line.quantity} × {line.name ?? "Món không còn bán"}
                  </span>
                  {line.note ? <span className="text-sm leading-5 break-words text-foreground-muted">Ghi chú: {line.note}</span> : null}
                </div>
                <span className="shrink-0 text-base leading-6 font-semibold tabular-nums">
                  {line.lineTotal !== null ? formatMoney(line.lineTotal) : "Hết món"}
                </span>
              </li>
            ))}
          </ul>
        </section>
      </div>

      <aside aria-label="Tóm tắt đơn hàng" className="sticky top-4 flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
        <h2 className="border-b border-border pb-4 text-xl leading-7 font-semibold">Tóm tắt đơn hàng</h2>
        {failureText ? (
          <Alert variant="destructive">
            <CircleAlert aria-hidden="true" />
            <AlertDescription className="flex flex-col items-start gap-2">
              <span>{failureText}</span>
              {showTrace && failure?.error.traceId ? (
                <span className="text-xs leading-4">Mã tham chiếu: {failure.error.traceId}</span>
              ) : null}
              {failure?.error.code === "CART_EMPTY" ? (
                // `no-underline!`: AlertDescription gạch chân mọi thẻ `a`, nút dạng liên kết thì không.
                <span className="flex gap-3">
                  <Button asChild variant="outline" size="sm" className="no-underline!">
                    <Link to="/gio-hang">Về giỏ hàng</Link>
                  </Button>
                  <Button asChild variant="outline" size="sm" className="no-underline!">
                    <Link to="/don-hang">Đơn của tôi</Link>
                  </Button>
                </span>
              ) : null}
              {failure?.retryable ? (
                <Button variant="outline" size="sm" loading={order.isPending} onClick={() => void onRetry()}>
                  Thử lại
                </Button>
              ) : null}
            </AlertDescription>
          </Alert>
        ) : null}
        <OrderTotals subtotal={cart.subtotal} shippingFee={cart.shippingFee} total={cart.total} />
        {/* Không dùng `loading` của Button (chữ chung "Đang xử lý…"): task cần "Đang đặt hàng…". */}
        <Button
          type="submit"
          form={FORM_ID}
          size="lg"
          disabled={blocked || order.isPending}
          data-loading={order.isPending}
          aria-busy={order.isPending || undefined}
        >
          {order.isPending ? (
            <>
              <Loader2 className="animate-spin" aria-hidden="true" />
              Đang đặt hàng…
            </>
          ) : (
            `${paymentMethod === "VNPAY" ? "Thanh toán qua VNPay" : "Đặt hàng"} · ${formatMoney(cart.total)}`
          )}
        </Button>
        <p className="text-center text-sm leading-5 text-foreground-muted">
          {paymentMethod === "VNPAY" ? VNPAY_NOTE : "Bạn có thể hủy đơn khi quán chưa xác nhận"}
        </p>
        <Link
          to="/gio-hang"
          className="self-center rounded-control text-sm leading-5 font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring"
        >
          Quay lại giỏ hàng
        </Link>
      </aside>
      {dialogs}
    </div>
  )
}

function CheckoutSkeleton() {
  return (
    <div className="grid grid-cols-[1fr_340px] items-start gap-6" aria-busy="true" aria-label="Đang tải đơn hàng">
      <div className="flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
        <Skeleton className="h-7 w-56" />
        {Array.from({ length: 5 }, (_, index) => (
          <Skeleton key={index} className="h-16" />
        ))}
      </div>
      <div className="flex flex-col gap-3 rounded-card border border-border bg-surface p-5">
        <Skeleton className="h-7 w-40" />
        <Skeleton className="h-5" />
        <Skeleton className="h-5" />
        <Skeleton className="h-8" />
        <Skeleton className="h-12" />
      </div>
    </div>
  )
}
