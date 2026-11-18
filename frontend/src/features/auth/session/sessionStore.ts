import { z } from "zod"
import type { LoginResponse, SessionUser } from "@/features/auth/api/authApi"

// Kho phiên (data-model.md mục 2 và 3). Phần cơ bản của giai đoạn B: khôi phục khi tải lại, làm mới,
// đồng bộ tab thêm ở US5 (T080–T082); đăng xuất ở US7.
// Quy tắc: access token CHỈ nằm trong biến bộ nhớ của mô-đun này; không bao giờ ghi vào localStorage,
// URL, trạng thái điều hướng hay console. Mật khẩu không bao giờ vào kho này.

export const STORAGE_KEY = "giaodoan.session.v1"

export type SessionStatus = "restoring" | "authenticated" | "anonymous" | "restore-failed"

export interface Notice {
  kind: "info" | "success" | "error"
  text: string
}

export interface SessionState {
  status: SessionStatus
  user: SessionUser | null
  /** Bật từ lúc bấm "Đăng xuất" tới khi lệnh đăng xuất ở nền xong; `RequireAuth` đọc cờ này để không đặt `from`. */
  loggingOut: boolean
  /** Thông báo hiển thị một lần (hết hạn, khóa, đăng xuất chưa xác nhận…). */
  notice: Notice | null
}

const storedRecordSchema = z.object({
  v: z.literal(1),
  refreshToken: z.string().min(1),
  user: z.object({
    id: z.number().int(),
    email: z.string(),
    fullName: z.string(),
    roles: z.array(z.string()),
  }),
})

export type StoredRecord = z.infer<typeof storedRecordSchema>

const initialState: SessionState = { status: "anonymous", user: null, loggingOut: false, notice: null }

let state: SessionState = initialState
let accessToken: string | null = null
const listeners = new Set<() => void>()

function emit(next: SessionState): void {
  state = next
  for (const listener of [...listeners]) listener()
}

function removeStored(): void {
  try {
    localStorage.removeItem(STORAGE_KEY)
  } catch {
    // Bộ nhớ trình duyệt bị chặn: coi như không có bản ghi.
  }
}

/** Đọc và kiểm bản ghi đã lưu. JSON hỏng, thiếu trường, sai kiểu hoặc `v` lạ → xóa bản ghi và trả `null`. */
export function readStoredRecord(): StoredRecord | null {
  let raw: string | null
  try {
    raw = localStorage.getItem(STORAGE_KEY)
  } catch {
    return null
  }
  if (raw === null) return null
  try {
    return storedRecordSchema.parse(JSON.parse(raw))
  } catch {
    removeStored()
    return null
  }
}

// ---------- useSyncExternalStore ----------

export function getState(): SessionState {
  return state
}

export function subscribe(listener: () => void): () => void {
  listeners.add(listener)
  return () => {
    listeners.delete(listener)
  }
}

// ---------- Token ----------

/** Access token trong bộ nhớ hoặc `null`. Dùng cho bộ chặn của Axios (T041). */
export function getAccessToken(): string | null {
  return accessToken
}

// ---------- Phiên ----------

/** Đăng nhập thành công: access token vào bộ nhớ; refresh token và user vào localStorage. */
export function setSession(login: Pick<LoginResponse, "accessToken" | "refreshToken" | "user">): void {
  const user: SessionUser = {
    id: login.user.id,
    email: login.user.email,
    fullName: login.user.fullName,
    roles: [...login.user.roles],
  }
  accessToken = login.accessToken
  const record: StoredRecord = { v: 1, refreshToken: login.refreshToken, user }
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(record))
  } catch {
    // Không lưu được (chế độ riêng tư…): phiên vẫn dùng được trong tab này, chỉ không giữ qua tải lại.
  }
  emit({ status: "authenticated", user, loggingOut: false, notice: null })
}

/** Xóa cả bản ghi lưu trữ lẫn access token; trạng thái về `anonymous`. Không đụng `notice` và `loggingOut`. */
export function clearSession(): void {
  accessToken = null
  removeStored()
  emit({ ...state, status: "anonymous", user: null })
}

// ---------- Thông báo một lần ----------

export function setNotice(notice: Notice | null): void {
  emit({ ...state, notice })
}

/** Lấy thông báo hiện có rồi xóa khỏi kho (hiển thị một lần). */
export function consumeNotice(): Notice | null {
  const current = state.notice
  if (current) emit({ ...state, notice: null })
  return current
}

/** STUB: bản thật (làm mới phiên khi khôi phục thất bại) ở T080. Chưa làm gì. */
export function retryRestore(): void {
  // Cố ý để trống tới T080.
}

/** Chỉ dùng trong test: đưa kho về trạng thái ban đầu. */
export function resetSessionStoreForTests(): void {
  accessToken = null
  state = initialState
}
