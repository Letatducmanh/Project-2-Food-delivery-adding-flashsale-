import { canAccess, homeFor, isGuardedPath, pathOnly } from "@/features/auth/roles"

const AUTH_PAGES = new Set(["/dang-nhap", "/dang-ky", "/dang-ky-doi-tac"])

/**
 * Đường dẫn nội bộ an toàn để quay lại sau đăng nhập (contracts/ui-routes.md mục 4):
 * bắt đầu bằng đúng một `/` (không `//`, không `/\`), không ký tự điều khiển,
 * không bao giờ là trang xác thực. Lược đồ (`http:`, `javascript:`…) bị loại vì không bắt đầu bằng `/`.
 */
export function isSafeInternalPath(path: unknown): path is string {
  if (typeof path !== "string" || path.length === 0) return false
  if (!path.startsWith("/")) return false
  if (path.startsWith("//") || path.startsWith("/\\")) return false
  // eslint-disable-next-line no-control-regex
  if (/[\u0000-\u001f\u007f]/.test(path)) return false
  if (AUTH_PAGES.has(pathOnly(path))) return false
  return true
}

/** Chuyển `from` (chuỗi hoặc `{ pathname, search, hash }` của Router) thành chuỗi; hình dạng lạ → `undefined`. */
function fromToString(from: unknown): string | undefined {
  if (typeof from === "string") return from
  if (typeof from === "object" && from !== null) {
    const { pathname, search, hash } = from as Record<string, unknown>
    if (typeof pathname !== "string") return undefined
    return `${pathname}${typeof search === "string" ? search : ""}${typeof hash === "string" ? hash : ""}`
  }
  return undefined
}

/** Đích sau đăng nhập: `from` nếu an toàn và đủ vai trò, ngược lại khu mặc định. */
export function resolveAfterLogin(from: unknown, roles: readonly string[] | null | undefined): string {
  const candidate = fromToString(from)
  if (candidate !== undefined && isSafeInternalPath(candidate) && canAccess(candidate, roles)) {
    return candidate
  }
  return homeFor(roles)
}

/** Vị trí tối thiểu cần để quay lại (khớp `Location` của React Router). */
export interface LocationLike {
  pathname: string
  search: string
  hash: string
}

/**
 * `state` cho `navigate("/dang-nhap", { state })` khi khách chưa đăng nhập bấm "Thêm" (contracts/ui-routes-delta.md mục 4).
 * Cùng khóa `from` mà `RequireAuth` dùng; sau đăng nhập `resolveAfterLogin` trả lại đúng trang.
 */
export function loginRedirectState(location: LocationLike): { from: LocationLike } {
  return { from: { pathname: location.pathname, search: location.search, hash: location.hash } }
}

/** Đích sau đăng xuất (spec US7 kịch bản 1): khu cần đăng nhập → `/dang-nhap` (KHÔNG kèm `from`); ngược lại ở lại trang. */
export function postLogoutDestination(pathname: string): string {
  return isGuardedPath(pathname) ? "/dang-nhap" : pathname
}
