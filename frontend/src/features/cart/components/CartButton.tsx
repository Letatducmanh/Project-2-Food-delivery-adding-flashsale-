import { ShoppingCart } from "lucide-react"
import { Link } from "react-router"
import { useCart } from "@/features/cart/hooks/useCart"

/**
 * Nút giỏ ở thanh trên (chỉ hiện với khách hàng, contracts/ui-routes-delta.md mục 5).
 * Huy hiệu là `lineCount` của server (số dòng khác nhau), ẩn khi 0 hoặc đang tải.
 */
export function CartButton() {
  const { data } = useCart()
  const count = data?.lineCount ?? 0
  return (
    <Link
      to="/gio-hang"
      aria-label={count > 0 ? `Giỏ hàng, ${count} món` : "Giỏ hàng"}
      className="relative inline-flex size-11 items-center justify-center rounded-control text-foreground transition-colors hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring"
    >
      <ShoppingCart className="size-6" aria-hidden="true" strokeWidth={1.75} />
      {count > 0 ? (
        <span
          aria-hidden="true"
          className="absolute top-1 right-0.5 inline-flex min-w-5 items-center justify-center rounded-full bg-action px-1 text-xs leading-5 font-semibold text-on-action tabular-nums"
        >
          {count}
        </span>
      ) : null}
    </Link>
  )
}
