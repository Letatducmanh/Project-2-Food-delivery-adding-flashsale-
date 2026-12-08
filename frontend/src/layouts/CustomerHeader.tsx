import { Link, useLocation } from "react-router"
import { Logo } from "@/components/brand/Logo"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { AccountBar } from "@/features/auth/components/AccountBar"
import { useSession } from "@/features/auth/hooks/useSession"
import { isCustomer } from "@/features/auth/roles"
import { CartButton } from "@/features/cart/components/CartButton"
import { SearchBox } from "@/features/restaurants/components/SearchBox"
import { cn } from "@/lib/utils"

/**
 * Thanh trên DUY NHẤT của khung khách hàng (specs/009-giao-dien-dat-hang-cod/contracts/ui-routes-delta.md mục 5, D116).
 * - Giữa: ô tìm kiếm `SearchBox` cỡ `header` (T027), ẩn ở `/` vì trang chủ có ô lớn riêng.
 * - Phải: đang khôi phục → khung xương (chưa gọi giỏ); chưa đăng nhập → "Đăng nhập", "Đăng ký";
 *   khách hàng → "Đơn của tôi", nút giỏ, tài khoản; vai trò khác → tài khoản có dòng vai trò.
 * Mọi chỗ đọc người dùng an toàn khi `user == null`.
 */
export function CustomerHeader() {
  const { pathname } = useLocation()
  const { status, user, roles } = useSession()
  const showSearch = pathname !== "/"
  const customer = status === "authenticated" && isCustomer(roles)
  const inOrders = pathname === "/don-hang" || pathname.startsWith("/don-hang/")

  return (
    <header className="border-b border-border bg-surface">
      <div className="mx-auto flex h-16 w-full max-w-6xl items-center gap-6 px-6">
        <Logo size="lg" />
        {/* Ô tìm kiếm cỡ `header` (T027); ở `/` chỉ là khoảng trống vì trang chủ có ô lớn riêng. */}
        {showSearch ? (
          <div className="flex min-w-0 flex-1 justify-center">
            <SearchBox size="header" className="max-w-md" />
          </div>
        ) : (
          <div className="flex-1" />
        )}
        {status === "restoring" ? (
          <Skeleton className="h-8 w-48" />
        ) : status === "authenticated" && user ? (
          <div className="flex shrink-0 items-center gap-2">
            {customer ? (
              <>
                <Link
                  to="/don-hang"
                  aria-current={inOrders ? "page" : undefined}
                  className={cn(
                    "inline-flex h-11 items-center rounded-control px-3 text-base leading-6 font-medium transition-colors hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring",
                    inOrders ? "text-action" : "text-foreground"
                  )}
                >
                  Đơn của tôi
                </Link>
                <CartButton />
              </>
            ) : null}
            <AccountBar user={user} showRole={roles.some((role) => role !== "CUSTOMER")} />
          </div>
        ) : (
          <nav aria-label="Tài khoản" className="flex shrink-0 items-center gap-2">
            <Button asChild variant="outline">
              <Link to="/dang-nhap">Đăng nhập</Link>
            </Button>
            <Button asChild>
              <Link to="/dang-ky">Đăng ký</Link>
            </Button>
          </nav>
        )}
      </div>
    </header>
  )
}
