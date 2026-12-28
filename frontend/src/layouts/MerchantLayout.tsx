import { CircleAlert, X } from "lucide-react"
import { NavLink, Outlet } from "react-router"
import { Logo } from "@/components/brand/Logo"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { AccountBar } from "@/features/auth/components/AccountBar"
import { useSession } from "@/features/auth/hooks/useSession"
import { OperatingSwitch } from "@/features/merchant-restaurant/components/OperatingSwitch"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { useSetOperatingStatus } from "@/features/merchant-restaurant/hooks/useSetOperatingStatus"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"
import { cn } from "@/lib/utils"

/** Mục điều hướng theo thứ tự hiện. Chỉ thêm mục khi trang đã có. */
const NAV_ITEMS = [
  { to: "/nha-hang/don-hang", label: "Đơn hàng" },
  { to: "/nha-hang/mon-an", label: "Món ăn" },
  { to: "/nha-hang/flash-sale", label: "Flash Sale" },
  { to: "/nha-hang/ho-so", label: "Hồ sơ quán" },
] as const

/**
 * Khung chủ nhà hàng (017): thanh trên gồm logo, điều hướng, công tắc nhận đơn, tài khoản. Nền và độ rộng như
 * `CustomerLayout`. An toàn khi `user == null`.
 */
export function MerchantLayout() {
  const { user } = useSession()
  useMyRestaurant({ onEnter: true })
  const operating = useSetOperatingStatus()

  return (
    <div className="flex min-h-dvh flex-col bg-background">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex h-16 w-full max-w-6xl items-center gap-8 px-6">
          <Logo to="/nha-hang/don-hang" size="lg" />
          <nav aria-label="Khu chủ quán" className="flex flex-1 items-stretch gap-6 self-stretch">
            {NAV_ITEMS.map((item) => (
              <NavLink
                key={item.to}
                to={item.to}
                className={({ isActive }) =>
                  cn(
                    "-mb-px inline-flex items-center border-b-2 pt-0.5 text-base leading-6 font-medium whitespace-nowrap transition-colors focus-visible:outline-2 focus-visible:outline-ring",
                    isActive ? "border-action text-action" : "border-transparent text-foreground-muted hover:text-foreground"
                  )
                }
              >
                {item.label}
              </NavLink>
            ))}
          </nav>
          <OperatingSwitch pending={operating.isPending} onChange={(status) => operating.mutate(status)} />
          {user ? <AccountBar user={user} showRole={false} /> : null}
        </div>
      </header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-4 px-6 py-6">
        {operating.isError ? (
          <Alert variant="destructive" className="pr-14">
            <CircleAlert aria-hidden="true" />
            <AlertDescription>{commerceErrorMessage(normalizeAxiosError(operating.error), "merchantRestaurant")}</AlertDescription>
            <Button
              variant="ghost"
              size="icon"
              className="absolute top-0 right-0 text-current"
              aria-label="Đóng thông báo"
              onClick={() => operating.reset()}
            >
              <X aria-hidden="true" />
            </Button>
          </Alert>
        ) : null}
        <Outlet />
      </main>
    </div>
  )
}
