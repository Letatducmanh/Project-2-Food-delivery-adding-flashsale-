import { ShoppingBag } from "lucide-react"
import { Link } from "react-router"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { CartView } from "@/features/cart/api/types"
import { CartLineItem } from "@/features/cart/components/CartLineItem"
import { OrderTotals } from "@/features/cart/components/OrderTotals"
import { formatMoney } from "@/lib/format"

export interface MiniCartProps {
  /** Quán đang xem: quyết định dạng "giỏ của quán này" hay "giỏ quán khác" (data-model.md mục 2). */
  restaurantId: number
  cart: CartView | undefined
  isLoading: boolean
  isError: boolean
  onRetry: () => void
  /** "Đã thêm {món} vào giỏ" (trang tự ẩn sau 3 giây); đọc qua vùng `aria-live`. */
  notice: string | null
}

/**
 * Khung giỏ ở cột phải trang quán (ảnh 03; D116, FR-024), chỉ hiện với khách hàng. Ba dạng: giỏ của quán này
 * (các dòng rút gọn + tổng từ server + "Xem giỏ hàng"), giỏ quán khác (tên quán + tổng + "Xem giỏ hàng"), giỏ trống.
 */
export function MiniCart({ restaurantId, cart, isLoading, isError, onRetry, notice }: MiniCartProps) {
  return (
    <aside aria-label="Giỏ hàng của bạn" className="sticky top-4 flex flex-col gap-3 rounded-card border border-border bg-surface p-4">
      <h2 className="text-lg leading-7 font-semibold">Giỏ hàng của bạn</h2>
      <p aria-live="polite" className="empty:hidden rounded-control bg-tone-success px-3 py-2 text-sm leading-5 font-medium text-tone-success-foreground">
        {notice ?? ""}
      </p>
      <MiniCartBody restaurantId={restaurantId} cart={cart} isLoading={isLoading} isError={isError} onRetry={onRetry} />
    </aside>
  )
}

function MiniCartBody({ restaurantId, cart, isLoading, isError, onRetry }: Omit<MiniCartProps, "notice">) {
  if (!cart) {
    if (isError) {
      return (
        <div role="alert" className="flex flex-col items-start gap-2 text-sm leading-5 text-foreground-muted">
          <span>Không tải được giỏ hàng.</span>
          <Button variant="outline" size="sm" onClick={onRetry}>
            Thử lại
          </Button>
        </div>
      )
    }
    if (isLoading) {
      return (
        <div className="flex flex-col gap-2" aria-busy="true" aria-label="Đang tải giỏ hàng">
          <Skeleton className="h-5 w-2/3" />
          <Skeleton className="h-12" />
          <Skeleton className="h-5 w-1/2" />
        </div>
      )
    }
  }

  if (!cart || cart.restaurant === null || cart.items.length === 0) {
    return (
      <div className="flex flex-col items-center gap-2 py-4 text-center">
        <span className="inline-flex size-12 items-center justify-center rounded-full bg-muted text-foreground-muted">
          <ShoppingBag className="size-6" aria-hidden="true" />
        </span>
        <p className="text-base leading-6 font-semibold">Giỏ hàng trống</p>
        <p className="text-sm leading-5 text-foreground-muted">Bấm “Thêm” để chọn món.</p>
      </div>
    )
  }

  if (cart.restaurant.id !== restaurantId) {
    return (
      <div className="flex flex-col gap-3">
        <p className="text-sm leading-5 text-foreground-muted">
          Giỏ đang có món của <span className="font-semibold text-foreground">{cart.restaurant.name}</span>
        </p>
        <div className="flex items-baseline justify-between gap-4 border-t border-border pt-3">
          <span className="font-semibold">Tổng cộng</span>
          <span className="text-lg leading-7 font-bold tabular-nums">{formatMoney(cart.total)}</span>
        </div>
        <Button asChild variant="outline">
          <Link to="/gio-hang">Xem giỏ hàng</Link>
        </Button>
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-3">
      {/* Không lặp tên quán: khung này nằm ngay trên trang của chính quán đó. */}
      <ul className="flex max-h-[45vh] flex-col gap-3 overflow-y-auto">
        {cart.items.map((line) => (
          <li key={line.lineId} className="border-b border-border pb-3 last:border-b-0 last:pb-0">
            <CartLineItem line={line} compact />
          </li>
        ))}
      </ul>
      <OrderTotals subtotal={cart.subtotal} shippingFee={cart.shippingFee} total={cart.total} className="border-t border-border pt-3 text-sm leading-5" />
      <Button asChild>
        <Link to="/gio-hang">Xem giỏ hàng</Link>
      </Button>
    </div>
  )
}
