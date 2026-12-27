import { useSession } from "@/features/auth/hooks/useSession"
import { isMerchant } from "@/features/auth/roles"
import type { SessionStatus } from "@/features/auth/session/sessionStore"

export interface UseMerchant {
  status: SessionStatus
  /** Mã người dùng (dùng làm phần của khóa truy vấn); `null` khi chưa đăng nhập. */
  userId: number | null
  /** Đã đăng nhập và có vai trò `MERCHANT`. Đang khôi phục phiên → `false` (không gọi API). */
  isMerchant: boolean
}

/** Vai trò chủ nhà hàng từ bản chụp phiên, cùng mẫu với `useCustomer`. Chỉ để trải nghiệm. */
export function useMerchant(): UseMerchant {
  const { status, user, roles } = useSession()
  return {
    status,
    userId: user?.id ?? null,
    isMerchant: status === "authenticated" && isMerchant(roles),
  }
}
