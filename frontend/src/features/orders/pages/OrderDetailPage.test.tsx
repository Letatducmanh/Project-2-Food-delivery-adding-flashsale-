import { focusManager, QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter, Route, Routes } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import type { CancelReason, OrderDetail, OrderStatus } from "@/features/orders/api/types"
import { OrderDetailPage } from "@/features/orders/pages/OrderDetailPage"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

// T054 (FR-531–FR-537, D174, D175): chi tiết đơn. Cụm A: COD, tải, lỗi (giữ 009). Cụm B: đơn VNPAY chờ thanh toán.
// Cụm C: hết hạn, tự chuyển trạng thái, đơn hủy do thanh toán, lỗi riêng của payments.

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const ORDER_URL = "/api/order-service/orders/61"
const PAY_URL = "/api/payment-service/payments/orders/61"
const LINK_URL = `${PAY_URL}/payment-link`
const FAKE_URL = "https://gateway.test.invalid/pay?token=abc"

function orderBody(status: OrderStatus, overrides: Partial<OrderDetail> = {}): OrderDetail {
  return {
    id: 61,
    orderCode: "DH-0061",
    status,
    paymentMethod: "VNPAY",
    paymentStatus: "UNPAID",
    restaurant: { id: 186, name: "Phở Bát Đá Ông Tư" },
    recipient: { name: "Trần Minh Khang", phone: "0901234567" },
    delivery: { street: "12 Lê Lợi", ward: "Bến Nghé", province: "TP. Hồ Chí Minh", note: null },
    items: [{ dishId: 640, name: "Phở bò tái nạm", imageUrl: null, unitPrice: 55000, quantity: 2, note: null, lineTotal: 110000 }],
    subtotal: 110000,
    shippingFee: 10000,
    discountAmount: 15000,
    totalAmount: 105000,
    confirmDeadline: null,
    confirmRemainingSeconds: null,
    cancelReason: null,
    cancelNote: null,
    createdAt: "2026-12-16T02:00:00Z",
    confirmedAt: null,
    preparingAt: null,
    deliveringAt: null,
    completedAt: null,
    cancelledAt: null,
    timeline: [],
    ...overrides,
  }
}

const ok = (body: unknown): Reply => ({ status: 200, data: body })
const failure = (status: number, code: string): Reply => ({ status, data: { code, message: "x" } })

function paymentBody(paymentStatus: string, remaining: number | null, extra: Record<string, unknown> = {}) {
  return {
    orderId: 61,
    orderCode: "DH-0061",
    method: "VNPAY",
    amount: 105000,
    paymentStatus,
    paymentDeadline: "2026-12-16T09:40:00Z",
    paymentRemainingSeconds: remaining,
    paidAt: null,
    refundedAt: null,
    latestTransaction: null,
    refund: null,
    ...extra,
  }
}

let mock: MockAdapter
let uninstall: () => void
let go: ReturnType<typeof vi.spyOn>

interface Options {
  order?: Reply | ((nth: number) => Reply)
  payment?: Reply | ((nth: number) => Reply)
  extra?: Scenario[]
  entry?: string
  delayOrder?: number
}

const pick = (value: Reply | ((nth: number) => Reply)): Scenario["respond"] =>
  typeof value === "function" ? (_req, nth) => value(nth) : value

function setup({ order = ok(orderBody("PENDING_PAYMENT")), payment = ok(paymentBody("PENDING", 480)), extra = [], entry = "/don-hang/61", delayOrder }: Options = {}) {
  mock = createMockAdapter([
    { method: "GET", url: ORDER_URL, respond: pick(order), delayMs: delayOrder },
    { method: "GET", url: PAY_URL, respond: pick(payment) },
    ...extra,
  ])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route path="/don-hang/:id" element={<OrderDetailPage />} />
          <Route path="/don-hang" element={<p>DANH SÁCH ĐƠN</p>} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

const paymentCalls = () => mock.calls.filter((call) => call.url.includes("/api/payment-service/"))
const stepLabels = () => Array.from(document.querySelectorAll("ol[style] > li")).map((li) => li.textContent ?? "")
const cancelButton = () => screen.queryByRole("button", { name: "Hủy đơn" })
const payButton = () => screen.queryByRole("button", { name: /^Thanh toán/ })

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  resetSessionStoreForTests()
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
  sessionStorage.clear()
  go = vi.spyOn(gatewayNavigator, "go").mockImplementation(() => {})
})

afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
  vi.restoreAllMocks()
  sessionStorage.clear()
  vi.useRealTimers()
})

describe("OrderDetailPage cụm A: COD, tải, lỗi (giữ 009)", () => {
  it("đơn COD: KHÔNG gọi payment-service; năm bước; hủy được khi chờ quán xác nhận", async () => {
    setup({ order: ok(orderBody("PENDING_CONFIRMATION", { paymentMethod: "COD", confirmRemainingSeconds: 540 })) })
    await advance(6000)
    expect(paymentCalls()).toHaveLength(0)
    expect(screen.queryByText("Chờ thanh toán")).toBeNull()
    expect(screen.queryByText("Đã thanh toán")).toBeNull()
    expect(cancelButton()).toBeTruthy()
    expect(screen.getByText("Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được.")).toBeTruthy()
    expect(payButton()).toBeNull()
  })

  it("đang tải đơn: khung xương", async () => {
    setup({ delayOrder: 800 })
    await advance(100)
    expect(screen.getByRole("status", { name: "Đang tải đơn" })).toBeTruthy()
    await advance(1000)
  })

  it("lỗi tải đơn: ErrorState + 'Thử lại'", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ order: (nth) => (nth === 1 ? failure(503, "SERVICE_UNAVAILABLE") : ok(orderBody("PENDING_PAYMENT"))) })
    await advance(100)
    expect(screen.getByRole("alert")).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Thử lại" }))
    await advance(100)
    expect(screen.getByRole("heading", { name: "Đơn DH-0061" })).toBeTruthy()
  })

  it("đơn không có (404): 'Không tìm thấy đơn'", async () => {
    setup({ order: failure(404, "ORDER_NOT_FOUND") })
    await advance(100)
    expect(screen.getAllByText("Không tìm thấy đơn").length).toBeGreaterThan(0)
  })
})

describe("OrderDetailPage cụm B: đơn VNPAY chờ thanh toán", () => {
  it("bảy bước, huy hiệu 'Chờ thanh toán', đồng hồ block, hai nút, câu hướng dẫn", async () => {
    setup()
    await advance(200)
    expect(stepLabels()).toHaveLength(7)
    expect(stepLabels()[0]).toContain("Chờ thanh toán")
    expect(stepLabels()[0]).toContain("08:00")
    expect(screen.getByText("Hết thời gian này đơn sẽ tự động hủy")).toBeTruthy()
    expect(cancelButton()).toBeTruthy()
    expect(screen.getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
    expect(screen.getByText("Bạn có thể hủy đơn trước khi thanh toán xong.")).toBeTruthy()
    expect(screen.queryByText("Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được.")).toBeNull()
    expect(screen.getByText("VNPay · Chưa thanh toán")).toBeTruthy()
  })

  it("làm mới payments 5 giây khi đơn chờ thanh toán", async () => {
    setup()
    await advance(200)
    const before = mock.count("GET", PAY_URL)
    expect(before).toBe(1)
    await advance(5100)
    expect(mock.count("GET", PAY_URL)).toBe(2)
  })

  it("bấm 'Thanh toán': một POST payment-link, chuyển cổng", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ extra: [{ method: "POST", url: LINK_URL, respond: { status: 201, data: { orderId: 61, paymentStatus: "PENDING", amount: 105000, paymentUrl: FAKE_URL, expiresAt: "2026-12-16T09:40:00Z" } } }] })
    await advance(200)
    await user.click(screen.getByRole("button", { name: "Thanh toán 105.000₫" }))
    await advance(100)
    expect(mock.count("POST", LINK_URL)).toBe(1)
    expect(go).toHaveBeenCalledWith(FAKE_URL)
  })

  it("hủy đơn chờ thanh toán: hộp thoại đúng mô tả; xác nhận → 'Đã hủy', nút biến mất", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const cancelled = orderBody("CANCELLED", { cancelReason: "CUSTOMER_CANCELLED", cancelledAt: "2026-12-16T02:05:00Z" })
    setup({
      extra: [{ method: "POST", url: `${ORDER_URL}/cancel`, respond: ok(cancelled) }],
      payment: (nth) => (nth === 1 ? ok(paymentBody("PENDING", 480)) : ok(paymentBody("CANCELLED", null))),
    })
    await advance(200)
    await user.click(cancelButton()!)
    await advance(50)
    const dialog = screen.getByRole("alertdialog")
    expect(within(dialog).getByText(/Đơn này chưa thanh toán nên bạn hủy được/)).toBeTruthy()
    expect(within(dialog).queryByText(/Quán chưa xác nhận/)).toBeNull()
    await user.click(within(dialog).getByRole("button", { name: "Hủy đơn" }))
    await advance(200)
    expect(mock.count("POST", `${ORDER_URL}/cancel`)).toBe(1)
    expect(screen.getByText("Đã hủy đơn")).toBeTruthy()
    expect(cancelButton()).toBeNull()
    expect(payButton()).toBeNull()
    expect(screen.queryByText("Hết thời gian này đơn sẽ tự động hủy")).toBeNull()
  })

  it("không có chữ cấm (SC-006) và không nêu cứng số phút", async () => {
    setup()
    await advance(200)
    expect(document.body.textContent).not.toMatch(/giỏ hàng|đặt lại|mua lại|hỗ trợ|10 phút/i)
  })
})

describe("OrderDetailPage cụm C: hết hạn, tự chuyển trạng thái, đơn hủy do thanh toán, lỗi payments", () => {
  it("paymentRemainingSeconds = 0: câu quá hạn, ẩn 'Thanh toán', giữ 'Hủy đơn'", async () => {
    setup({ payment: ok(paymentBody("PENDING", 0)) })
    await advance(200)
    expect(screen.getByText("Đã quá hạn thanh toán. Đơn sắp tự hủy.")).toBeTruthy()
    expect(payButton()).toBeNull()
    expect(cancelButton()).toBeTruthy()
  })

  it("đồng hồ về 0 khi đang xem: 'Thanh toán' biến mất", async () => {
    setup({ payment: ok(paymentBody("PENDING", 3)) })
    await advance(200)
    expect(payButton()).toBeTruthy()
    await advance(3500)
    expect(payButton()).toBeNull()
    expect(cancelButton()).toBeTruthy()
  })

  it("làm mới trả đơn mới: tự chuyển 'Chờ quán xác nhận', không còn đồng hồ thanh toán hay nút Thanh toán", async () => {
    const paid = orderBody("PENDING_CONFIRMATION", {
      paymentStatus: "PAID",
      confirmRemainingSeconds: 540,
      timeline: [{ fromStatus: "PENDING_PAYMENT", toStatus: "PENDING_CONFIRMATION", actorType: "SYSTEM", note: null, at: "2026-12-16T02:03:00Z" }],
    })
    setup({
      order: (nth) => (nth === 1 ? ok(orderBody("PENDING_PAYMENT")) : ok(paid)),
      payment: (nth) => (nth === 1 ? ok(paymentBody("PENDING", 480)) : ok(paymentBody("PAID", null, { paidAt: "2026-12-16T02:03:00Z" }))),
    })
    await advance(200)
    expect(payButton()).toBeTruthy()
    await advance(5200)
    expect(payButton()).toBeNull()
    expect(screen.queryByText("Hết thời gian này đơn sẽ tự động hủy")).toBeNull()
    expect(screen.getByText("Bạn có thể hủy đơn cho đến khi quán xác nhận. Sau đó đơn không hủy được.")).toBeTruthy()
    expect(stepLabels()[1]).toContain("Đã thanh toán")
    expect(stepLabels()[1]).toContain("09:03") // paidAt 02:03Z = 09:03 giờ Việt Nam
    expect(cancelButton()).toBeTruthy()
  })

  it.each<[CancelReason, string]>([
    ["PAYMENT_TIMEOUT", "CANCELLED"],
    ["PAYMENT_FAILED", "FAILED"],
  ])("đơn hủy do %s, payments xác nhận chưa trả: không đồng hồ, không nút, có câu 'chưa bị trừ tiền'", async (reason, payStatus) => {
    setup({
      order: ok(orderBody("CANCELLED", { cancelReason: reason, cancelledAt: "2026-12-16T02:11:00Z" })),
      payment: ok(paymentBody(payStatus, null)),
    })
    await advance(200)
    expect(payButton()).toBeNull()
    expect(cancelButton()).toBeNull()
    expect(screen.queryByText("Hết thời gian này đơn sẽ tự động hủy")).toBeNull()
    expect(screen.getByText("Đơn đã bị hủy và bạn chưa bị trừ tiền.")).toBeTruthy()
    expect(stepLabels()).toHaveLength(2) // "Chờ thanh toán" rồi "Đã hủy" (7 cột)
  })

  it("đơn hủy do quá hạn nhưng payments cho biết ĐÃ trả (trả muộn): KHÔNG có câu 'chưa bị trừ tiền'", async () => {
    setup({
      order: ok(orderBody("CANCELLED", { cancelReason: "PAYMENT_TIMEOUT", cancelledAt: "2026-12-16T02:11:00Z" })),
      payment: ok(paymentBody("REFUNDED", null, { paidAt: "2026-12-16T02:12:00Z" })),
    })
    await advance(200)
    expect(screen.queryByText("Đơn đã bị hủy và bạn chưa bị trừ tiền.")).toBeNull()
  })

  it("đơn hủy mà payments lỗi: không khẳng định 'chưa bị trừ tiền'", async () => {
    setup({
      order: ok(orderBody("CANCELLED", { cancelReason: "PAYMENT_TIMEOUT", cancelledAt: "2026-12-16T02:11:00Z" })),
      payment: failure(503, "SERVICE_UNAVAILABLE"),
    })
    await advance(200)
    expect(screen.queryByText("Đơn đã bị hủy và bạn chưa bị trừ tiền.")).toBeNull()
    expect(screen.getByRole("heading", { name: "Đơn DH-0061" })).toBeTruthy()
  })

  it("GET /payments lỗi: trang đơn còn, ẩn đồng hồ, 'Chưa tải được hạn thanh toán', ẩn 'Thanh toán', giữ 'Hủy đơn'", async () => {
    setup({ payment: failure(503, "SERVICE_UNAVAILABLE") })
    await advance(200)
    expect(screen.getByRole("heading", { name: "Đơn DH-0061" })).toBeTruthy()
    expect(screen.getByText("Chưa tải được hạn thanh toán")).toBeTruthy()
    expect(screen.queryByText("Hết thời gian này đơn sẽ tự động hủy")).toBeNull()
    expect(payButton()).toBeNull()
    expect(cancelButton()).toBeTruthy()
    expect(screen.queryByText("Không tải được đơn")).toBeNull()
  })

  it("'Thanh toán' gặp 409 PAYMENT_NOT_PENDING: làm mới đơn và payments, ẩn nút", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ extra: [{ method: "POST", url: LINK_URL, respond: failure(409, "PAYMENT_NOT_PENDING") }] })
    await advance(200)
    const orderBefore = mock.count("GET", ORDER_URL)
    await user.click(screen.getByRole("button", { name: "Thanh toán 105.000₫" }))
    await advance(200)
    expect(mock.count("GET", ORDER_URL)).toBeGreaterThan(orderBefore)
    expect(payButton()).toBeNull()
  })
})

describe("OrderDetailPage cụm D: tự khỏi sau lỗi đầu, PREPARING (012, D175)", () => {
  it("GET /payments lần đầu 500, lần hai PENDING: đồng hồ và nút 'Thanh toán' xuất hiện mà không tải lại trang", async () => {
    setup({ payment: (nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : ok(paymentBody("PENDING", 300))) })
    await advance(200)
    expect(screen.getByText("Chưa tải được hạn thanh toán")).toBeTruthy()
    expect(payButton()).toBeNull()
    await advance(5100)
    expect(screen.queryByText("Chưa tải được hạn thanh toán")).toBeNull()
    expect(screen.getByText("Hết thời gian này đơn sẽ tự động hủy")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
  })

  it("ngân sách: payments lỗi liên tục chỉ bị hỏi lại mỗi 5 giây (≤ 1 lần mỗi chu kỳ)", async () => {
    setup({ payment: failure(500, "INTERNAL_ERROR") })
    await advance(200)
    for (let cycle = 0; cycle < 3; cycle++) {
      const before = paymentCalls().length
      await advance(5000)
      expect(paymentCalls().length - before).toBeLessThanOrEqual(1)
    }
    expect(paymentCalls().length).toBeGreaterThan(1)
  })

  it("GET /payments lỗi 404 PAYMENT_NOT_FOUND: không hỏi lại", async () => {
    setup({ payment: failure(404, "PAYMENT_NOT_FOUND") })
    await advance(200)
    const before = paymentCalls().length
    await advance(15_000)
    expect(paymentCalls().length).toBe(before)
  })

  it("đơn COD hoặc đơn không chờ thanh toán không hỏi lại payments khi lỗi (không bật pollUntilLoaded)", async () => {
    setup({ order: ok(orderBody("PENDING_CONFIRMATION", { confirmRemainingSeconds: 540 })), payment: failure(500, "INTERNAL_ERROR") })
    await advance(200)
    const before = paymentCalls().length
    await advance(15_000)
    expect(paymentCalls().length).toBe(before)
  })

  it("PREPARING: hiện 'Đang tải hạn thanh toán…' (không để trống), chưa có 'Thanh toán', còn 'Hủy đơn'; rồi PENDING thì có đồng hồ", async () => {
    setup({
      payment: (nth) => (nth === 1 ? ok({ orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds: 2 }) : ok(paymentBody("PENDING", 300))),
    })
    await advance(200)
    expect(screen.getByText("Đang tải hạn thanh toán…")).toBeTruthy()
    expect(payButton()).toBeNull()
    expect(cancelButton()).toBeTruthy()
    await advance(5100)
    expect(screen.queryByText("Đang tải hạn thanh toán…")).toBeNull()
    expect(screen.getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
  })
})

// T059 (FR-551–FR-555, D176): khối "Hoàn tiền" ở chi tiết đơn VNPAY đã hủy, làm mới kể cả khi đơn đã ở trạng thái cuối.
describe("OrderDetailPage cụm E: hoàn tiền (012, D176)", () => {
  const CANCELLED_AT = "2026-12-16T03:00:00Z"
  const cancelledOrder = (overrides: Partial<OrderDetail> = {}) =>
    ok(orderBody("CANCELLED", { cancelReason: "CUSTOMER_CANCELLED", cancelledAt: CANCELLED_AT, paymentStatus: "PAID", ...overrides }))
  const paid = (refund: { status: string; reason: string } | null, extra: Record<string, unknown> = {}) =>
    ok(paymentBody("PAID", null, { paidAt: "2026-12-16T02:03:00Z", refund, ...extra }))
  const refundRegion = () => screen.queryByRole("region", { name: "Hoàn tiền" })
  const orderGets = () => mock.count("GET", ORDER_URL)

  it("hủy sau khi trả + lệnh hoàn PENDING: 'Đang hoàn tiền'; vẫn hỏi payments 5 giây dù đơn đã cuối; SUCCESS thì 'Đã hoàn tiền' và dừng", async () => {
    setup({
      order: cancelledOrder(),
      payment: (nth) =>
        nth < 3
          ? paid({ status: "PENDING", reason: "CUSTOMER_CANCELLED" })
          : ok(paymentBody("REFUNDED", null, { paidAt: "2026-12-16T02:03:00Z", refundedAt: "2026-12-16T03:05:00Z", refund: { status: "SUCCESS", reason: "CUSTOMER_CANCELLED" } })),
    })
    await advance(200)
    expect(within(refundRegion() as HTMLElement).getByText("Đang hoàn tiền")).toBeTruthy()
    expect(screen.getByText("Hệ thống đang hoàn 105.000₫ về phương thức bạn đã thanh toán.")).toBeTruthy()
    const orderBefore = orderGets()
    await advance(5100)
    expect(paymentCalls()).toHaveLength(2)
    await advance(5100)
    expect(paymentCalls()).toHaveLength(3)
    expect(within(refundRegion() as HTMLElement).getByText("Đã hoàn tiền")).toBeTruthy()
    await advance(30_000)
    expect(paymentCalls()).toHaveLength(3) // dừng khi lệnh hoàn ở trạng thái cuối
    expect(orderGets()).toBe(orderBefore) // đơn đã cuối: không hỏi lại đơn
  })

  it("lệnh hoàn SUCCESS ngay lần đầu: 'Đã hoàn tiền' và không hỏi lại", async () => {
    setup({ order: cancelledOrder({ paymentStatus: "REFUNDED" }), payment: paid({ status: "SUCCESS", reason: "CUSTOMER_CANCELLED" }) })
    await advance(200)
    expect(within(refundRegion() as HTMLElement).getByText("Đã hoàn tiền")).toBeTruthy()
    await advance(20_000)
    expect(paymentCalls()).toHaveLength(1)
  })

  it("lệnh hoàn FAILED: lời nhắn giữ mã đơn, không liên kết, và dừng hỏi", async () => {
    setup({ order: cancelledOrder(), payment: paid({ status: "FAILED", reason: "CUSTOMER_CANCELLED" }) })
    await advance(200)
    const region = refundRegion() as HTMLElement
    expect(within(region).getByText("Chưa hoàn được")).toBeTruthy()
    expect(within(region).getByText(/Vui lòng giữ lại mã đơn DH-0061\./)).toBeTruthy()
    expect(region.querySelector("a")).toBeNull()
    expect(region.textContent).not.toMatch(/phút|giờ|ngày|liên hệ|hỗ trợ/i)
    await advance(20_000)
    expect(paymentCalls()).toHaveLength(1)
  })

  it("đơn hủy + PAID + chưa có lệnh hoàn (refund null): 'Đang hoàn tiền' và hỏi lại tới khi có kết quả", async () => {
    setup({
      order: cancelledOrder(),
      payment: (nth) => (nth === 1 ? paid(null) : paid({ status: "SUCCESS", reason: "RESTAURANT_REJECTED" })),
    })
    await advance(200)
    expect(within(refundRegion() as HTMLElement).getByText("Đang hoàn tiền")).toBeTruthy()
    await advance(5100)
    expect(within(refundRegion() as HTMLElement).getByText("Đã hoàn tiền")).toBeTruthy()
  })

  it("thanh toán đến muộn (LATE_PAYMENT): thêm câu giải thích", async () => {
    setup({
      order: cancelledOrder({ cancelReason: "PAYMENT_TIMEOUT" }),
      payment: paid({ status: "PENDING", reason: "LATE_PAYMENT" }),
    })
    await advance(200)
    expect(screen.getByText("Đơn đã bị hủy trước khi hệ thống nhận được thanh toán của bạn nên khoản này được hoàn lại.")).toBeTruthy()
  })

  it.each([["FAILED"], ["CANCELLED"]])(
    "đơn hủy mà payments %s, không có lệnh hoàn: không có khối, có câu 'Bạn chưa bị trừ tiền cho đơn này.'",
    async (payStatus) => {
      setup({ order: cancelledOrder({ paymentStatus: "UNPAID" }), payment: ok(paymentBody(payStatus, null)) })
      await advance(200)
      expect(refundRegion()).toBeNull()
      expect(screen.getByText("Bạn chưa bị trừ tiền cho đơn này.")).toBeTruthy()
      await advance(20_000)
      expect(paymentCalls()).toHaveLength(1)
    }
  )

  it("đơn hủy do thanh toán thất bại: giữ câu cũ 'Đơn đã bị hủy và bạn chưa bị trừ tiền.', không thêm câu thứ hai", async () => {
    setup({
      order: cancelledOrder({ cancelReason: "PAYMENT_FAILED", paymentStatus: "UNPAID" }),
      payment: ok(paymentBody("FAILED", null)),
    })
    await advance(200)
    expect(screen.getByText("Đơn đã bị hủy và bạn chưa bị trừ tiền.")).toBeTruthy()
    expect(screen.queryByText("Bạn chưa bị trừ tiền cho đơn này.")).toBeNull()
  })

  it("GET payments lỗi 503 lần đầu: trang đơn còn, dòng nhỏ 'sẽ thử lại', KHÔNG nói 'Chưa hoàn được'; khỏi thì hiện khối", async () => {
    setup({
      order: cancelledOrder(),
      payment: (nth) => (nth === 1 ? failure(503, "SERVICE_UNAVAILABLE") : paid({ status: "PENDING", reason: "CUSTOMER_CANCELLED" })),
    })
    await advance(200)
    expect(screen.getByRole("heading", { name: "Đơn DH-0061" })).toBeTruthy()
    expect(screen.getByText("Chưa tải được thông tin hoàn tiền, sẽ thử lại")).toBeTruthy()
    expect(screen.queryByText("Chưa hoàn được")).toBeNull()
    expect(refundRegion()).toBeNull()
    await advance(5100)
    expect(screen.queryByText("Chưa tải được thông tin hoàn tiền, sẽ thử lại")).toBeNull()
    expect(within(refundRegion() as HTMLElement).getByText("Đang hoàn tiền")).toBeTruthy()
  })

  it("lỗi khi làm mới nhưng đã có dữ liệu: giữ khối, không hiện dòng lỗi", async () => {
    setup({
      order: cancelledOrder(),
      payment: (nth) => (nth === 1 ? paid({ status: "PENDING", reason: "CUSTOMER_CANCELLED" }) : failure(503, "SERVICE_UNAVAILABLE")),
    })
    await advance(200)
    await advance(5100)
    expect(within(refundRegion() as HTMLElement).getByText("Đang hoàn tiền")).toBeTruthy()
    expect(screen.queryByText("Chưa tải được thông tin hoàn tiền, sẽ thử lại")).toBeNull()
  })

  it("GET payments 404 PAYMENT_NOT_FOUND của đơn hủy: không khối, không dòng lỗi, không hỏi lại", async () => {
    setup({ order: cancelledOrder({ paymentStatus: "UNPAID" }), payment: failure(404, "PAYMENT_NOT_FOUND") })
    await advance(200)
    expect(refundRegion()).toBeNull()
    expect(screen.queryByText("Chưa tải được thông tin hoàn tiền, sẽ thử lại")).toBeNull()
    await advance(20_000)
    expect(paymentCalls()).toHaveLength(1)
  })

  it("tab ẩn: không hỏi payments khi đang hoàn; tab hiện lại: hỏi ngay", async () => {
    setup({ order: cancelledOrder(), payment: paid({ status: "PENDING", reason: "CUSTOMER_CANCELLED" }) })
    await advance(200)
    expect(paymentCalls()).toHaveLength(1)
    act(() => focusManager.setFocused(false))
    await advance(20_000)
    expect(paymentCalls()).toHaveLength(1)
    act(() => focusManager.setFocused(true))
    await advance(100)
    expect(paymentCalls()).toHaveLength(2)
    act(() => focusManager.setFocused(undefined))
  })

  it("tiến trình đơn hủy sau khi trả giữ bước 'Đã thanh toán' kèm giờ (US3 kịch bản 9)", async () => {
    setup({ order: cancelledOrder(), payment: paid({ status: "PENDING", reason: "CUSTOMER_CANCELLED" }) })
    await advance(200)
    const labels = stepLabels()
    const paidStep = labels.find((label) => label.includes("Đã thanh toán"))
    expect(paidStep).toBeTruthy()
    expect(paidStep).toContain("09:03") // paidAt 02:03Z = 09:03 giờ Việt Nam
    expect(labels.some((label) => label.includes("Đã hủy"))).toBe(true)
  })

  it("dòng phương thức: đơn VNPAY đã hoàn hiện 'VNPay · Đã hoàn tiền' (FR-551)", async () => {
    setup({
      order: cancelledOrder({ paymentStatus: "REFUNDED" }),
      payment: paid({ status: "SUCCESS", reason: "CUSTOMER_CANCELLED" }),
    })
    await advance(200)
    expect(screen.getByText(/VNPay · Đã hoàn tiền/)).toBeTruthy()
  })

  it("đơn COD hủy: không khối hoàn tiền, không gọi payment-service (FR-555)", async () => {
    setup({
      order: ok(orderBody("CANCELLED", { paymentMethod: "COD", cancelReason: "CUSTOMER_CANCELLED", cancelledAt: CANCELLED_AT })),
    })
    await advance(20_000)
    expect(paymentCalls()).toHaveLength(0)
    expect(refundRegion()).toBeNull()
    expect(screen.queryByText("Chưa tải được thông tin hoàn tiền, sẽ thử lại")).toBeNull()
  })

  it("đơn VNPAY không phải đã hủy (đang chờ quán xác nhận, đã PAID): không khối, không hỏi lại", async () => {
    setup({
      order: ok(orderBody("PENDING_CONFIRMATION", { paymentStatus: "PAID", confirmRemainingSeconds: 500 })),
      payment: paid(null),
    })
    await advance(20_000)
    expect(refundRegion()).toBeNull()
    expect(paymentCalls()).toHaveLength(1)
  })
})

// Sửa sau khi chụp ảnh (ket-qua.md mục 14): đơn tự chuyển sang trạng thái cuối khi khách đang xem thì hỏi lại payments
// đúng một lần ngay lúc đó (không thêm vòng thăm dò), để câu "chưa bị trừ tiền" và khối "Hoàn tiền" hiện ra mà không chờ nhịp sau.
describe("OrderDetailPage cụm F: đơn tự sang trạng thái cuối khi đang xem", () => {
  const timedOut = orderBody("CANCELLED", { cancelReason: "PAYMENT_TIMEOUT", cancelledAt: "2026-12-16T02:11:00Z" })
  const confirmTimedOut = orderBody("CANCELLED", { cancelReason: "CONFIRMATION_TIMEOUT", cancelledAt: "2026-12-16T02:11:00Z", paymentStatus: "PAID" })
  const waitingConfirm = orderBody("PENDING_CONFIRMATION", { paymentStatus: "PAID", confirmRemainingSeconds: 500 })
  const paidNoRefund = paymentBody("PAID", null, { paidAt: "2026-12-16T02:03:00Z" })
  const refunded = paymentBody("REFUNDED", null, {
    paidAt: "2026-12-16T02:03:00Z",
    refundedAt: "2026-12-16T02:12:00Z",
    refund: { status: "SUCCESS", reason: "CONFIRMATION_TIMEOUT" },
  })
  const refundRegion = () => screen.queryByRole("region", { name: "Hoàn tiền" })
  const NOT_CHARGED = "Đơn đã bị hủy và bạn chưa bị trừ tiền."

  it("PAYMENT_TIMEOUT: nhịp 5 giây đơn sang CANCELLED, payments còn PENDING (chậm): hỏi lại một lần ngay, câu 'chưa bị trừ tiền' hiện, không có vòng thăm dò mới", async () => {
    setup({
      order: (nth) => (nth === 1 ? ok(orderBody("PENDING_PAYMENT")) : ok(timedOut)),
      // lần 1: còn 4 giây; lần 2 (cùng nhịp với đơn): server chưa kịp ghi hủy; lần 3 trở đi: CANCELLED
      payment: (nth) => (nth === 1 ? ok(paymentBody("PENDING", 4)) : nth === 2 ? ok(paymentBody("PENDING", 0)) : ok(paymentBody("CANCELLED", null))),
    })
    await advance(200)
    expect(screen.queryByText(NOT_CHARGED)).toBeNull()
    await advance(5200)
    expect(cancelButton()).toBeNull() // đơn đã sang CANCELLED
    expect(screen.getByText(NOT_CHARGED)).toBeTruthy()
    expect(paymentCalls()).toHaveLength(3)
    await advance(30_000)
    expect(paymentCalls()).toHaveLength(3) // payments đã CANCELLED, không còn lý do hỏi
  })

  it("CONFIRMATION_TIMEOUT sau khi đã trả: khối 'Hoàn tiền' hiện ngay khi đơn sang CANCELLED, không cần tải lại", async () => {
    setup({
      order: (nth) => (nth === 1 ? ok(waitingConfirm) : ok(confirmTimedOut)),
      payment: ok(paidNoRefund), // payments chưa có lệnh hoàn: khối suy ra từ đơn CANCELLED + PAID
    })
    await advance(200)
    expect(refundRegion()).toBeNull()
    await advance(5200)
    expect(within(refundRegion() as HTMLElement).getByText("Đang hoàn tiền")).toBeTruthy()
    expect(screen.getByText("Hệ thống đang hoàn 105.000₫ về phương thức bạn đã thanh toán.")).toBeTruthy()
  })

  it("CONFIRMATION_TIMEOUT sau khi đã trả: hỏi lại payments một lần ngay khi đơn sang CANCELLED, 'Đã hoàn tiền' hiện không chờ nhịp sau", async () => {
    setup({
      order: (nth) => (nth === 1 ? ok(waitingConfirm) : ok(confirmTimedOut)),
      payment: (nth) => (nth === 1 ? ok(paidNoRefund) : ok(refunded)),
    })
    await advance(200)
    expect(paymentCalls()).toHaveLength(1) // đơn chờ quán xác nhận: payments chỉ hỏi một lần
    await advance(5200)
    expect(within(refundRegion() as HTMLElement).getByText("Đã hoàn tiền")).toBeTruthy()
    expect(paymentCalls()).toHaveLength(2)
    await advance(30_000)
    expect(paymentCalls()).toHaveLength(2) // lệnh hoàn đã cuối
  })

  it("đơn COD tự sang CANCELLED khi đang xem: không gọi payment-service", async () => {
    setup({
      order: (nth) => (nth === 1 ? ok(orderBody("PENDING_CONFIRMATION", { paymentMethod: "COD", confirmRemainingSeconds: 500 })) : ok(orderBody("CANCELLED", { paymentMethod: "COD", cancelReason: "CONFIRMATION_TIMEOUT", cancelledAt: "2026-12-16T02:11:00Z" }))),
    })
    await advance(5200)
    expect(cancelButton()).toBeNull()
    expect(paymentCalls()).toHaveLength(0)
  })

  it("mở trang khi đơn đã ở trạng thái cuối: không hỏi thêm lần nào (chỉ lần tải đầu)", async () => {
    setup({ order: ok(timedOut), payment: ok(paymentBody("CANCELLED", null)) })
    await advance(200)
    expect(screen.getByText(NOT_CHARGED)).toBeTruthy()
    await advance(20_000)
    expect(paymentCalls()).toHaveLength(1)
  })
})
