import { Outlet } from "react-router"
import { decideAccess } from "@/app/guards/decideAccess"
import { ForbiddenPage } from "@/app/pages/ForbiddenPage"
import { useSession } from "@/features/auth/hooks/useSession"
import type { Role } from "@/features/auth/roles"

/**
 * Đặt BÊN TRONG `RequireAuth`. Sai vai trò → hiện "không có quyền" ngay tại đường dẫn đang mở (không chuyển hướng).
 * Chỉ để trải nghiệm; Gateway và service vẫn từ chối thật (FR-022).
 */
export function RequireRole({ role }: { role: Role }) {
  const { status, roles, loggingOut } = useSession()
  const decision = decideAccess({ status, roles, requiredRole: role, loggingOut })
  return decision.action === "forbidden" ? <ForbiddenPage /> : <Outlet />
}
