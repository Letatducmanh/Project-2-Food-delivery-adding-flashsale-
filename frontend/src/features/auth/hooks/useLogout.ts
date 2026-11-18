import { useCallback } from "react"
import { useLocation, useNavigate } from "react-router"
import { useSession } from "@/features/auth/hooks/useSession"
import { postLogoutDestination } from "@/features/auth/redirect"
import { logout } from "@/features/auth/session/sessionStore"

/**
 * Đăng xuất thiết bị này. `logout()` xóa phiên ở máy NGAY (đồng bộ) rồi gọi máy chủ ở nền; hook điều hướng theo nơi đang đứng:
 * khu cần đăng nhập (`/nha-hang/*`, `/quan-tri/*`, kể cả trang "không có quyền" tại đó) → `/dang-nhap` KHÔNG kèm `from`;
 * trang công khai (ví dụ `/`) → ở lại (chế độ khách). Không bao giờ ném lỗi.
 */
export function useLogout() {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const { loggingOut } = useSession()

  const run = useCallback((): Promise<void> => {
    const destination = postLogoutDestination(pathname)
    const done = logout()
    // Không đặt state: người đăng nhập kế tiếp (máy dùng chung) không bị đưa về trang vừa rời.
    if (destination !== pathname) navigate(destination, { replace: true })
    return done
  }, [navigate, pathname])

  return { logout: run, isLoggingOut: loggingOut }
}
