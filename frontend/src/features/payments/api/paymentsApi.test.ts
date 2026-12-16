import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { createPaymentLink, getPayment, mockCompletePayment } from "@/features/payments/api/paymentsApi"
import { isLinkPreparing, isPreparing, type PaymentStatusView } from "@/features/payments/api/types"
import { normalizeAxiosError } from "@/lib/errors"
import { http } from "@/lib/http"
import { createMockAdapter, type MockAdapter } from "@/test/mockAdapter"

// Đường đầy đủ có tiền tố /api/ (như ordersApi.ts): contracts/payment-api-delta.md; 011 contracts/payment-api.md.
const BASE = "/api/payment-service/payments/orders"

let mock: MockAdapter

const status: PaymentStatusView = {
  orderId: 61,
  orderCode: "DH2612160061",
  method: "VNPAY",
  amount: 105000,
  paymentStatus: "PENDING",
  paymentDeadline: "2026-12-16T09:40:00Z",
  paymentRemainingSeconds: 540,
  paidAt: null,
  refundedAt: null,
  latestTransaction: { status: "PENDING", createdAt: "2026-12-16T09:30:00Z", expiresAt: "2026-12-16T09:40:00Z", completedAt: null },
  refund: null,
}

function install(scenarios: Parameters<typeof createMockAdapter>[0]) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
}

beforeEach(() => {
  sessionStorage.clear()
  localStorage.clear()
})

afterEach(() => {
  sessionStorage.clear()
})

describe("paymentsApi (012): đường và phương thức", () => {
  it("getPayment: GET /api/payment-service/payments/orders/{id}", async () => {
    install([{ method: "GET", url: `${BASE}/61`, respond: { status: 200, data: status } }])
    const data = await getPayment(61)
    expect(mock.calls).toHaveLength(1)
    expect(mock.calls[0].method).toBe("GET")
    expect(mock.calls[0].url).toBe(`${BASE}/61`)
    expect(data).toEqual(status)
  })

  it("createPaymentLink: POST .../{id}/payment-link, không có thân", async () => {
    install([
      {
        method: "POST",
        url: `${BASE}/61/payment-link`,
        respond: { status: 201, data: { orderId: 61, paymentStatus: "PENDING", amount: 105000, paymentUrl: "https://gw.test.invalid/p", expiresAt: "2026-12-16T09:40:00Z" } },
      },
    ])
    await createPaymentLink(61)
    expect(mock.calls[0].method).toBe("POST")
    expect(mock.calls[0].url).toBe(`${BASE}/61/payment-link`)
    expect(mock.calls[0].body).toBeUndefined()
  })

  it("mockCompletePayment: POST .../{id}/mock-result với thân {outcome}", async () => {
    install([
      { method: "POST", url: `${BASE}/61/mock-result`, respond: { status: 200, data: { orderId: 61, outcome: "SUCCESS", ipnRspCode: "00" } } },
    ])
    const r = await mockCompletePayment(61, "SUCCESS")
    expect(mock.calls[0].method).toBe("POST")
    expect(mock.calls[0].url).toBe(`${BASE}/61/mock-result`)
    expect(mock.calls[0].body).toEqual({ outcome: "SUCCESS" })
    expect(r).toEqual({ orderId: 61, outcome: "SUCCESS", ipnRspCode: "00" })

    install([
      { method: "POST", url: `${BASE}/61/mock-result`, respond: { status: 200, data: { orderId: 61, outcome: "FAILED", ipnRspCode: "00" } } },
    ])
    await mockCompletePayment(61, "FAILED")
    expect(mock.calls[0].body).toEqual({ outcome: "FAILED" })
  })
})

describe("paymentsApi (012): kiểu trả về", () => {
  it("GET: có bản ghi → PaymentStatusView, isPreparing sai", async () => {
    install([{ method: "GET", url: `${BASE}/61`, respond: { status: 200, data: status } }])
    const data = await getPayment(61)
    expect(isPreparing(data)).toBe(false)
    if (!isPreparing(data)) expect(data.paymentRemainingSeconds).toBe(540)
  })

  it("GET: 200 PREPARING → isPreparing đúng, có retryAfterSeconds", async () => {
    install([{ method: "GET", url: `${BASE}/61`, respond: { status: 200, data: { orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds: 2 } } }])
    const data = await getPayment(61)
    expect(isPreparing(data)).toBe(true)
    if (isPreparing(data)) expect(data.retryAfterSeconds).toBe(2)
  })

  it("POST payment-link: 201 → có liên kết; 200 PREPARING → isLinkPreparing đúng", async () => {
    install([
      { method: "POST", url: `${BASE}/61/payment-link`, respond: { status: 201, data: { orderId: 61, paymentStatus: "PENDING", amount: 105000, paymentUrl: "https://gw.test.invalid/p", expiresAt: "2026-12-16T09:40:00Z" } } },
      { method: "POST", url: `${BASE}/62/payment-link`, respond: { status: 200, data: { orderId: 62, paymentStatus: "PREPARING", retryAfterSeconds: 2 } } },
    ])
    const issued = await createPaymentLink(61)
    expect(isLinkPreparing(issued)).toBe(false)
    if (!isLinkPreparing(issued)) expect(issued.paymentUrl).toBe("https://gw.test.invalid/p")
    const preparing = await createPaymentLink(62)
    expect(isLinkPreparing(preparing)).toBe(true)
  })

  it("lỗi 409 chuẩn hóa thành ApiError có mã PAYMENT_NOT_PENDING", async () => {
    install([
      {
        method: "POST",
        url: `${BASE}/61/payment-link`,
        respond: { status: 409, data: { code: "PAYMENT_NOT_PENDING", message: "x", details: { currentStatus: "PAID" } } },
      },
    ])
    const error = await createPaymentLink(61).catch(normalizeAxiosError)
    expect(error).toMatchObject({ code: "PAYMENT_NOT_PENDING", status: 409 })
  })
})

describe("paymentsApi (012): không để lại dấu vết trong bộ nhớ trình duyệt (D170)", () => {
  it("createPaymentLink không ghi gì vào sessionStorage hay localStorage", async () => {
    const token = crypto.randomUUID()
    install([
      { method: "POST", url: `${BASE}/61/payment-link`, respond: { status: 201, data: { orderId: 61, paymentStatus: "PENDING", amount: 1, paymentUrl: `https://gw.test.invalid/pay?token=${token}`, expiresAt: "2026-12-16T09:40:00Z" } } },
    ])
    await createPaymentLink(61)
    expect(sessionStorage.length).toBe(0)
    expect(JSON.stringify({ ...localStorage })).not.toContain(token)
    expect(localStorage.length).toBe(0)
  })
})
