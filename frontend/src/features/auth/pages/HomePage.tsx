import { Link } from "react-router"
import { useSession } from "@/features/auth/hooks/useSession"
import { rolesLabel } from "@/features/auth/roles"

/**
 * `/` giữ chỗ (công khai). Chỉ làm phần nội dung: thanh trên do `CustomerLayout` sở hữu.
 * Chưa có tìm kiếm, danh sách quán, Flash Sale, giỏ hàng, tab dưới (tính năng sau).
 * Người dùng không có vai trò nào biết vẫn được xem như người đã đăng nhập.
 */
export function HomePage() {
  const { status, user, roles } = useSession()

  if (status === "authenticated" && user) {
    const label = rolesLabel(roles)
    return (
      <section className="flex max-w-105 flex-col gap-2 py-2">
        <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Xin chào</h1>
        <p className="truncate text-lg leading-7 font-semibold" title={user.fullName}>
          {user.fullName}
        </p>
        {label ? <p className="text-base leading-6 text-foreground-muted">{label}</p> : null}
        <p className="text-base leading-6 text-foreground-muted">Trang chủ sẽ có ở bước sau.</p>
      </section>
    )
  }

  return (
    <section className="flex max-w-105 flex-col items-start gap-2 py-2">
      <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Trang chủ</h1>
      <p className="text-base leading-6 text-foreground-muted">Trang chủ sẽ có ở bước sau.</p>
      <Link
        to="/dang-ky-doi-tac"
        className="inline-flex min-h-11 items-center rounded-control font-medium text-action underline underline-offset-4 hover:text-action-hover"
      >
        Đăng ký đối tác
      </Link>
    </section>
  )
}
