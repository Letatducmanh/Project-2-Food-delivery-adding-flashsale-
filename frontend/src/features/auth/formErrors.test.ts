import { describe, expect, it, vi } from "vitest"
import { applyServerError } from "@/features/auth/formErrors"
import { ApiError } from "@/lib/errors"
import { messageFor } from "@/lib/errors"

function fakeForm() {
  return { setError: vi.fn(), resetField: vi.fn(), setFocus: vi.fn() }
}

function httpError(status: number, code: string, fieldErrors: Record<string, string> = {}, traceId?: string) {
  return new ApiError({
    kind: "http",
    status,
    code,
    fieldErrors,
    traceId,
    message: messageFor({ kind: "http", status, code, fieldErrors }),
  })
}

const LOGIN_FIELDS = ["email", "password"] as const
const REGISTER_FIELDS = ["fullName", "email", "phone", "password"] as const

describe("applyServerError: đăng nhập", () => {
  it("401 INVALID_CREDENTIALS: lỗi chung, xóa mật khẩu, con trỏ vào mật khẩu, KHÔNG gắn lỗi vào ô email", () => {
    const form = fakeForm()
    const result = applyServerError(httpError(401, "INVALID_CREDENTIALS"), form, LOGIN_FIELDS)
    expect(result.formError).toBe("Email hoặc mật khẩu không đúng")
    expect(form.resetField).toHaveBeenCalledWith("password")
    expect(form.setFocus).toHaveBeenCalledWith("password")
    expect(form.setError).not.toHaveBeenCalled()
  })

  it("thông báo không nói email có tồn tại hay không", () => {
    const result = applyServerError(httpError(401, "INVALID_CREDENTIALS"), fakeForm(), LOGIN_FIELDS)
    expect(result.formError).not.toMatch(/không tồn tại|chưa đăng ký|không tìm thấy/i)
  })

  it("403 ACCOUNT_LOCKED: lỗi chung 'Tài khoản đã bị khóa'", () => {
    const form = fakeForm()
    const result = applyServerError(httpError(403, "ACCOUNT_LOCKED"), form, LOGIN_FIELDS)
    expect(result.formError).toBe("Tài khoản đã bị khóa")
    expect(form.setError).not.toHaveBeenCalled()
  })

  it("429, 5xx, mất mạng, quá hạn: lỗi chung theo bảng T036, giữ nguyên các ô", () => {
    const cases: Array<[ApiError, string]> = [
      [httpError(429, "TOO_MANY_REQUESTS"), "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"],
      [httpError(503, "SERVICE_UNAVAILABLE", {}, "tr-1"), "Hệ thống đang bận, vui lòng thử lại sau"],
      [httpError(500, "INTERNAL_ERROR"), "Hệ thống đang bận, vui lòng thử lại sau"],
      [
        new ApiError({ kind: "network", message: messageFor({ kind: "network" }) }),
        "Không kết nối được tới hệ thống. Kiểm tra mạng rồi thử lại",
      ],
      [
        new ApiError({ kind: "timeout", message: messageFor({ kind: "timeout" }) }),
        "Hệ thống phản hồi quá chậm. Vui lòng thử lại",
      ],
    ]
    for (const [error, expected] of cases) {
      const form = fakeForm()
      const result = applyServerError(error, form, LOGIN_FIELDS)
      expect(result.formError).toBe(expected)
      expect(form.resetField).not.toHaveBeenCalled()
      expect(form.setError).not.toHaveBeenCalled()
    }
  })

  it("lỗi hệ thống mang theo traceId để hiển thị nhỏ", () => {
    const result = applyServerError(httpError(503, "SERVICE_UNAVAILABLE", {}, "tr-77"), fakeForm(), LOGIN_FIELDS)
    expect(result.traceId).toBe("tr-77")
  })

  it("lỗi nghiệp vụ đã biết (sai mật khẩu, khóa, 429, 400, 409) KHÔNG hiện mã tham chiếu", () => {
    const cases = [
      httpError(401, "INVALID_CREDENTIALS", {}, "tr-1"),
      httpError(403, "ACCOUNT_LOCKED", {}, "tr-2"),
      httpError(429, "TOO_MANY_REQUESTS", {}, "tr-3"),
      httpError(400, "VALIDATION_ERROR", {}, "tr-4"),
      httpError(409, "CONFLICT", { email: "Email đã được dùng" }, "tr-5"),
    ]
    for (const error of cases) {
      expect(applyServerError(error, fakeForm(), LOGIN_FIELDS).traceId).toBeUndefined()
    }
  })

  it("lỗi không dự kiến (mã lạ) hiện mã tham chiếu", () => {
    expect(applyServerError(httpError(418, "TEAPOT", {}, "tr-9"), fakeForm(), LOGIN_FIELDS).traceId).toBe("tr-9")
  })

  it("400 VALIDATION_ERROR + errors[]: lỗi theo từng ô", () => {
    const form = fakeForm()
    const result = applyServerError(
      httpError(400, "VALIDATION_ERROR", { email: "Email không hợp lệ", password: "Nhập mật khẩu" }),
      form,
      LOGIN_FIELDS
    )
    expect(form.setError).toHaveBeenCalledWith("email", { type: "server", message: "Email không hợp lệ" })
    expect(form.setError).toHaveBeenCalledWith("password", { type: "server", message: "Nhập mật khẩu" })
    expect(result.formError).toBeNull()
  })

  it("400 với trường không có ô → lỗi chung đầu form", () => {
    const form = fakeForm()
    const result = applyServerError(
      httpError(400, "VALIDATION_ERROR", { email: "Email không hợp lệ", role: "Vai trò không hợp lệ" }),
      form,
      LOGIN_FIELDS
    )
    expect(form.setError).toHaveBeenCalledWith("email", { type: "server", message: "Email không hợp lệ" })
    expect(form.setError).toHaveBeenCalledTimes(1)
    expect(result.formError).toBe("Vai trò không hợp lệ")
  })

  it("400 không có errors[]: lỗi chung bằng message", () => {
    const result = applyServerError(httpError(400, "VALIDATION_ERROR"), fakeForm(), LOGIN_FIELDS)
    expect(result.formError).toBe("Dữ liệu không hợp lệ")
  })
})

describe("applyServerError: đăng ký (dùng chung)", () => {
  it("409 CONFLICT: lỗi ở ô email và phone, chỉ xóa mật khẩu", () => {
    const form = fakeForm()
    const result = applyServerError(
      httpError(409, "CONFLICT", { email: "Email đã được dùng", phone: "Số điện thoại đã được dùng" }),
      form,
      REGISTER_FIELDS
    )
    expect(form.setError).toHaveBeenCalledWith("email", { type: "server", message: "Email đã được dùng" })
    expect(form.setError).toHaveBeenCalledWith("phone", { type: "server", message: "Số điện thoại đã được dùng" })
    expect(form.resetField).toHaveBeenCalledTimes(1)
    expect(form.resetField).toHaveBeenCalledWith("password")
    expect(result.formError).toBeNull()
  })

  it("409 chỉ trùng email: chỉ gắn lỗi vào email, con trỏ vào ô lỗi đầu tiên (không phải mật khẩu)", () => {
    const form = fakeForm()
    applyServerError(httpError(409, "CONFLICT", { email: "Email đã được dùng" }), form, REGISTER_FIELDS)
    expect(form.setError).toHaveBeenCalledTimes(1)
    expect(form.setFocus).toHaveBeenCalledWith("email")
    expect(form.setFocus).not.toHaveBeenCalledWith("password")
  })

  it("400 có lỗi theo ô ở ô KHÁC (ví dụ họ tên): gắn lỗi vào ô đó và vẫn xóa mật khẩu, không đụng ô khác", () => {
    const form = fakeForm()
    applyServerError(httpError(400, "VALIDATION_ERROR", { fullName: "Họ và tên tối đa 100 ký tự" }), form, REGISTER_FIELDS)
    expect(form.setError).toHaveBeenCalledWith("fullName", { type: "server", message: "Họ và tên tối đa 100 ký tự" })
    expect(form.resetField).toHaveBeenCalledTimes(1)
    expect(form.resetField).toHaveBeenCalledWith("password")
    expect(form.setFocus).toHaveBeenCalledWith("fullName")
  })

  it("lỗi hệ thống (5xx, mạng) khi đăng ký giữ NGUYÊN mọi ô kể cả mật khẩu (spec: giữ dữ liệu đã nhập)", () => {
    const form = fakeForm()
    applyServerError(httpError(503, "SERVICE_UNAVAILABLE"), form, REGISTER_FIELDS)
    expect(form.resetField).not.toHaveBeenCalled()
  })

  it("400 ở đăng ký giữ mọi ô trừ mật khẩu khi lỗi nằm ở mật khẩu", () => {
    const form = fakeForm()
    applyServerError(httpError(400, "VALIDATION_ERROR", { password: "Mật khẩu dài 8–64 ký tự" }), form, REGISTER_FIELDS)
    expect(form.setError).toHaveBeenCalledWith("password", { type: "server", message: "Mật khẩu dài 8–64 ký tự" })
    expect(form.resetField).toHaveBeenCalledWith("password")
  })
})

describe("applyServerError: cờ passwordCleared (dòng nhắc 'Vì an toàn, bạn nhập lại mật khẩu.')", () => {
  it("lỗi theo ô 409 ở đăng ký: passwordCleared = true", () => {
    const result = applyServerError(httpError(409, "CONFLICT", { email: "Email đã được dùng" }), fakeForm(), REGISTER_FIELDS)
    expect(result.passwordCleared).toBe(true)
  })

  it("lỗi theo ô 400 ở ô khác: passwordCleared = true", () => {
    const result = applyServerError(
      httpError(400, "VALIDATION_ERROR", { fullName: "Họ và tên tối đa 100 ký tự" }),
      fakeForm(),
      REGISTER_FIELDS
    )
    expect(result.passwordCleared).toBe(true)
  })

  it("lỗi mạng và 5xx giữ mật khẩu: passwordCleared = false", () => {
    const network = new ApiError({ kind: "network", fieldErrors: {}, message: messageFor({ kind: "network", fieldErrors: {} }) })
    expect(applyServerError(network, fakeForm(), REGISTER_FIELDS).passwordCleared).toBe(false)
    expect(applyServerError(httpError(503, "SERVICE_UNAVAILABLE"), fakeForm(), REGISTER_FIELDS).passwordCleared).toBe(false)
  })

  it("401 INVALID_CREDENTIALS ở đăng nhập: không phải lỗi theo ô nên passwordCleared = false (đã có lỗi chung)", () => {
    const result = applyServerError(httpError(401, "INVALID_CREDENTIALS"), fakeForm(), LOGIN_FIELDS)
    expect(result.passwordCleared).toBe(false)
  })

  it("form không có ô mật khẩu: passwordCleared = false", () => {
    const result = applyServerError(httpError(409, "CONFLICT", { email: "x" }), fakeForm(), ["email"] as const)
    expect(result.passwordCleared).toBe(false)
  })
})
