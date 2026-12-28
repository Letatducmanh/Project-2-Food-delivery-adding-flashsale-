import { isAxiosError } from "axios"

/** Lỗi đã chuẩn hóa (data-model.md mục 4). `message` là câu tiếng Việt để hiển thị cho người dùng. */
export class ApiError extends Error {
  readonly kind: "network" | "timeout" | "http"
  readonly status?: number
  readonly code?: string
  readonly fieldErrors: Record<string, string>
  readonly traceId?: string
  /** `details` của thân lỗi khi là đối tượng JSON (009, D103). Người dùng phải kiểm bằng zod trước khi đọc. */
  readonly details?: Record<string, unknown>
  /** `message` của thân lỗi máy chủ (chuỗi không rỗng); KHÔNG phải câu hiển thị mặc định. */
  readonly serverMessage?: string

  constructor(init: {
    kind: "network" | "timeout" | "http"
    message: string
    status?: number
    code?: string
    fieldErrors?: Record<string, string>
    traceId?: string
    details?: Record<string, unknown>
    serverMessage?: string
  }) {
    super(init.message)
    this.name = "ApiError"
    this.kind = init.kind
    this.status = init.status
    this.code = init.code
    this.fieldErrors = init.fieldErrors ?? {}
    this.traceId = init.traceId
    this.details = init.details
    this.serverMessage = init.serverMessage
  }
}

/** Bấm lại đúng thao tác đó là đủ: mất mạng, hết giờ chờ, bấm quá nhanh, máy chủ bận. */
export function isTransient({ kind, status }: ApiError): boolean {
  return kind !== "http" || status === undefined || status === 429 || status >= 500
}

export interface MessageInput {
  kind: "network" | "timeout" | "http"
  status?: number
  code?: string
  /** `message` của thân lỗi máy chủ; chỉ dùng cho lỗi nghiệp vụ đã biết (VALIDATION_ERROR). */
  serverMessage?: string
  fieldErrors?: Record<string, string>
}

const SESSION_EXPIRED = "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"

/** Thông báo hiển thị theo bảng mục 5 của contracts/api-client.md. Không bao giờ trả chuỗi rỗng. */
export function messageFor(input: MessageInput): string {
  const { kind, status, code, serverMessage, fieldErrors } = input
  if (kind === "network") return "Không kết nối được tới hệ thống. Kiểm tra mạng rồi thử lại"
  if (kind === "timeout") return "Hệ thống phản hồi quá chậm. Vui lòng thử lại"

  switch (code) {
    case "INVALID_CREDENTIALS":
      return "Email hoặc mật khẩu không đúng"
    case "ACCOUNT_LOCKED":
      return "Tài khoản đã bị khóa"
    case "INVALID_REFRESH_TOKEN":
    case "UNAUTHENTICATED":
      return SESSION_EXPIRED
    case "VALIDATION_ERROR":
      return serverMessage?.trim() || "Dữ liệu không hợp lệ"
    case "CONFLICT": {
      const joined = Object.values(fieldErrors ?? {}).join(". ")
      return joined || "Thông tin đã được dùng"
    }
    default:
      break
  }

  if (status === 429 || code === "TOO_MANY_REQUESTS") {
    return "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"
  }
  if (status !== undefined && status >= 500) return "Hệ thống đang bận, vui lòng thử lại sau"
  return "Đã xảy ra lỗi, vui lòng thử lại"
}

function asString(value: unknown): string | undefined {
  return typeof value === "string" && value.trim() !== "" ? value : undefined
}

function readFieldErrors(body: Record<string, unknown>): Record<string, string> {
  const result: Record<string, string> = {}
  const list = body.errors
  if (!Array.isArray(list)) return result
  for (const item of list) {
    if (typeof item !== "object" || item === null) continue
    const field = asString((item as Record<string, unknown>).field)
    const message = asString((item as Record<string, unknown>).message)
    if (field && message && !(field in result)) result[field] = message
  }
  return result
}

/** Chuẩn hóa mọi lỗi (Axios hoặc lạ) thành `ApiError`. Không nuốt lỗi: luôn có `message` để hiển thị. */
export function normalizeAxiosError(error: unknown): ApiError {
  if (error instanceof ApiError) return error

  if (isAxiosError(error)) {
    if (!error.response) {
      const timedOut = error.code === "ECONNABORTED" || error.code === "ETIMEDOUT"
      const kind = timedOut ? "timeout" : "network"
      return new ApiError({ kind, message: messageFor({ kind }) })
    }
    const status = error.response.status
    const raw = error.response.data
    const body = typeof raw === "object" && raw !== null ? (raw as Record<string, unknown>) : {}
    const code = asString(body.code)
    const traceId = asString(body.traceId)
    const fieldErrors = readFieldErrors(body)
    const serverMessage = asString(body.message)
    const rawDetails = body.details
    const details =
      typeof rawDetails === "object" && rawDetails !== null && !Array.isArray(rawDetails)
        ? (rawDetails as Record<string, unknown>)
        : undefined
    return new ApiError({
      kind: "http",
      status,
      code,
      traceId,
      fieldErrors,
      details,
      serverMessage,
      message: messageFor({ kind: "http", status, code, serverMessage, fieldErrors }),
    })
  }

  return new ApiError({ kind: "http", message: messageFor({ kind: "http" }) })
}
