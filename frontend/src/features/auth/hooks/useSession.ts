import { useSyncExternalStore } from "react"
import { getState, subscribe, type SessionState } from "@/features/auth/session/sessionStore"

export interface UseSession extends SessionState {
  /** Vai trò của người dùng; mảng rỗng khi chưa đăng nhập (luôn an toàn khi `user == null`). */
  roles: readonly string[]
}

const NO_ROLES: readonly string[] = []

/** Đọc kho phiên. An toàn khi `user == null`: `roles` luôn là mảng. */
export function useSession(): UseSession {
  const state = useSyncExternalStore(subscribe, getState, getState)
  return { ...state, roles: state.user?.roles ?? NO_ROLES }
}
