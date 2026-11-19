import { z } from "zod"
import {
  logout as logoutApi,
  refresh as refreshApi,
  type LoginResponse,
  type SessionUser,
} from "@/features/auth/api/authApi"
import { ApiError, messageFor, normalizeAxiosError } from "@/lib/errors"

// Kho phiên (data-model.md mục 2 và 3): đăng nhập, khôi phục khi tải lại, làm mới một lần (single-flight),
// hết phiên và đồng bộ giữa các tab (US5). Đăng xuất ở US7.
// KHÔNG dùng đồng hồ máy khách, không đọc hay giải mã JWT, không dùng `expiresIn`: hết hạn chỉ biết qua phản hồi 401.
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
/** Tăng mỗi lần phiên đổi (đăng nhập, xóa, hết hạn): kết quả làm mới đến muộn của phiên cũ bị bỏ. */
let epoch = 0
/** Lời hứa làm mới đang chạy: mọi yêu cầu đồng thời chờ chung một lệnh `/auth/refresh`. */
let inflight: Promise<string> | null = null
/** Lời hứa khôi phục đang chạy: gọi `restoreSession` nhiều lần vẫn chỉ một lần khôi phục. */
let restoringPromise: Promise<void> | null = null
/** Lệnh đăng xuất nền đang chạy và số thứ tự của nó (lệnh cũ kết thúc không được tắt cờ của lệnh mới hơn). */
let logoutPromise: Promise<void> | null = null
let logoutSeq = 0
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
  epoch += 1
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
  epoch += 1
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

// ---------- Hết phiên ----------

export type ExpireReason = "expired" | "locked"

const EXPIRED_TEXT = messageFor({ kind: "http", status: 401, code: "INVALID_REFRESH_TOKEN" })
const LOCKED_TEXT = messageFor({ kind: "http", status: 403, code: "ACCOUNT_LOCKED" })

/**
 * Phiên không dùng được nữa (máy chủ khẳng định): xóa bản ghi và access token, về `anonymous`, đặt thông báo đúng nguyên nhân.
 * Đã là `anonymous` hoặc đang đăng xuất thì không dựng thông báo (401 đến muộn sau khi người dùng chủ động thoát).
 * Việc chuyển trang do `RequireAuth` làm; không điều hướng ở đây.
 */
export function expire(reason: ExpireReason): void {
  const quiet = state.status === "anonymous" || state.loggingOut
  accessToken = null
  epoch += 1
  removeStored()
  emit({
    ...state,
    status: "anonymous",
    user: null,
    notice: quiet
      ? state.notice
      : reason === "locked"
        ? { kind: "error", text: LOCKED_TEXT } // khóa: lỗi, giữ đỏ
        : { kind: "info", text: EXPIRED_TEXT }, // hết hạn: tông thông tin, không phải lỗi của người dùng
  })
}

// ---------- Làm mới một lần (single-flight) ----------

function unauthenticated(): ApiError {
  return new ApiError({
    kind: "http",
    status: 401,
    code: "UNAUTHENTICATED",
    message: messageFor({ kind: "http", status: 401, code: "UNAUTHENTICATED" }),
  })
}

/** Máy chủ khẳng định refresh token không dùng được → hết phiên; lỗi tạm thời (mạng, 429, 5xx…) thì KHÔNG xóa phiên. */
function expireIfRejected(error: ApiError): void {
  if (error.status === 400 || (error.status === 401 && error.code === "INVALID_REFRESH_TOKEN")) expire("expired")
  else if (error.status === 403 && error.code === "ACCOUNT_LOCKED") expire("locked")
}

/**
 * Làm mới access token bằng refresh token đã lưu. Mọi lời gọi đồng thời nhận CHUNG một lời hứa (một lệnh `/auth/refresh`);
 * `inflight` được xóa khi xong, kể cả thất bại. Trả access token mới (đã ghi vào bộ nhớ).
 * Không có bản ghi → `expire("expired")` và ném 401 UNAUTHENTICATED.
 */
export function refreshOnce(): Promise<string> {
  if (inflight) return inflight
  const record = readStoredRecord()
  if (!record) {
    expire("expired")
    return Promise.reject(unauthenticated())
  }
  const startEpoch = epoch
  const promise: Promise<string> = refreshApi(record.refreshToken)
    .then((response) => {
      // Phiên đã đổi (đăng xuất, tab khác xóa…) trong lúc chờ: bỏ kết quả của phiên cũ.
      if (epoch !== startEpoch) throw unauthenticated()
      accessToken = response.accessToken
      return response.accessToken
    })
    .catch((error: unknown) => {
      const apiError = normalizeAxiosError(error)
      if (epoch === startEpoch) expireIfRejected(apiError)
      throw apiError
    })
    .finally(() => {
      if (inflight === promise) inflight = null
    })
  inflight = promise
  return promise
}

// ---------- Khôi phục khi khởi động ----------

/**
 * Gọi một lần lúc khởi động (`main.tsx`). Không có bản ghi hợp lệ → `anonymous` ngay. Có bản ghi → `restoring`,
 * làm mới; OK → `authenticated`; máy chủ khẳng định không dùng được → `anonymous` kèm thông báo (xem `expire`);
 * mạng, 429, 5xx → `restore-failed` và bản ghi được GIỮ. Gọi nhiều lần cùng lúc (StrictMode) vẫn chỉ một lệnh refresh.
 */
export function restoreSession(): Promise<void> {
  if (restoringPromise) return restoringPromise
  if (state.status === "authenticated") return Promise.resolve()
  const record = readStoredRecord()
  if (!record) {
    emit({ ...state, status: "anonymous", user: null })
    return Promise.resolve()
  }
  emit({ ...state, status: "restoring", user: null })
  const promise: Promise<void> = refreshOnce()
    .then(
      () => {
        if (state.status === "restoring") emit({ ...state, status: "authenticated", user: record.user, notice: null })
      },
      () => {
        // `expire` đã đưa về `anonymous` nếu bị khẳng định không hợp lệ; còn lại là lỗi tạm thời.
        if (state.status === "restoring") emit({ ...state, status: "restore-failed", user: null })
      }
    )
    .finally(() => {
      if (restoringPromise === promise) restoringPromise = null
    })
  restoringPromise = promise
  return promise
}

/** Nút "Thử lại" ở trạng thái `restore-failed`: khôi phục lại từ bản ghi đã giữ. */
export function retryRestore(): Promise<void> {
  return restoreSession()
}

// ---------- Đăng xuất ----------

const NOT_CONFIRMED_TEXT =
  "Bạn đã đăng xuất trên thiết bị này. Chưa xác nhận được với máy chủ; hãy đăng nhập lại rồi đăng xuất lần nữa khi có mạng"

interface LogoutSnapshot {
  accessToken: string | null
  refreshToken: string
}

/** Gọi `POST /auth/logout` bằng bản chụp. 401 UNAUTHENTICATED → làm mới bằng refresh token đã chụp rồi gửi lại ĐÚNG MỘT lần. */
async function sendLogout(snapshot: LogoutSnapshot): Promise<void> {
  if (snapshot.accessToken) {
    try {
      await logoutApi({ accessToken: snapshot.accessToken, refreshToken: snapshot.refreshToken })
      return
    } catch (error) {
      const apiError = normalizeAxiosError(error)
      if (!(apiError.status === 401 && apiError.code === "UNAUTHENTICATED")) throw apiError
    }
  }
  // Không có access token (khôi phục thất bại rồi đăng xuất) hoặc token hết hạn: làm mới bằng bản chụp.
  // Token mới chỉ dùng cho đúng lệnh này, KHÔNG được đưa vào bộ nhớ của kho phiên.
  const renewed = await refreshApi(snapshot.refreshToken)
  await logoutApi({ accessToken: renewed.accessToken, refreshToken: snapshot.refreshToken })
}

/**
 * Đăng xuất thiết bị này (contracts/api-client.md mục 4). Thứ tự bắt buộc:
 * 1) chụp `{ accessToken, refreshToken }`; 2) XÓA phiên ở máy ngay (đồng bộ) và bật `loggingOut`; 3) gọi máy chủ ở nền;
 * 4) tắt `loggingOut` khi lệnh nền xong. Máy chủ lỗi (mạng, 5xx, 400…) thì phiên ở máy vẫn đã xóa và đặt `notice`
 * "chưa xác nhận". Gọi lại khi lệnh trước chưa xong thì trả chính lời hứa đó (một yêu cầu). Không bao giờ ném lỗi.
 */
export function logout(): Promise<void> {
  if (state.loggingOut && logoutPromise) return logoutPromise

  const record = readStoredRecord()
  const snapshot: LogoutSnapshot | null = record ? { accessToken, refreshToken: record.refreshToken } : null

  accessToken = null
  epoch += 1
  removeStored()
  if (!snapshot) {
    // Không có gì để thu hồi ở máy chủ: chỉ bảo đảm trạng thái ở máy là anonymous.
    if (state.status !== "anonymous") emit({ ...state, status: "anonymous", user: null })
    return Promise.resolve()
  }

  const seq = ++logoutSeq
  emit({ ...state, status: "anonymous", user: null, loggingOut: true, notice: null })
  const promise: Promise<void> = sendLogout(snapshot)
    .catch(() => {
      // Chỉ báo khi chưa có lần đăng xuất mới hơn và chưa có phiên mới (đăng nhập lại trong lúc chờ).
      if (seq === logoutSeq && state.status === "anonymous") {
        emit({ ...state, notice: { kind: "info", text: NOT_CONFIRMED_TEXT } })
      }
    })
    .finally(() => {
      if (seq === logoutSeq && state.loggingOut) emit({ ...state, loggingOut: false })
      if (logoutPromise === promise) logoutPromise = null
    })
  logoutPromise = promise
  return promise
}

// ---------- Đồng bộ giữa các tab ----------

/**
 * Tab khác xóa bản ghi (đăng xuất hoặc hết phiên ở tab đó) → tab này về `anonymous`, bỏ access token bộ nhớ, không thông báo.
 * Xử lý như `loggingOut`: cờ bật để `RequireAuth` chuyển `/dang-nhap` KHÔNG đặt `from` (máy dùng chung: người đăng nhập kế tiếp
 * không bị đưa về trang người trước vừa rời). Không có lệnh nền nào để chờ, nên cờ tắt khi trang đăng nhập đã hiện
 * (`releaseCrossTabLogout`, gọi từ `GuestOnly`) hoặc dự phòng sau 5 giây (tab không ở khu cần đăng nhập nên không có chuyển trang).
 * Tắt sớm hơn (ví dụ một macrotask) KHÔNG đủ: lần render thứ hai của `RequireAuth` đặt lại `from` trước khi chuyển trang xong.
 * Đánh đổi: hết phiên phát hiện ở tab khác thì không quay lại trang đang dở.
 * Bản ghi được thêm/đổi ở tab khác KHÔNG tự đăng nhập tab này (ngoài phạm vi). Sự kiện của khóa khác bị bỏ qua.
 */
let crossTabSeq = 0
const CROSS_TAB_FALLBACK_MS = 5000

/** Tắt cờ `loggingOut` do sự kiện `storage` bật (không đụng cờ của lần đăng xuất chủ động đang chạy). */
export function releaseCrossTabLogout(): void {
  if (state.loggingOut && !logoutPromise) emit({ ...state, loggingOut: false })
}

function onStorage(event: StorageEvent): void {
  const removed = event.key === STORAGE_KEY ? event.newValue === null : event.key === null
  if (!removed) return
  if (event.key === null && localStorage.getItem(STORAGE_KEY) !== null) return
  if (state.status === "anonymous") return
  accessToken = null
  epoch += 1
  emit({ ...state, status: "anonymous", user: null, loggingOut: true })
  const seq = ++crossTabSeq
  setTimeout(() => {
    // Dự phòng. Không tắt nếu có sự kiện mới hơn; `releaseCrossTabLogout` không đụng lần đăng xuất chủ động.
    if (seq === crossTabSeq) releaseCrossTabLogout()
  }, CROSS_TAB_FALLBACK_MS)
}

if (typeof window !== "undefined") window.addEventListener("storage", onStorage)

/** Chỉ dùng trong test: đưa kho về trạng thái ban đầu. */
export function resetSessionStoreForTests(): void {
  accessToken = null
  epoch = 0
  inflight = null
  restoringPromise = null
  logoutPromise = null
  logoutSeq = 0
  crossTabSeq += 1
  state = initialState
}
