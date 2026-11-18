import axios from "axios"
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
  // `refresh` và `expire` (làm mới một lần, hết phiên) được thêm ở T081; chưa có ở bước này.
}

/**
 * Gắn `Authorization: Bearer <token>` khi có token, yêu cầu không mang cờ `skipAuthRefresh` và
 * người gọi chưa tự đặt `Authorization`. Chuẩn hóa mọi lỗi thành `ApiError`.
 * Trả về hàm gỡ (dùng khi cài lại trong test).
 */
export function installAuthInterceptors({ getAccessToken }: AuthInterceptorOptions): () => void {
  const requestId = http.interceptors.request.use((config) => {
    if (!config.skipAuthRefresh && !config.headers.has("Authorization")) {
      const token = getAccessToken()
      if (token) config.headers.set("Authorization", `Bearer ${token}`)
    }
    return config
  })
  const responseId = http.interceptors.response.use(
    (response) => response,
    (error: unknown) => Promise.reject(normalizeAxiosError(error))
  )
  return () => {
    http.interceptors.request.eject(requestId)
    http.interceptors.response.eject(responseId)
  }
}
