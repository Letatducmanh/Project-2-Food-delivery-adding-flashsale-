import { Navigate, Outlet, useLocation } from "react-router"
import { decideAccess } from "@/app/guards/decideAccess"
import { RestoreFailedView, RestoringView } from "@/components/RestoreFrame"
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
      return <RestoringView variant="app" />
    case "error":
      return <RestoreFailedView variant="app" onRetry={retryRestore} />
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
