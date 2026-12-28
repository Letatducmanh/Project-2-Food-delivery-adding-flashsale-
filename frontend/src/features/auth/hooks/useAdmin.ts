import { useSession } from "@/features/auth/hooks/useSession"
import { isAdmin } from "@/features/auth/roles"

export interface UseAdmin {
  /** Mã người dùng (dùng làm phần của khóa truy vấn); `null` khi chưa đăng nhập. */
  userId: number | null
  /** Đã đăng nhập và có vai trò `ADMIN`. Đang khôi phục phiên → `false` (không gọi API). */
  isAdmin: boolean
}

/** Vai trò quản trị viên từ bản chụp phiên, cùng mẫu với `useMerchant`. Chỉ để trải nghiệm. */
export function useAdmin(): UseAdmin {
  const { status, user, roles } = useSession()
  return { userId: user?.id ?? null, isAdmin: status === "authenticated" && isAdmin(roles) }
}
