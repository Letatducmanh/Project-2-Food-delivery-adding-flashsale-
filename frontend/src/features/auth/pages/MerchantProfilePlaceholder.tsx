import { SignedOutNotice } from "@/features/auth/components/SignedOutNotice"
import { useSession } from "@/features/auth/hooks/useSession"
import { rolesLabel } from "@/features/auth/roles"

/** `/nha-hang/ho-so` giữ chỗ: tên và vai trò. An toàn khi `user == null`. Nút "Đăng xuất" thêm ở T091. */
export function MerchantProfilePlaceholder() {
  const { user, roles } = useSession()
  if (!user) return <SignedOutNotice />
  return (
    <section className="flex max-w-105 flex-col gap-2 py-2">
      <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Hồ sơ quán</h1>
      <p className="truncate text-lg leading-7 font-semibold" title={user.fullName}>
        {user.fullName}
      </p>
      <p className="text-base leading-6 text-foreground-muted">{rolesLabel(roles)}</p>
      <p className="text-base leading-6 text-foreground-muted">Hồ sơ quán sẽ được khai ở bước sau.</p>
    </section>
  )
}
