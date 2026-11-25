import { SignedOutNotice } from "@/features/auth/components/SignedOutNotice"
import { useSession } from "@/features/auth/hooks/useSession"
import { rolesLabel } from "@/features/auth/roles"

/** `/quan-tri/tong-quan` giữ chỗ: tên và vai trò. An toàn khi `user == null`. Nút "Đăng xuất" thêm ở T091. */
export function AdminOverviewPlaceholder() {
  const { user, roles } = useSession()
  if (!user) return <SignedOutNotice />
  return (
    <section className="flex max-w-105 flex-col gap-2 py-2">
      <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Tổng quan quản trị</h1>
      <p className="truncate text-lg leading-7 font-semibold" title={user.fullName}>
        {user.fullName}
      </p>
      <p className="text-base leading-6 text-foreground-muted">{rolesLabel(roles)}</p>
      <p className="text-base leading-6 text-foreground-muted">Các mục quản trị sẽ có ở bước sau.</p>
    </section>
  )
}
