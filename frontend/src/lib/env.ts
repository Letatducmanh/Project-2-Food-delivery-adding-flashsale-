/** Lỗi cấu hình lúc khởi động: `main.tsx` bắt lỗi này và hiện màn hình lỗi, không im lặng. */
export class ConfigError extends Error {
  constructor(message: string) {
    super(message)
    this.name = "ConfigError"
  }
}

/**
 * Đọc địa chỉ API Gateway từ `VITE_API_BASE_URL`.
 * Thiếu, rỗng hoặc không phải URL http(s) hợp lệ thì ném `ConfigError` bằng tiếng Việt.
 * Trả về địa chỉ đã bỏ dấu `/` ở cuối.
 */
export function readApiBaseUrl(raw: unknown = import.meta.env.VITE_API_BASE_URL): string {
  const fail = () =>
    new ConfigError(
      "Thiếu hoặc sai cấu hình VITE_API_BASE_URL. Sao chép frontend/.env.example thành frontend/.env.local, " +
        "đặt địa chỉ API Gateway (ví dụ http://localhost:8080) rồi chạy lại."
    )
  if (typeof raw !== "string" || raw.trim() === "") throw fail()
  let url: URL
  try {
    url = new URL(raw.trim())
  } catch {
    throw fail()
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") throw fail()
  return url.toString().replace(/\/+$/, "")
}
