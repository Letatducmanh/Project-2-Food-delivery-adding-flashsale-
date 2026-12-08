import { useState } from "react"
import { CircleAlert, Plus, ShoppingBag } from "lucide-react"
import { Link } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import { StatusBadge } from "@/components/StatusBadge"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { CartView } from "@/features/cart/api/types"
import { cartReadiness, READINESS_ALERTS } from "@/features/cart/cartReadiness"
import { CartLineItem } from "@/features/cart/components/CartLineItem"
import { CheckoutSteps } from "@/features/cart/components/CheckoutSteps"
import { OrderTotals } from "@/features/cart/components/OrderTotals"
import { useCart } from "@/features/cart/hooks/useCart"
import { useClearCart } from "@/features/cart/hooks/useClearCart"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"
import { formatMoney } from "@/lib/format"

/**
 * `/gio-hang` (ảnh 05; FR-004, FR-025, FR-026; US2 kịch bản 11–16). Vào trang là gọi lại `GET /cart`
 * (giỏ `staleTime` 0 nên `useQuery` tự tải lại khi gắn). Mọi số tiền lấy từ server.
 */
export function CartPage() {
  const cart = useCart()

  return (
    <section className="flex flex-col gap-6">
      <h1 className="sr-only">Giỏ hàng</h1>
      <div className="flex justify-center">
        <CheckoutSteps current={1} />
      </div>
      {cart.data ? (
        <CartContent cart={cart.data} />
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
        <CartSkeleton />
      )}
    </section>
  )
}

function CartContent({ cart }: { cart: CartView }) {
  const clear = useClearCart()
  const [confirmOpen, setConfirmOpen] = useState(false)
  const readiness = cartReadiness(cart)

  if (readiness === "empty" || cart.restaurant === null) {
    return (
      <div className="rounded-card border border-border bg-surface">
        <EmptyState
          icon={ShoppingBag}
          title="Giỏ hàng trống"
          description="Chọn một quán và bấm “Thêm” ở món bạn thích."
          action={
            <Button asChild>
              <Link to="/">Xem quán</Link>
            </Button>
          }
        />
      </div>
    )
  }

  const blocked = readiness !== "ready"
  const clearError = clear.error ? commerceErrorMessage(normalizeAxiosError(clear.error), "editCart") : undefined

  return (
    <div className="grid grid-cols-[1fr_340px] items-start gap-6">
      <div className="flex flex-col rounded-card border border-border bg-surface">
        <div className="flex items-center justify-between gap-4 border-b border-border px-5 py-4">
          <h2 className="text-xl leading-7 font-semibold">Giỏ hàng của bạn</h2>
          {/* Kiểu liên kết, không đệm: thẳng mép phải với danh sách món (ảnh 05). */}
          <button
            type="button"
            className="rounded-control text-sm leading-5 font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring"
            onClick={() => {
              clear.reset()
              setConfirmOpen(true)
            }}
          >
            Xóa giỏ hàng
          </button>
        </div>

        <div className="flex flex-col px-5">
          <div className="flex items-center justify-between gap-4 border-b border-border py-4">
            <div className="flex min-w-0 items-center gap-3">
              <Link to={`/quan/${cart.restaurant.id}`} className="truncate text-base leading-6 font-semibold hover:underline">
                {cart.restaurant.name}
              </Link>
              <StatusBadge domain="operating" value={cart.restaurant.acceptingOrders ? "OPEN" : "PAUSED"} />
            </div>
            <span className="shrink-0 text-sm leading-5 text-foreground-muted tabular-nums">
              Phí giao {formatMoney(cart.restaurant.deliveryFee)}
            </span>
          </div>

          {blocked ? (
            <Alert variant="destructive" className="mt-4">
              <CircleAlert aria-hidden="true" />
              <AlertDescription>{READINESS_ALERTS[readiness]}</AlertDescription>
            </Alert>
          ) : null}

          <ul className="flex flex-col">
            {cart.items.map((line) => (
              <li key={line.lineId} className="border-b border-border py-4">
                <CartLineItem line={line} />
              </li>
            ))}
          </ul>

          <div className="py-4">
            <Link
              to={`/quan/${cart.restaurant.id}`}
              className="inline-flex items-center gap-2 rounded-control text-sm leading-5 font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring"
            >
              <Plus className="size-4" aria-hidden="true" />
              Thêm món khác từ quán này
            </Link>
          </div>
        </div>
      </div>

      <aside aria-label="Tóm tắt đơn hàng" className="sticky top-4 flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
        <h2 className="border-b border-border pb-4 text-xl leading-7 font-semibold">Tóm tắt đơn hàng</h2>
        <OrderTotals subtotal={cart.subtotal} shippingFee={cart.shippingFee} total={cart.total} />
        {blocked ? (
          <Button size="lg" disabled>
            Tiến hành đặt hàng
          </Button>
        ) : (
          <Button size="lg" asChild>
            <Link to="/thanh-toan">Tiến hành đặt hàng</Link>
          </Button>
        )}
        <p className="text-center text-sm leading-5 text-foreground-muted">
          Giá và tình trạng món được kiểm tra lại khi bạn đặt hàng
        </p>
      </aside>

      <ConfirmDialog
        open={confirmOpen}
        onOpenChange={setConfirmOpen}
        title="Xóa toàn bộ giỏ hàng?"
        description={`Mọi món của ${cart.restaurant.name} sẽ bị bỏ khỏi giỏ.`}
        confirmLabel="Xóa giỏ hàng"
        destructive
        pending={clear.isPending}
        error={clearError}
        onConfirm={() => clear.mutate(undefined, { onSuccess: () => setConfirmOpen(false) })}
      />
    </div>
  )
}

function CartSkeleton() {
  return (
    <div className="grid grid-cols-[1fr_340px] items-start gap-6" aria-busy="true" aria-label="Đang tải giỏ hàng">
      <div className="flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
        <Skeleton className="h-7 w-48" />
        <Skeleton className="h-6 w-64" />
        {Array.from({ length: 3 }, (_, index) => (
          <Skeleton key={index} className="h-20" />
        ))}
      </div>
      <div className="flex flex-col gap-3 rounded-card border border-border bg-surface p-5">
        <Skeleton className="h-7 w-40" />
        <Skeleton className="h-5" />
        <Skeleton className="h-5" />
        <Skeleton className="h-8" />
        <Skeleton className="h-11" />
      </div>
    </div>
  )
}
