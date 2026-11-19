import { Link, Outlet } from "react-router"
import { NoticeBanner } from "@/components/NoticeBanner"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { AccountBar } from "@/features/auth/components/AccountBar"
import { useSession } from "@/features/auth/hooks/useSession"
import { BRAND_NAME } from "@/lib/constants"

/**
 * Khung khách hàng, bản tối giản (chưa tab dưới, tìm kiếm, giỏ hàng).
 * Đây là nơi DUY NHẤT định nghĩa thanh trên của `/`: chưa đăng nhập → "Đăng nhập", "Đăng ký";
 * đã đăng nhập (kể cả tài khoản không có vai trò nào biết) → tên cắt gọn. Có nút "Đăng xuất" (T091).
 * Mọi chỗ đọc người dùng an toàn khi `user == null`.
 */
export function CustomerLayout() {
  const { status, user, roles } = useSession()
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex min-h-15 w-full max-w-6xl items-center justify-between gap-3 px-4 py-2 md:px-6">
          <Link to="/" className="inline-flex min-h-11 shrink-0 items-center rounded-control text-xl leading-7 font-bold whitespace-nowrap text-brand">
            {BRAND_NAME}
          </Link>
          {status === "restoring" ? (
            <Skeleton className="h-6 w-28" />
          ) : status === "authenticated" && user ? (
            <AccountBar user={user} showRole={roles.some((role) => role !== "CUSTOMER")} />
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
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-4 px-4 py-4 md:px-6 md:py-6">
        <NoticeBanner />
        <Outlet />
      </main>
    </div>
  )
}
