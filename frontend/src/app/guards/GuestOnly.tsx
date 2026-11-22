import { useEffect } from "react"
import { Navigate, Outlet, useLocation } from "react-router"
import { RestoreFailedView, RestoringView } from "@/components/RestoreFrame"
import { useSession } from "@/features/auth/hooks/useSession"
import { resolveAfterLogin } from "@/features/auth/redirect"
import { releaseCrossTabLogout, retryRestore } from "@/features/auth/session/sessionStore"

/**
 * Bọc `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` (FR-023): không nháy form khi đang khôi phục.
 * Đã đăng nhập → chuyển tới khu mặc định. Nếu có `from` hợp lệ trong trạng thái điều hướng (vừa đăng nhập xong từ
 * trang cần đăng nhập) thì quay lại đó, cùng quy tắc với `resolveAfterLogin` để không tranh nhau với `navigate` của form.
 */
export function GuestOnly() {
  const { status, roles } = useSession()
  const location = useLocation()
  // Trang xác thực đã hiện (sau khi RequireAuth chuyển tới): tab khác đã xóa phiên thì hết cần chặn `from`.
  useEffect(() => {
    releaseCrossTabLogout()
  }, [])

  switch (status) {
    case "restoring":
      return <RestoringView variant="auth" />
    case "restore-failed":
      return <RestoreFailedView variant="auth" onRetry={retryRestore} />
    case "authenticated": {
      const from = (location.state as { from?: unknown } | null)?.from
      return <Navigate to={resolveAfterLogin(from, roles)} replace />
    }
    default:
      return <Outlet />
  }
}
