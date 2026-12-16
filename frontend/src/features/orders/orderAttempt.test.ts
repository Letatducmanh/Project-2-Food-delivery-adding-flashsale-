import { describe, expect, it } from "vitest"
import type { PlaceOrderBody } from "@/features/orders/api/types"
import { afterResult, fingerprint, keyFor, type OrderAttempt } from "@/features/orders/orderAttempt"
import { ApiError } from "@/lib/errors"

const KEY_PATTERN = /^[A-Za-z0-9_-]{8,64}$/

const body: PlaceOrderBody = {
  paymentMethod: "COD",
  expectedTotal: 80000,
  recipientName: "Trần Minh Khang",
  recipientPhone: "0901234567",
  deliveryStreet: "12 Nguyễn Huệ",
  deliveryWard: "Phường Bến Nghé",
  deliveryProvince: "TP. Hồ Chí Minh",
}

function http(status: number, code?: string): ApiError {
  return new ApiError({ kind: "http", status, code, message: "x" })
}

const network = new ApiError({ kind: "network", message: "x" })
const timeout = new ApiError({ kind: "timeout", message: "x" })

describe("fingerprint", () => {
  it("không phụ thuộc thứ tự khóa của đối tượng", () => {
    const reordered = {
      deliveryProvince: body.deliveryProvince,
      recipientPhone: body.recipientPhone,
      expectedTotal: body.expectedTotal,
      paymentMethod: body.paymentMethod,
      deliveryWard: body.deliveryWard,
      recipientName: body.recipientName,
      deliveryStreet: body.deliveryStreet,
    } as PlaceOrderBody
    expect(fingerprint(reordered)).toBe(fingerprint(body))
  })

  it("đổi một trường hoặc expectedTotal thì đổi", () => {
    expect(fingerprint({ ...body, recipientName: "Khác" })).not.toBe(fingerprint(body))
    expect(fingerprint({ ...body, expectedTotal: 80001 })).not.toBe(fingerprint(body))
    expect(fingerprint({ ...body, deliveryNote: "x" })).not.toBe(fingerprint(body))
  })
})

describe("keyFor (D105)", () => {
  it("chưa có lần trước → khóa mới đúng định dạng của order-api.md mục 1", () => {
    const attempt = keyFor(null, body)
    expect(attempt.key).toMatch(KEY_PATTERN)
    expect(attempt.fingerprint).toBe(fingerprint(body))
  })

  it("hai lần mới liên tiếp sinh hai khóa khác nhau", () => {
    expect(keyFor(null, body).key).not.toBe(keyFor(null, body).key)
  })

  it("lần trước có và cùng thân → giữ đúng khóa cũ", () => {
    const first = keyFor(null, body)
    expect(keyFor(first, { ...body })).toEqual(first)
  })

  it("lần trước có nhưng thân đổi (sửa biểu mẫu hoặc tổng đổi) → khóa mới", () => {
    const first = keyFor(null, body)
    const edited = keyFor(first, { ...body, recipientPhone: "0912345678" })
    expect(edited.key).not.toBe(first.key)
    expect(edited.key).toMatch(KEY_PATTERN)
    const repriced = keyFor(first, { ...body, expectedTotal: 90000 })
    expect(repriced.key).not.toBe(first.key)
  })

  // 012 (FR-511, T036): đổi phương thức thanh toán là đổi thân yêu cầu, nên phải là đơn khác (khóa mới).
  it("đổi paymentMethod làm đổi dấu vân tay → khóa mới", () => {
    const first = keyFor(null, body)
    const vnpayBody: PlaceOrderBody = { ...body, paymentMethod: "VNPAY" }
    expect(fingerprint(vnpayBody)).not.toBe(fingerprint(body))
    const second = keyFor(first, vnpayBody)
    expect(second.key).not.toBe(first.key)
    expect(second.key).toMatch(KEY_PATTERN)
  })
})

describe("afterResult (D105)", () => {
  const prev: OrderAttempt = { key: "k-1234567890", fingerprint: "fp" }

  it("thành công → null (lần đặt sau dùng khóa mới)", () => {
    expect(afterResult(prev, { kind: "success" })).toBeNull()
  })

  it.each([
    ["mạng", network],
    ["hết giờ", timeout],
    ["503 RESTAURANT_SERVICE_UNAVAILABLE", http(503, "RESTAURANT_SERVICE_UNAVAILABLE")],
    ["503 CART_STORE_UNAVAILABLE", http(503, "CART_STORE_UNAVAILABLE")],
    ["503 ORDER_CODE_EXHAUSTED", http(503, "ORDER_CODE_EXHAUSTED")],
    ["503 không mã", http(503)],
    ["409 ORDER_REQUEST_IN_PROGRESS", http(409, "ORDER_REQUEST_IN_PROGRESS")],
  ])("lỗi thử lại được (%s) → giữ nguyên lần trước", (_label, error) => {
    expect(afterResult(prev, { kind: "error", error })).toBe(prev)
  })

  it.each([
    ["409 PRICE_CHANGED", http(409, "PRICE_CHANGED")],
    ["409 DISH_UNAVAILABLE", http(409, "DISH_UNAVAILABLE")],
    ["409 RESTAURANT_NOT_ACCEPTING_ORDERS", http(409, "RESTAURANT_NOT_ACCEPTING_ORDERS")],
    ["409 CART_EMPTY", http(409, "CART_EMPTY")],
    ["409 IDEMPOTENCY_KEY_REUSED", http(409, "IDEMPOTENCY_KEY_REUSED")],
    ["400 VALIDATION_ERROR", http(400, "VALIDATION_ERROR")],
    ["500", http(500)],
    ["mã lạ", http(418, "TEAPOT")],
  ])("lỗi khác (%s) → null", (_label, error) => {
    expect(afterResult(prev, { kind: "error", error })).toBeNull()
  })

  it("lỗi mạng rồi sửa một trường → keyFor sinh khóa mới dù đang giữ khóa cũ", () => {
    const first = keyFor(null, body)
    const kept = afterResult(first, { kind: "error", error: network })
    expect(kept).toBe(first)
    expect(keyFor(kept, body).key).toBe(first.key)
    expect(keyFor(kept, { ...body, deliveryStreet: "34 Lê Lợi" }).key).not.toBe(first.key)
  })
})
