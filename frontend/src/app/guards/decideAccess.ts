import type { SessionStatus } from "@/features/auth/session/sessionStore"

export type AccessDecision =
  | { action: "wait" }
  | { action: "error" }
  | { action: "login"; keepFrom: boolean }
  | { action: "forbidden" }
  | { action: "allow" }

export interface DecideAccessInput {
  status: SessionStatus
  roles: readonly string[] | null | undefined
  /** Vai trò cần có; bỏ trống thì chỉ cần đã đăng nhập. */
  requiredRole?: string
  /** Người dùng vừa bấm "Đăng xuất": khi chuyển sang đăng nhập thì KHÔNG đặt `from`. */
  loggingOut: boolean
}

/**
 * Quyết định của RequireAuth + RequireRole (contracts/ui-routes.md mục 3). Hàm thuần, chỉ để trải nghiệm;
 * bảo mật thật do Gateway và service.
 */
export function decideAccess({ status, roles, requiredRole, loggingOut }: DecideAccessInput): AccessDecision {
  switch (status) {
    case "restoring":
      return { action: "wait" }
    case "restore-failed":
      return { action: "error" }
    case "anonymous":
      return { action: "login", keepFrom: !loggingOut }
    case "authenticated":
      if (requiredRole && !(roles ?? []).includes(requiredRole)) return { action: "forbidden" }
      return { action: "allow" }
  }
}
