import { Outlet, useLocation } from "react-router"
import { Logo } from "@/components/brand/Logo"
import { isAdminDishesList, parseAdminDishesParams } from "@/features/admin-dishes/adminDishesParams"
import { useDishQueue } from "@/features/admin-dishes/hooks/useDishQueue"
import { isAdminRefundsList, parseRefundsPlace } from "@/features/admin-refunds/adminRefundsParams"
import { useFailedRefunds } from "@/features/admin-refunds/hooks/useRefunds"
import { isAdminRestaurantsList, parseAdminRestaurantsParams } from "@/features/admin-restaurants/adminRestaurantsParams"
import { useRestaurantQueue } from "@/features/admin-restaurants/hooks/useRestaurantQueue"
import type { AdminQueues } from "@/features/admin-shared/hooks/useAdminQueues"
import { AccountBar } from "@/features/auth/components/AccountBar"
import { useSession } from "@/features/auth/hooks/useSession"
import { HeaderNavLink } from "@/layouts/HeaderNavLink"

/** Mục điều hướng theo thứ tự hiện. Chỉ thêm mục khi trang đã có; `count` là số việc chờ, không biết thì `undefined`. */
const NAV_ITEMS: ReadonlyArray<{ to: string; label: string; count?: (queues: AdminQueues) => number | undefined }> = [
  { to: "/quan-tri/nha-hang", label: "Nhà hàng", count: (queues) => queues.restaurants.total },
  { to: "/quan-tri/mon-an", label: "Món ăn", count: (queues) => queues.dishes.count },
  { to: "/quan-tri/flash-sale", label: "Flash Sale" },
  { to: "/quan-tri/hoan-tien", label: "Hoàn tiền", count: (queues) => queues.refunds.count },
]

/**
 * Khung quản trị viên (018): logo, điều hướng kèm số việc chờ, tài khoản. Nền và độ rộng như `MerchantLayout`.
 * Hàng chờ được hỏi ở đây rồi đưa xuống trang, nên số ở thanh trên, số trên nút thẻ và danh sách luôn cùng một dữ liệu.
 */
export function AdminLayout() {
  const { user } = useSession()
  const { pathname, search } = useLocation()
  const params = new URLSearchParams(search)
  const restaurants = useRestaurantQueue(isAdminRestaurantsList(pathname) ? parseAdminRestaurantsParams(params) : null)
  const dishes = useDishQueue(isAdminDishesList(pathname) ? parseAdminDishesParams(params) : null)
  const refunds = useFailedRefunds(isAdminRefundsList(pathname) ? parseRefundsPlace(params) : null)
  const queues: AdminQueues = { restaurants, dishes, refunds }

  return (
    <div className="flex min-h-dvh flex-col bg-background">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex h-16 w-full max-w-6xl items-center gap-8 px-6">
          <div className="flex shrink-0 items-center gap-3">
            <Logo to="/quan-tri/nha-hang" size="lg" />
            <span className="rounded-full border border-border px-2.5 py-0.5 text-sm leading-5 text-foreground-muted">Quản trị</span>
          </div>
          <nav aria-label="Khu quản trị" className="flex flex-1 items-stretch gap-6 self-stretch">
            {NAV_ITEMS.map(({ to, label, count }) => (
              <HeaderNavLink key={to} to={to}>
                {label}
                <WaitingCount value={count?.(queues)} />
              </HeaderNavLink>
            ))}
          </nav>
          {user ? <AccountBar user={user} showRole={false} /> : null}
        </div>
      </header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-4 px-6 py-6">
        <Outlet context={queues} />
      </main>
    </div>
  )
}

function WaitingCount({ value }: { value: number | undefined }) {
  if (!value) return null
  return (
    <>
      <span
        aria-hidden="true"
        className="ml-2 inline-flex h-5 min-w-5 items-center justify-center rounded-full bg-action px-1.5 text-xs leading-4 font-semibold text-on-action tabular-nums"
      >
        {value}
      </span>
      <span className="sr-only">, {value} việc chờ</span>
    </>
  )
}
