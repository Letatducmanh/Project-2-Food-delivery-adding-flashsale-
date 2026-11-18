import { Navigate, Outlet, useLocation } from "react-router"
import { ErrorState } from "@/components/ErrorState"
import { PageSkeleton } from "@/components/PageSkeleton"
import { useSession } from "@/features/auth/hooks/useSession"
import { resolveAfterLogin } from "@/features/auth/redirect"
import { retryRestore } from "@/features/auth/session/sessionStore"

/**
 * Bọc `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` (FR-023): không nháy form khi đang khôi phục.
 * Đã đăng nhập → chuyển tới khu mặc định. Nếu có `from` hợp lệ trong trạng thái điều hướng (vừa đăng nhập xong từ
 * trang cần đăng nhập) thì quay lại đó, cùng quy tắc với `resolveAfterLogin` để không tranh nhau với `navigate` của form.
 */
export function GuestOnly() {
  const { status, roles } = useSession()
  const location = useLocation()

  switch (status) {
    case "restoring":
      return <PageSkeleton />
    case "restore-failed":
      // `retryRestore` là stub rỗng tới T080, nên nút "Thử lại" chưa có tác dụng cho tới US5.
      return (
        <ErrorState
          message="Chưa khôi phục được phiên đăng nhập do lỗi mạng hoặc hệ thống. Thử lại sau ít phút."
          onRetry={retryRestore}
        />
      )
    case "authenticated": {
      const from = (location.state as { from?: unknown } | null)?.from
      return <Navigate to={resolveAfterLogin(from, roles)} replace />
    }
    default:
      return <Outlet />
  }
}
