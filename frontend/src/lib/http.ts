import axios, { isAxiosError } from "axios"
import { normalizeAxiosError } from "@/lib/errors"

declare module "axios" {
  interface AxiosRequestConfig {
    /** Yêu cầu không gắn `Authorization` và không bao giờ đi vào nhánh làm mới (đăng nhập, đăng ký, làm mới). */
    skipAuthRefresh?: boolean
    /** Đã thử lại một lần sau khi làm mới token (mỗi yêu cầu thử lại tối đa một lần). */
    _retried?: boolean
  }
}

/**
 * Instance Axios DUY NHẤT của ứng dụng (contracts/api-client.md mục 1). Không tạo instance thứ hai.
 * `baseURL` được đặt lúc khởi động bằng `configureHttp` (địa chỉ đọc từ `env.ts` ở `main.tsx`),
 * để lỗi cấu hình hiện thành màn hình lỗi thay vì làm hỏng việc nạp mô-đun.
 * Mô-đun này KHÔNG import sessionStore (tránh vòng import): `main.tsx` nối hai bên.
 */
export const http = axios.create({
  timeout: 15000,
  headers: { "Content-Type": "application/json" },
})

export function configureHttp(baseURL: string): void {
  http.defaults.baseURL = baseURL
}

export interface AuthInterceptorOptions {
  /** Access token trong bộ nhớ hoặc `null`. */
  getAccessToken: () => string | null
  /** Làm mới một lần (single-flight), trả access token mới. Thiếu thì tắt nhánh làm mới (test cũ, tiện ích). */
  refresh?: () => Promise<string>
  /** Phiên hết hiệu lực (xóa bản ghi và token, đặt thông báo). */
  expire?: (reason: "expired" | "locked") => void
}

/**
 * Yêu cầu `responseType: "blob"` nhận cả thân lỗi dưới dạng `Blob`: đọc ra JSON để thấy `code`, nếu không thì `401` không
 * làm mới được token. Đọc không được thì giữ nguyên thân.
 */
async function parseBlobErrorBody(error: unknown): Promise<void> {
  if (!isAxiosError(error) || !(error.response?.data instanceof Blob)) return
  try {
    error.response.data = JSON.parse(await error.response.data.text())
  } catch {
    // Không phải JSON (trang lỗi của máy chủ trung gian): xử lý như lỗi không có thân.
  }
}

/**
 * Gắn `Authorization: Bearer <token>` khi có token, yêu cầu không mang cờ `skipAuthRefresh` và
 * người gọi chưa tự đặt `Authorization`. Chuẩn hóa mọi lỗi thành `ApiError`.
 * Làm mới (contracts/api-client.md mục 3): CHỈ `401` có `code === "UNAUTHENTICATED"` của yêu cầu không có `skipAuthRefresh`
 * kích hoạt `refresh()`; mọi yêu cầu đồng thời chờ chung một lệnh; yêu cầu được gửi lại đúng một lần (`_retried`);
 * vẫn 401 sau khi thử lại → `expire("expired")`. Lỗi tạm thời khi làm mới (mạng, 429, 5xx) không xóa phiên.
 * Không điều hướng trong mã Axios.
 * Trả về hàm gỡ (dùng khi cài lại trong test).
 */
export function installAuthInterceptors({ getAccessToken, refresh, expire }: AuthInterceptorOptions): () => void {
  const requestId = http.interceptors.request.use((config) => {
    if (!config.skipAuthRefresh && !config.headers.has("Authorization")) {
      const token = getAccessToken()
      if (token) config.headers.set("Authorization", `Bearer ${token}`)
    }
    return config
  })
  const responseId = http.interceptors.response.use(
    (response) => response,
    async (error: unknown) => {
      await parseBlobErrorBody(error)
      const apiError = normalizeAxiosError(error)
      const config = isAxiosError(error) ? error.config : undefined
      const needsRefresh =
        refresh !== undefined &&
        config !== undefined &&
        !config.skipAuthRefresh &&
        apiError.status === 401 &&
        apiError.code === "UNAUTHENTICATED"
      if (!needsRefresh || !config || !refresh) throw apiError

      // Đã thử lại một lần mà vẫn 401: phiên bị thu hồi, không thử lần hai.
      if (config._retried) {
        expire?.("expired")
        throw apiError
      }
      let token: string
      try {
        token = await refresh()
      } catch (refreshError) {
        // Hết phiên đã được `refresh` xử lý (expire); lỗi tạm thời thì giữ phiên. Yêu cầu gốc thất bại.
        throw normalizeAxiosError(refreshError)
      }
      config._retried = true
      config.headers.set("Authorization", `Bearer ${token}`)
      return http.request(config)
    }
  )
  return () => {
    http.interceptors.request.eject(requestId)
    http.interceptors.response.eject(responseId)
  }
}
