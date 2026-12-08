import { useSession } from "@/features/auth/hooks/useSession"
import { isCustomer } from "@/features/auth/roles"
import type { SessionStatus } from "@/features/auth/session/sessionStore"

export interface UseCustomer {
  status: SessionStatus
  /** Mã người dùng (dùng làm phần của khóa truy vấn, D102); `null` khi chưa đăng nhập. */
  userId: number | null
  /** Đã đăng nhập và có vai trò `CUSTOMER`. Đang khôi phục phiên → `false` (không gọi giỏ). */
  isCustomer: boolean
}

/** Vai trò khách hàng từ bản chụp phiên (specs/009-giao-dien-dat-hang-cod/research.md D101). Chỉ để trải nghiệm. */
export function useCustomer(): UseCustomer {
  const { status, user, roles } = useSession()
  return {
    status,
    userId: user?.id ?? null,
    isCustomer: status === "authenticated" && isCustomer(roles),
  }
}
