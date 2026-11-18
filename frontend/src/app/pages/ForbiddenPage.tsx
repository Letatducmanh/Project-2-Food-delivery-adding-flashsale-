import { ShieldAlert } from "lucide-react"
import { Link } from "react-router"
import { Button } from "@/components/ui/button"
import { useSession } from "@/features/auth/hooks/useSession"
import { homeFor } from "@/features/auth/roles"
import { BRAND_NAME } from "@/lib/constants"

/**
 * "Bạn không có quyền vào trang này". KHÔNG có đường dẫn riêng: `RequireRole` hiển thị tại đường đang mở.
 * Nút về khu mặc định của người dùng hiện tại (tài khoản không vai trò nào biết → `/`). Nút "Đăng xuất" nối ở T091.
 */
export function ForbiddenPage() {
  const { roles } = useSession()
  return (
    <div className="flex min-h-dvh flex-col items-center gap-6 px-4 py-8 sm:py-12">
      <Link to="/" className="rounded-control text-2xl leading-8 font-bold text-brand">
        {BRAND_NAME}
      </Link>
      <main className="flex w-full max-w-105 flex-col items-start gap-3 rounded-card border border-border bg-surface p-4 sm:p-6">
        <ShieldAlert className="size-6 text-foreground-muted" aria-hidden="true" />
        <h1 className="text-xl leading-7 font-semibold text-balance">Bạn không có quyền vào trang này</h1>
        <p className="text-base leading-6 text-foreground-muted">
          Tài khoản của bạn không được phép xem trang này. Hãy quay về trang dành cho tài khoản của bạn.
        </p>
        <Button asChild size="lg" className="mt-2 w-full sm:w-auto">
          <Link to={homeFor(roles)} replace>
            Về trang của bạn
          </Link>
        </Button>
      </main>
    </div>
  )
}
