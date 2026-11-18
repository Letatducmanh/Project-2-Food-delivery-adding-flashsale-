import { Link, Outlet } from "react-router"
import { useSession } from "@/features/auth/hooks/useSession"
import { rolesLabel } from "@/features/auth/roles"
import { BRAND_NAME } from "@/lib/constants"

/** Khung quản trị viên, bản tối giản (chưa thanh bên). Nút "Đăng xuất" thêm ở T091. An toàn khi `user == null`. */
export function AdminLayout() {
  const { user, roles } = useSession()
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex min-h-15 w-full max-w-6xl items-center justify-between gap-3 px-4 py-2 md:px-6">
          <Link to="/quan-tri/tong-quan" className="shrink-0 rounded-control text-xl leading-7 font-bold whitespace-nowrap text-brand">
            {BRAND_NAME}
          </Link>
          {user ? (
            <div className="flex min-w-0 flex-col items-end text-right">
              <p className="max-w-full truncate text-base leading-6 font-medium" title={user.fullName}>
                {user.fullName}
              </p>
              <p className="text-xs leading-4 text-foreground-muted">{rolesLabel(roles)}</p>
            </div>
          ) : null}
        </div>
      </header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-4 px-4 py-4 md:px-6 md:py-6">
        <Outlet />
      </main>
    </div>
  )
}
