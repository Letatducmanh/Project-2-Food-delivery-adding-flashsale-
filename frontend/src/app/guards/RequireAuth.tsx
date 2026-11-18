import { Navigate, Outlet, useLocation } from "react-router"
import { decideAccess } from "@/app/guards/decideAccess"
import { ErrorState } from "@/components/ErrorState"
import { PageSkeleton } from "@/components/PageSkeleton"
import { useSession } from "@/features/auth/hooks/useSession"
import { retryRestore } from "@/features/auth/session/sessionStore"

/**
 * Bọc `/nha-hang/*` và `/quan-tri/*` (contracts/ui-routes.md mục 3). Chỉ để trải nghiệm; bảo mật thật do Gateway.
 * - đang khôi phục → khung xương (không nháy trang);
 * - khôi phục thất bại → lỗi + "Thử lại";
 * - chưa đăng nhập → `/dang-nhap` kèm `from`, TRỪ khi người dùng vừa bấm "Đăng xuất" (`loggingOut`): không đặt `from`.
 */
export function RequireAuth() {
  const { status, roles, loggingOut } = useSession()
  const { pathname, search, hash } = useLocation()
  const decision = decideAccess({ status, roles, loggingOut })

  switch (decision.action) {
    case "wait":
      return <PageSkeleton />
    case "error":
      return (
        <ErrorState
          message="Chưa khôi phục được phiên đăng nhập do lỗi mạng hoặc hệ thống. Bạn vẫn đang đăng nhập; thử lại sau ít phút."
          onRetry={retryRestore}
        />
      )
    case "login":
      return (
        <Navigate
          to="/dang-nhap"
          replace
          state={decision.keepFrom ? { from: { pathname, search, hash } } : undefined}
        />
      )
    default:
      return <Outlet />
  }
}
