import { AxiosError, type AxiosResponse, type InternalAxiosRequestConfig } from "axios"
import { describe, expect, it } from "vitest"
import { ApiError, messageFor, normalizeAxiosError } from "@/lib/errors"

const config = { headers: {} } as InternalAxiosRequestConfig

function httpError(status: number, body: unknown): AxiosError {
  const response = { status, data: body, statusText: "", headers: {}, config } as AxiosResponse
  return new AxiosError("fail", "ERR_BAD_REQUEST", config, {}, response)
}

describe("normalizeAxiosError + messageFor (bảng mục 5 của api-client.md)", () => {
  it("400 VALIDATION_ERROR: lỗi theo từng ô lấy message của errors[]", () => {
    const err = normalizeAxiosError(
      httpError(400, {
        code: "VALIDATION_ERROR",
        message: "Dữ liệu không hợp lệ",
        traceId: "t-1",
        errors: [
          { field: "phone", message: "Số điện thoại gồm 10 chữ số, bắt đầu bằng 0" },
          { field: "password", message: "Mật khẩu dài 8–64 ký tự" },
        ],
      })
    )
    expect(err.kind).toBe("http")
    expect(err.status).toBe(400)
    expect(err.code).toBe("VALIDATION_ERROR")
    expect(err.fieldErrors).toEqual({
      phone: "Số điện thoại gồm 10 chữ số, bắt đầu bằng 0",
      password: "Mật khẩu dài 8–64 ký tự",
    })
    expect(err.message).toBe("Dữ liệu không hợp lệ")
  })

  it("409 CONFLICT: dùng message của máy chủ cho từng trường", () => {
    const err = normalizeAxiosError(
      httpError(409, {
        code: "CONFLICT",
        message: "Dữ liệu đã tồn tại",
        errors: [
          { field: "email", message: "Email đã được dùng" },
          { field: "phone", message: "Số điện thoại đã được dùng" },
        ],
      })
    )
    expect(err.fieldErrors).toEqual({ email: "Email đã được dùng", phone: "Số điện thoại đã được dùng" })
    expect(err.message).toContain("Email đã được dùng")
  })

  it("401 INVALID_CREDENTIALS", () => {
    const err = normalizeAxiosError(httpError(401, { code: "INVALID_CREDENTIALS", message: "x" }))
    expect(err.message).toBe("Email hoặc mật khẩu không đúng")
  })

  it("403 ACCOUNT_LOCKED", () => {
    const err = normalizeAxiosError(httpError(403, { code: "ACCOUNT_LOCKED", message: "x" }))
    expect(err.message).toBe("Tài khoản đã bị khóa")
  })

  it("401 INVALID_REFRESH_TOKEN và 400 INVALID_REFRESH_TOKEN: phiên hết hạn", () => {
    expect(normalizeAxiosError(httpError(401, { code: "INVALID_REFRESH_TOKEN" })).message).toBe(
      "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"
    )
    expect(normalizeAxiosError(httpError(400, { code: "INVALID_REFRESH_TOKEN" })).message).toBe(
      "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"
    )
  })

  it("401 UNAUTHENTICATED (Gateway): phiên hết hạn", () => {
    expect(normalizeAxiosError(httpError(401, { code: "UNAUTHENTICATED" })).message).toBe(
      "Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại"
    )
  })

  it("429", () => {
    expect(normalizeAxiosError(httpError(429, { code: "TOO_MANY_REQUESTS" })).message).toBe(
      "Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"
    )
  })

  it.each([500, 502, 503, 504])("%i: hệ thống bận, giữ traceId", (status) => {
    const err = normalizeAxiosError(httpError(status, { code: "SERVICE_UNAVAILABLE", traceId: "abc-123" }))
    expect(err.message).toBe("Hệ thống đang bận, vui lòng thử lại sau")
    expect(err.traceId).toBe("abc-123")
  })

  it("mất mạng (không có phản hồi)", () => {
    const err = normalizeAxiosError(new AxiosError("Network Error", AxiosError.ERR_NETWORK, config))
    expect(err.kind).toBe("network")
    expect(err.message).toBe("Không kết nối được tới hệ thống. Kiểm tra mạng rồi thử lại")
  })

  it("quá hạn 15 giây", () => {
    const err = normalizeAxiosError(
      new AxiosError("timeout of 15000ms exceeded", AxiosError.ECONNABORTED, config)
    )
    expect(err.kind).toBe("timeout")
    expect(err.message).toBe("Hệ thống phản hồi quá chậm. Vui lòng thử lại")
  })

  it("lỗi khác không dự kiến: câu chung kèm traceId", () => {
    const err = normalizeAxiosError(httpError(418, { code: "TEAPOT", traceId: "tr-9" }))
    expect(err.message).toBe("Đã xảy ra lỗi, vui lòng thử lại")
    expect(err.traceId).toBe("tr-9")
  })

  it("thân lỗi không phải JSON hoặc không có trường nào vẫn ra thông báo", () => {
    expect(normalizeAxiosError(httpError(502, "<html>Bad gateway</html>")).message).toBe(
      "Hệ thống đang bận, vui lòng thử lại sau"
    )
    expect(normalizeAxiosError(httpError(400, undefined)).message).not.toBe("")
  })

  it("giá trị lạ (không phải lỗi Axios) vẫn chuẩn hóa được", () => {
    const err = normalizeAxiosError(new TypeError("boom"))
    expect(err).toBeInstanceOf(ApiError)
    expect(err.message).toBe("Đã xảy ra lỗi, vui lòng thử lại")
  })

  it("ApiError đã chuẩn hóa đi qua nguyên vẹn", () => {
    const original = new ApiError({ kind: "network", message: "x" })
    expect(normalizeAxiosError(original)).toBe(original)
  })

  it("không dùng chữ của thân lỗi lạ làm thông báo (không lộ chi tiết nội bộ)", () => {
    const err = normalizeAxiosError(httpError(500, { code: "INTERNAL_ERROR", message: "NullPointerException at X" }))
    expect(err.message).not.toContain("NullPointerException")
  })
})

describe("ApiError.details và serverMessage (009, contracts/api-client-delta.md mục 1)", () => {
  it("details là đối tượng → giữ nguyên", () => {
    const details = { currentRestaurant: { id: 144, name: "Bún Chả Hàng Mành" } }
    const err = normalizeAxiosError(
      httpError(409, { code: "CART_RESTAURANT_CONFLICT", message: "Giỏ đang có món của quán khác", details })
    )
    expect(err.details).toEqual(details)
  })

  it("details là mảng hoặc chuỗi → undefined", () => {
    expect(normalizeAxiosError(httpError(409, { code: "X", details: [1, 2] })).details).toBeUndefined()
    expect(normalizeAxiosError(httpError(409, { code: "X", details: "hỏng" })).details).toBeUndefined()
    expect(normalizeAxiosError(httpError(409, { code: "X", details: null })).details).toBeUndefined()
  })

  it("message của máy chủ → serverMessage; message hiển thị vẫn tính như cũ", () => {
    const err = normalizeAxiosError(
      httpError(409, { code: "INVALID_STATUS_TRANSITION", message: "Không thể hủy: quán đã xác nhận đơn" })
    )
    expect(err.serverMessage).toBe("Không thể hủy: quán đã xác nhận đơn")
    expect(err.message).toBe("Đã xảy ra lỗi, vui lòng thử lại")
  })

  it("message rỗng hoặc không phải chuỗi → serverMessage undefined", () => {
    expect(normalizeAxiosError(httpError(409, { code: "X", message: "  " })).serverMessage).toBeUndefined()
    expect(normalizeAxiosError(httpError(409, { code: "X", message: 5 })).serverMessage).toBeUndefined()
  })

  it("mạng, hết giờ, lỗi lạ: không có details, serverMessage", () => {
    const network = normalizeAxiosError(new AxiosError("Network Error", AxiosError.ERR_NETWORK, config))
    expect(network.details).toBeUndefined()
    expect(network.serverMessage).toBeUndefined()
    const odd = normalizeAxiosError(new TypeError("boom"))
    expect(odd.details).toBeUndefined()
    expect(odd.serverMessage).toBeUndefined()
  })
})

describe("messageFor: không nhánh nào trả chuỗi rỗng (SC-003)", () => {
  const statuses = [0, 200, 400, 401, 403, 404, 405, 409, 415, 418, 429, 500, 502, 503, 504, 599]
  const codes = [
    undefined,
    "VALIDATION_ERROR",
    "CONFLICT",
    "INVALID_CREDENTIALS",
    "UNAUTHENTICATED",
    "INVALID_REFRESH_TOKEN",
    "ACCOUNT_LOCKED",
    "TOO_MANY_REQUESTS",
    "SERVICE_UNAVAILABLE",
    "INTERNAL_ERROR",
    "SOMETHING_NEW",
  ]

  it("mọi tổ hợp status × code × kind đều ra chữ", () => {
    for (const kind of ["network", "timeout", "http"] as const) {
      for (const status of statuses) {
        for (const code of codes) {
          expect(messageFor({ kind, status, code }).trim().length).toBeGreaterThan(0)
        }
      }
    }
  })
})
