import { Outlet } from "react-router"
import { Logo } from "@/components/brand/Logo"
import { AccountBar } from "@/features/auth/components/AccountBar"
import { useSession } from "@/features/auth/hooks/useSession"

/** Khung quản trị viên, bản tối giản (chưa thanh bên). Có nút "Đăng xuất" (T091). An toàn khi `user == null`. */
export function AdminLayout() {
  const { user } = useSession()
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex min-h-15 w-full max-w-6xl items-center justify-between gap-3 px-4 py-2 md:px-6">
          <Logo to="/quan-tri/tong-quan" size="auto" />
          {user ? <AccountBar user={user} /> : null}
        </div>
      </header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-4 px-4 py-4 md:px-6 md:py-6">
        <Outlet />
      </main>
    </div>
  )
}
