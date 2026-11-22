import type { ApiError } from "@/lib/errors"

/** Phần của react-hook-form cần dùng (khai báo bằng phương thức để nhận được `UseFormReturn` của mọi form). */
export interface ServerErrorForm {
  setError(name: never, error: { type: string; message: string }): void
  resetField(name: never): void
  setFocus(name: never): void
}

// Lỗi nghiệp vụ đã biết: người dùng không cần mã tham chiếu (chỉ lỗi bất ngờ và 5xx mới hiện).
const BUSINESS_CODES = new Set([
  "INVALID_CREDENTIALS",
  "ACCOUNT_LOCKED",
  "VALIDATION_ERROR",
  "CONFLICT",
  "TOO_MANY_REQUESTS",
  "INVALID_REFRESH_TOKEN",
  "UNAUTHENTICATED",
])

function traceFor(error: ApiError): string | undefined {
  const server = error.status !== undefined && error.status >= 500
  const known = error.code !== undefined && BUSINESS_CODES.has(error.code)
  return server || !known ? error.traceId : undefined
}

export interface AppliedServerError {
  /** Lỗi chung hiện trong `Alert` đầu form; `null` nếu mọi lỗi đã gắn vào ô. */
  formError: string | null
  /** Mã tham chiếu của máy chủ, hiện nhỏ cho lỗi bất ngờ. */
  traceId?: string
  /** Mật khẩu vừa bị xóa vì lỗi theo ô: form hiện dòng nhắc nhập lại. */
  passwordCleared: boolean
}

/**
 * Đổ lỗi từ máy chủ vào form (dùng chung đăng nhập và đăng ký; contracts/api-client.md mục 5).
 * - 401 INVALID_CREDENTIALS: lỗi chung, xóa ô mật khẩu, con trỏ vào đó, KHÔNG nói email có tồn tại hay không.
 * - 400/409 có lỗi theo trường: dưới đúng ô; trường không có ô → lỗi chung; xóa mật khẩu khi cần, con trỏ vào ô lỗi đầu tiên.
 * - Còn lại (403, 429, 5xx, mạng, quá hạn…): lỗi chung, giữ nguyên mọi ô.
 */
export function applyServerError(
  error: ApiError,
  form: ServerErrorForm,
  fields: readonly string[]
): AppliedServerError {
  const call = form as unknown as {
    setError(name: string, e: { type: string; message: string }): void
    resetField(name: string): void
    setFocus(name: string): void
  }
  const hasPassword = fields.includes("password")
  const traceId = traceFor(error)
  const result: AppliedServerError = { formError: error.message, traceId, passwordCleared: false }

  if (error.code === "INVALID_CREDENTIALS") {
    if (hasPassword) {
      call.resetField("password")
      call.setFocus("password")
    }
    return result
  }

  const entries = Object.entries(error.fieldErrors)
  const isFieldError = error.code === "VALIDATION_ERROR" || error.code === "CONFLICT"
  if (isFieldError && entries.length > 0) {
    const known = entries.filter(([field]) => fields.includes(field))
    const unknown = entries.filter(([field]) => !fields.includes(field))
    // Lỗi theo ô (400, 409): giữ mọi ô, chỉ xóa mật khẩu (chốt của sinh viên ở spec.md).
    const clearPassword = hasPassword && known.length > 0
    // resetField trước setError: reset xóa luôn lỗi của ô đó.
    if (clearPassword) call.resetField("password")
    for (const [field, message] of known) call.setError(field, { type: "server", message })
    const first = known[0]?.[0]
    if (first) call.setFocus(first)
    return {
      formError: unknown.length > 0 ? unknown.map(([, message]) => message).join(". ") : null,
      traceId,
      passwordCleared: clearPassword,
    }
  }

  return result
}
