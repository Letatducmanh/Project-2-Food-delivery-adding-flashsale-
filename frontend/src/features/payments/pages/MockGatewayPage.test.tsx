import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen } from "@testing-library/react"
import { useEffect } from "react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter, Route, Routes, useLocation } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { MockGatewayPage } from "@/features/payments/pages/MockGatewayPage"
import { PENDING_ORDER_KEY } from "@/features/payments/pendingOrder"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply } from "@/test/mockAdapter"

// T041 (D167, FR-515): trang cổng thanh toán giả lập. Mã đơn từ bộ nhớ phiên; số tiền từ GET /payments; không đọc địa chỉ.

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const PAYMENT_URL = "/api/payment-service/payments/orders/61"
const MOCK_URL = "/api/payment-service/payments/orders/61/mock-result"

const payment = (extra: Record<string, unknown> = {}): Reply => ({
  status: 200,
  data: {
    orderId: 61,
    orderCode: "DH-0061",
    method: "VNPAY",
    amount: 105000,
    paymentStatus: "PENDING",
    paymentDeadline: "2026-12-16T09:40:00Z",
    paymentRemainingSeconds: 480,
    paidAt: null,
    refundedAt: null,
    latestTransaction: null,
    refund: null,
    ...extra,
  },
})
const mockOk = (outcome: string): Reply => ({ status: 200, data: { orderId: 61, outcome, ipnRspCode: "00" } })
const failure = (status: number, code: string): Reply => ({ status, data: { code, message: "x" } })

let mock: MockAdapter
let uninstall: () => void
let where: string

function Where() {
  const location = useLocation()
  useEffect(() => {
    where = location.pathname + location.search
  })
  return null
}

interface Options {
  pending?: string | null
  payment?: Reply
  mockResult?: Reply | ((nth: number) => Reply)
  mockDelayMs?: number
  entry?: string
}

function setup({ pending = "61", payment: pay = payment(), mockResult = mockOk("SUCCESS"), mockDelayMs, entry = "/thanh-toan/cong-gia-lap" }: Options = {}) {
  if (pending !== null) sessionStorage.setItem(PENDING_ORDER_KEY, pending)
  mock = createMockAdapter([
    { method: "GET", url: PAYMENT_URL, respond: pay },
    {
      method: "POST",
      url: MOCK_URL,
      respond: typeof mockResult === "function" ? (_req, nth) => mockResult(nth) : mockResult,
      delayMs: mockDelayMs,
    },
  ])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[entry]}>
        <Where />
        <Routes>
          <Route path="/thanh-toan/cong-gia-lap" element={<MockGatewayPage />} />
          <Route path="/thanh-toan/ket-qua" element={<p>TRANG KẾT QUẢ</p>} />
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

const success = () => screen.getByRole("button", { name: "Thanh toán thành công" }) as HTMLButtonElement
const fail = () => screen.getByRole("button", { name: "Thanh toán thất bại" }) as HTMLButtonElement
const mockCalls = () => mock.calls.filter((call) => call.url.endsWith("/mock-result"))
const href = (name: string) => screen.getByRole("link", { name }).getAttribute("href")

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  resetSessionStoreForTests()
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
  sessionStorage.clear()
})

afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
  vi.restoreAllMocks()
  sessionStorage.clear()
  vi.useRealTimers()
})

describe("MockGatewayPage: hiển thị", () => {
  it("tiêu đề, biểu ngữ thử nghiệm, mã đơn và số tiền từ GET /payments", async () => {
    setup()
    await advance(50)
    expect(screen.getByRole("heading", { level: 1, name: "Cổng thanh toán giả lập" })).toBeTruthy()
    expect(screen.getByText("Chế độ thử nghiệm, không trừ tiền thật")).toBeTruthy()
    expect(screen.getByText("DH-0061")).toBeTruthy()
    expect(screen.getByText("105.000₫")).toBeTruthy()
    expect(mock.count("GET", PAYMENT_URL)).toBe(1)
  })

  it("có paymentRemainingSeconds: hiện đồng hồ 'Còn mm:ss để thanh toán' (T048)", async () => {
    setup()
    await advance(50)
    expect(screen.getByText("Còn 08:00 để thanh toán")).toBeTruthy()
    await advance(5000)
    expect(screen.getByText("Còn 07:55 để thanh toán")).toBeTruthy()
  })

  it("paymentRemainingSeconds null: không có đồng hồ (T048)", async () => {
    setup({ payment: payment({ paymentRemainingSeconds: null }) })
    await advance(50)
    expect(screen.getByText("105.000₫")).toBeTruthy()
    expect(document.body.textContent).not.toContain("để thanh toán")
    expect(document.body.textContent).not.toContain("Đã quá hạn thanh toán")
  })

  it("không có mã đơn: 'Không xác định được đơn cần thanh toán.' + 'Xem đơn của tôi', không gọi API", async () => {
    setup({ pending: null })
    await advance(50)
    expect(screen.getByText("Không xác định được đơn cần thanh toán.")).toBeTruthy()
    expect(href("Xem đơn của tôi")).toBe("/don-hang")
    expect(screen.queryByRole("button", { name: "Thanh toán thành công" })).toBeNull()
    expect(mock.calls).toHaveLength(0)
  })

  it("địa chỉ có vnp_*: số tiền và nút vẫn lấy từ GET /payments, không tự bấm, không đổi outcome", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ entry: "/thanh-toan/cong-gia-lap?vnp_ResponseCode=00&vnp_Amount=1&vnp_TxnRef=abc" })
    await advance(50)
    expect(screen.getByText("105.000₫")).toBeTruthy()
    expect(screen.queryByText("0₫")).toBeNull()
    expect(mockCalls()).toHaveLength(0)
    await user.click(fail())
    await advance(50)
    expect(mockCalls()).toHaveLength(1)
    expect(mockCalls()[0]!.body).toEqual({ outcome: "FAILED" })
  })
})

describe("MockGatewayPage: bấm nút", () => {
  it("'Thanh toán thành công' gọi outcome SUCCESS rồi sang /thanh-toan/ket-qua không tham số", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ entry: "/thanh-toan/cong-gia-lap?vnp_ResponseCode=00" })
    await advance(50)
    await user.click(success())
    await advance(50)
    expect(mockCalls()).toHaveLength(1)
    expect(mockCalls()[0]!.body).toEqual({ outcome: "SUCCESS" })
    expect(screen.getByText("TRANG KẾT QUẢ")).toBeTruthy()
    expect(where).toBe("/thanh-toan/ket-qua")
  })

  it("'Thanh toán thất bại' gọi outcome FAILED rồi sang trang kết quả", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ mockResult: mockOk("FAILED") })
    await advance(50)
    await user.click(fail())
    await advance(50)
    expect(mockCalls()[0]!.body).toEqual({ outcome: "FAILED" })
    expect(where).toBe("/thanh-toan/ket-qua")
  })

  it("đang gửi: khóa cả hai nút, bấm thêm không gửi thêm", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ mockDelayMs: 500 })
    await advance(50)
    await user.click(success())
    await advance(50)
    expect(success().disabled).toBe(true)
    expect(fail().disabled).toBe(true)
    await user.click(fail())
    await user.click(success())
    await advance(800)
    expect(mockCalls()).toHaveLength(1)
  })
})

describe("MockGatewayPage: lỗi (error-messages-delta mục 3)", () => {
  it("404 NOT_FOUND: khối 'không bật' + 'Xem đơn của tôi', thay hai nút", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ mockResult: failure(404, "NOT_FOUND") })
    await advance(50)
    await user.click(success())
    await advance(50)
    expect(screen.getByText("Cổng thanh toán thử nghiệm không bật. Hệ thống đang dùng cổng thanh toán thật.")).toBeTruthy()
    expect(href("Xem đơn của tôi")).toBe("/don-hang")
    expect(screen.queryByRole("button", { name: "Thanh toán thành công" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Thanh toán thất bại" })).toBeNull()
  })

  it.each([
    [409, "PAYMENT_NOT_PENDING", "Giao dịch này đã được xử lý hoặc không còn chờ thanh toán."],
    [409, "PAYMENT_EXPIRED", "Giao dịch đã quá hạn thanh toán."],
  ])("%s %s: câu đúng + 'Xem kết quả' sang /thanh-toan/ket-qua", async (status, code, text) => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ mockResult: failure(status, code) })
    await advance(50)
    await user.click(success())
    await advance(50)
    expect(screen.getByText(text)).toBeTruthy()
    expect(href("Xem kết quả")).toBe("/thanh-toan/ket-qua")
  })

  it("409 PAYMENT_NOT_ONLINE: câu COD + 'Xem đơn của tôi'", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ mockResult: failure(409, "PAYMENT_NOT_ONLINE") })
    await advance(50)
    await user.click(success())
    await advance(50)
    expect(screen.getByText("Đơn này thanh toán khi nhận hàng.")).toBeTruthy()
    expect(href("Xem đơn của tôi")).toBe("/don-hang")
  })

  it("503 PAYMENT_NOT_CONFIGURED: câu riêng, giữ hai nút", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ mockResult: failure(503, "PAYMENT_NOT_CONFIGURED") })
    await advance(50)
    await user.click(success())
    await advance(50)
    expect(screen.getByText("Cổng thanh toán thử nghiệm chưa được cấu hình.")).toBeTruthy()
    expect(success().disabled).toBe(false)
    expect(fail().disabled).toBe(false)
  })

  it("lỗi mạng: giữ hai nút (mở khóa) để thử lại và thử lại được", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ mockResult: (nth) => (nth === 1 ? ({ networkError: true } as Reply) : mockOk("SUCCESS")) })
    await advance(50)
    await user.click(success())
    await advance(50)
    expect(screen.getByRole("alert")).toBeTruthy()
    expect(success().disabled).toBe(false)
    expect(fail().disabled).toBe(false)
    await user.click(success())
    await advance(50)
    expect(mockCalls()).toHaveLength(2)
    expect(where).toBe("/thanh-toan/ket-qua")
  })
})

describe("MockGatewayPage: tải thanh toán", () => {
  it("404 PAYMENT_NOT_FOUND khi tải: câu riêng + 'Xem đơn của tôi', không có nút", async () => {
    setup({ payment: failure(404, "PAYMENT_NOT_FOUND") })
    await advance(50)
    expect(screen.getByText("Không tìm thấy thanh toán của đơn này.")).toBeTruthy()
    expect(href("Xem đơn của tôi")).toBe("/don-hang")
    expect(screen.queryByRole("button", { name: "Thanh toán thành công" })).toBeNull()
  })

  it("lỗi tải khác: ErrorState + 'Thử lại'", async () => {
    setup({ payment: failure(503, "SERVICE_UNAVAILABLE") })
    await advance(50)
    expect(screen.getByRole("alert")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Thử lại" })).toBeTruthy()
  })
})
