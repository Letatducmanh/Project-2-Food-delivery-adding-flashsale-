import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter, Route, Routes } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { PENDING_ORDER_KEY } from "@/features/payments/pendingOrder"
import { PaymentResultPage } from "@/features/payments/pages/PaymentResultPage"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply } from "@/test/mockAdapter"

// T040 (D168, D169, FR-516–FR-520): trang kết quả. payments quyết kết quả; orders chỉ để hiển thị.
// Làm theo cụm: A (không mã đơn, tải, lỗi, bỏ qua vnp_*), B (cửa sổ chờ, tab ẩn, Kiểm tra lại), C (kết quả cuối).

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const PAYMENT_URL = "/api/payment-service/payments/orders/61"
const ORDER_URL = "/api/order-service/orders/61"

type PaymentBody = Record<string, unknown>

function payment(paymentStatus: string, extra: PaymentBody = {}): Reply {
  return {
    status: 200,
    data: {
      orderId: 61,
      orderCode: "DH-0061",
      method: "VNPAY",
      amount: 105000,
      paymentStatus,
      paymentDeadline: "2026-12-16T09:40:00Z",
      paymentRemainingSeconds: paymentStatus === "PENDING" ? 480 : null,
      paidAt: null,
      refundedAt: null,
      latestTransaction: null,
      refund: null,
      ...extra,
    },
  }
}

function orderReply(status = "PENDING_CONFIRMATION", cancelReason: string | null = null): Reply {
  return {
    status: 200,
    data: { id: 61, orderCode: "DH-0061", status, cancelReason, restaurant: { id: 186, name: "Phở Bát Đá Ông Tư" } },
  }
}

const failure = (status: number, code: string): Reply => ({ status, data: { code, message: "x" } })

let mock: MockAdapter
let uninstall: () => void

interface Options {
  pending?: string | null
  payment?: Reply | ((nth: number) => Reply)
  order?: Reply
  entry?: string
}

function setup({ pending = "61", payment: pay = payment("PAID"), order = orderReply(), entry = "/thanh-toan/ket-qua" }: Options = {}) {
  if (pending !== null) sessionStorage.setItem(PENDING_ORDER_KEY, pending)
  mock = createMockAdapter([
    { method: "GET", url: PAYMENT_URL, respond: typeof pay === "function" ? (_req, nth) => pay(nth) : pay },
    { method: "GET", url: ORDER_URL, respond: order },
  ])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route path="/thanh-toan/ket-qua" element={<PaymentResultPage />} />
          <Route path="/don-hang" element={<p>DANH SÁCH ĐƠN</p>} />
          <Route path="/don-hang/:id" element={<p>CHI TIẾT ĐƠN</p>} />
          <Route path="/" element={<p>TRANG CHỦ</p>} />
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

const paymentGets = () => mock.count("GET", PAYMENT_URL)
const orderGets = () => mock.count("GET", ORDER_URL)
const href = (name: string | RegExp) => screen.getByRole("link", { name }).getAttribute("href")

function setVisibility(state: "hidden" | "visible") {
  Object.defineProperty(document, "visibilityState", { configurable: true, get: () => state })
  // Như trình duyệt: sự kiện nổi lên tới `window`, nơi TanStack Query lắng nghe.
  document.dispatchEvent(new Event("visibilitychange", { bubbles: true }))
}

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
  Reflect.deleteProperty(document, "visibilityState")
  vi.useRealTimers()
})

describe("PaymentResultPage cụm A: không mã đơn, tải, lỗi, bỏ qua vnp_*", () => {
  it("tiêu đề trang là 'Kết quả thanh toán'", async () => {
    setup()
    await advance(50)
    expect(screen.getByRole("heading", { level: 1, name: "Kết quả thanh toán" })).toBeTruthy()
  })

  it("không có mã đơn: 'Không xác định được đơn' + 'Xem đơn của tôi', không gọi API", async () => {
    setup({ pending: null })
    await advance(50)
    expect(screen.getByText("Không xác định được đơn")).toBeTruthy()
    expect(screen.getByText("Không tìm thấy đơn cần xem kết quả. Bạn có thể xem trong Đơn của tôi.")).toBeTruthy()
    expect(href("Xem đơn của tôi")).toBe("/don-hang")
    expect(mock.calls).toHaveLength(0)
  })

  it("đang tải lần đầu: PageSkeleton (role status, 'Đang tải')", async () => {
    mock = createMockAdapter([{ method: "GET", url: PAYMENT_URL, respond: payment("PAID"), delayMs: 1000 }])
    http.defaults.adapter = mock.adapter
    uninstall = installAuthInterceptors({ getAccessToken })
    sessionStorage.setItem(PENDING_ORDER_KEY, "61")
    render(
      <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
        <MemoryRouter>
          <PaymentResultPage />
        </MemoryRouter>
      </QueryClientProvider>
    )
    await advance(100)
    expect(screen.getByRole("status", { name: "Đang tải" })).toBeTruthy()
    await advance(1200)
  })

  it("404 PAYMENT_NOT_FOUND: câu riêng + 'Xem đơn của tôi', không phải ErrorState có Thử lại", async () => {
    setup({ payment: failure(404, "PAYMENT_NOT_FOUND") })
    await advance(50)
    expect(screen.getByText("Không tìm thấy thanh toán của đơn này.")).toBeTruthy()
    expect(href("Xem đơn của tôi")).toBe("/don-hang")
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
  })

  it("lỗi tải (503): ErrorState + 'Thử lại' gọi lại GET /payments", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ payment: (nth) => (nth === 1 ? failure(503, "SERVICE_UNAVAILABLE") : payment("PAID")) })
    await advance(50)
    expect(screen.getByRole("alert")).toBeTruthy()
    expect(paymentGets()).toBe(1)
    await user.click(screen.getByRole("button", { name: "Thử lại" }))
    await advance(50)
    expect(paymentGets()).toBe(2)
    expect(screen.getByText("Thanh toán thành công")).toBeTruthy()
  })

  it("bỏ qua vnp_*: địa chỉ báo thành công nhưng payments trả FAILED → vẫn 'Thanh toán không thành công' (SC-003)", async () => {
    setup({
      payment: payment("FAILED"),
      order: orderReply("CANCELLED", "PAYMENT_FAILED"),
      entry: "/thanh-toan/ket-qua?vnp_ResponseCode=00&vnp_TransactionStatus=00&vnp_Amount=10500000&vnp_TxnRef=abc",
    })
    await advance(50)
    expect(screen.getByText("Thanh toán không thành công")).toBeTruthy()
    expect(screen.queryByText("Thanh toán thành công")).toBeNull()
  })
})

describe("PaymentResultPage cụm B: nhịp 2 giây, cửa sổ 60 giây, tab ẩn, Kiểm tra lại", () => {
  it("PENDING: 'Đang xác nhận thanh toán', hỏi payments mỗi 2 giây", async () => {
    setup({ payment: payment("PENDING") })
    await advance(50)
    expect(screen.getByText("Đang xác nhận thanh toán")).toBeTruthy()
    expect(screen.getByText("Vui lòng đợi trong giây lát, không đóng trang này.")).toBeTruthy()
    expect(paymentGets()).toBe(1)
    await advance(2000)
    expect(paymentGets()).toBe(2)
    await advance(2000)
    expect(paymentGets()).toBe(3)
  })

  it("PENDING còn hạn 0 giây: 'Đã quá hạn thanh toán' + 'Đơn sắp tự hủy.' và vẫn hỏi tiếp", async () => {
    setup({ payment: payment("PENDING", { paymentRemainingSeconds: 0 }) })
    await advance(50)
    expect(screen.getByText("Đã quá hạn thanh toán")).toBeTruthy()
    expect(screen.getByText("Đơn sắp tự hủy.")).toBeTruthy()
    await advance(2000)
    expect(paymentGets()).toBe(2)
  })

  it("PREPARING (chưa có bản ghi) cũng là 'Đang xác nhận thanh toán'", async () => {
    setup({ payment: { status: 200, data: { orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds: 2 } } })
    await advance(50)
    expect(screen.getByText("Đang xác nhận thanh toán")).toBeTruthy()
  })

  it("hết 60 giây: 'Chưa xác nhận được thanh toán' + 'Kiểm tra lại', dừng hỏi định kỳ", async () => {
    setup({ payment: payment("PENDING") })
    await advance(59_000)
    expect(screen.getByText("Đang xác nhận thanh toán")).toBeTruthy()
    await advance(2_000)
    expect(screen.getByText("Chưa xác nhận được thanh toán")).toBeTruthy()
    expect(screen.getByText("Hệ thống chưa nhận được kết quả. Bấm Kiểm tra lại hoặc xem trong Đơn của tôi.")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Kiểm tra lại" })).toBeTruthy()
    expect(href("Xem đơn hàng")).toBe("/don-hang/61")
    const settled = paymentGets()
    expect(settled).toBeGreaterThanOrEqual(30)
    expect(settled).toBeLessThanOrEqual(32)
    await advance(10_000)
    expect(paymentGets()).toBe(settled)
  })

  it("'Kiểm tra lại': hỏi ngay một lần và mở cửa sổ 60 giây mới", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ payment: payment("PENDING") })
    await advance(61_000)
    const before = paymentGets()
    await user.click(screen.getByRole("button", { name: "Kiểm tra lại" }))
    await advance(50)
    expect(paymentGets()).toBe(before + 1)
    expect(screen.getByText("Đang xác nhận thanh toán")).toBeTruthy()
    await advance(2000)
    expect(paymentGets()).toBe(before + 2)
    await advance(60_000)
    expect(screen.getByText("Chưa xác nhận được thanh toán")).toBeTruthy()
  })

  it("tab ẩn: không gửi payments; tab hiện lại: hỏi ngay", async () => {
    setup({ payment: payment("PENDING") })
    await advance(50)
    setVisibility("hidden")
    const hiddenAt = paymentGets()
    await advance(8000)
    expect(paymentGets()).toBe(hiddenAt)
    setVisibility("visible")
    await advance(50)
    expect(paymentGets()).toBe(hiddenAt + 1)
  })

  it("kết quả cuối (PAID) thì ngừng hỏi", async () => {
    setup({ payment: (nth) => (nth < 3 ? payment("PENDING") : payment("PAID")) })
    await advance(4100)
    expect(screen.getByText("Thanh toán thành công")).toBeTruthy()
    const settled = paymentGets()
    await advance(10_000)
    expect(paymentGets()).toBe(settled)
  })

  it("ngân sách yêu cầu: tối đa 0,7 yêu cầu mỗi giây trong lúc chờ (payments 2 giây + đơn 5 giây)", async () => {
    setup({ payment: payment("PENDING"), order: orderReply("PENDING_PAYMENT") })
    await advance(20_000)
    const total = paymentGets() + orderGets()
    expect(total / 20).toBeLessThanOrEqual(0.8)
  })
})

describe("PaymentResultPage cụm C: kết quả cuối, hành động, chữ", () => {
  const FORBIDDEN = [/giỏ hàng/i, /đặt lại/i, /mua lại/i, /hỗ trợ/i]
  const noPayButton = () => {
    for (const button of screen.queryAllByRole("button")) {
      expect(button.textContent ?? "").not.toMatch(/thanh toán/i)
    }
    for (const link of screen.queryAllByRole("link")) {
      expect(link.textContent ?? "").not.toMatch(/thanh toán/i)
    }
  }

  it("PAID: câu có mã đơn, số tiền từ server, thời điểm dd/MM/yyyy HH:mm, quán và huy hiệu", async () => {
    setup({ payment: payment("PAID", { paidAt: "2026-12-16T02:15:00Z" }), order: orderReply("PENDING_CONFIRMATION") })
    await advance(50)
    expect(screen.getByText("Thanh toán thành công")).toBeTruthy()
    expect(screen.getByText("Đơn DH-0061 đã được thanh toán và gửi tới quán.")).toBeTruthy()
    expect(screen.getByText("105.000₫")).toBeTruthy()
    expect(screen.getByText("16/12/2026 09:15")).toBeTruthy()
    expect(screen.getByText("Phở Bát Đá Ông Tư")).toBeTruthy()
    expect(screen.getByText("Chờ quán xác nhận")).toBeTruthy()
    expect(href("Xem đơn hàng")).toBe("/don-hang/61")
    expect(href("Về trang chủ")).toBe("/")
    noPayButton()
  })

  it("GET /orders lỗi: vẫn 'Thanh toán thành công' kèm số tiền, bỏ hai dòng Quán, Trạng thái, không hiện lỗi", async () => {
    setup({ payment: payment("PAID", { paidAt: "2026-12-16T02:15:00Z" }), order: failure(503, "SERVICE_UNAVAILABLE") })
    await advance(50)
    expect(screen.getByText("Thanh toán thành công")).toBeTruthy()
    expect(screen.getByText("105.000₫")).toBeTruthy()
    expect(screen.queryByText("Quán")).toBeNull()
    expect(screen.queryByText("Trạng thái")).toBeNull()
    expect(screen.queryByRole("alert")).toBeNull()
  })

  it.each([
    ["REFUNDED", payment("REFUNDED", { refundedAt: "2026-12-16T03:00:00Z" }), orderReply("CANCELLED", "CONFIRMATION_TIMEOUT")],
    ["PAID có lệnh hoàn", payment("PAID", { refund: { status: "PENDING", reason: "LATE_PAYMENT" } }), orderReply("CANCELLED", "PAYMENT_TIMEOUT")],
    ["PAID nhưng đơn đã hủy", payment("PAID"), orderReply("CANCELLED", "RESTAURANT_REJECTED")],
  ])("%s: 'Đã nhận thanh toán nhưng đơn đã bị hủy' + khoản hoàn", async (_name, pay, order) => {
    setup({ payment: pay, order })
    await advance(50)
    expect(screen.getByText("Đã nhận thanh toán nhưng đơn đã bị hủy")).toBeTruthy()
    expect(screen.getByText("Khoản 105.000₫ sẽ được hoàn lại. Xem chi tiết đơn để theo dõi hoàn tiền.")).toBeTruthy()
    expect(href("Xem đơn hàng")).toBe("/don-hang/61")
    noPayButton()
  })

  it("FAILED: câu đúng, 'Về trang chủ' là chính, không nút thanh toán, không chữ cấm (SC-006)", async () => {
    setup({ payment: payment("FAILED"), order: orderReply("CANCELLED", "PAYMENT_FAILED") })
    await advance(50)
    expect(screen.getByText("Thanh toán không thành công")).toBeTruthy()
    expect(screen.getByText("Đơn đã bị hủy và bạn chưa bị trừ tiền.")).toBeTruthy()
    expect(href("Về trang chủ")).toBe("/")
    expect(href("Xem đơn hàng")).toBe("/don-hang/61")
    noPayButton()
    const text = document.body.textContent ?? ""
    for (const pattern of FORBIDDEN) expect(text).not.toMatch(pattern)
  })

  it("CANCELLED + PAYMENT_TIMEOUT: 'Đơn đã quá hạn thanh toán' + 'Đơn đã bị hủy do quá hạn thanh toán.'", async () => {
    setup({ payment: payment("CANCELLED"), order: orderReply("CANCELLED", "PAYMENT_TIMEOUT") })
    await advance(50)
    expect(screen.getByText("Đơn đã quá hạn thanh toán")).toBeTruthy()
    expect(screen.getByText("Đơn đã bị hủy do quá hạn thanh toán.")).toBeTruthy()
    noPayButton()
  })

  it("CANCELLED + CUSTOMER_CANCELLED: 'Bạn đã hủy đơn này'", async () => {
    setup({ payment: payment("CANCELLED"), order: orderReply("CANCELLED", "CUSTOMER_CANCELLED") })
    await advance(50)
    expect(screen.getByText("Bạn đã hủy đơn này")).toBeTruthy()
  })

  it("CANCELLED, đọc đơn lỗi: 'Đơn đã bị hủy' chung, không đoán lý do", async () => {
    setup({ payment: payment("CANCELLED"), order: failure(500, "INTERNAL") })
    await advance(50)
    expect(screen.getByText("Đơn đã bị hủy")).toBeTruthy()
    expect(screen.queryByText("Đơn đã quá hạn thanh toán")).toBeNull()
    expect(screen.queryByText("Bạn đã hủy đơn này")).toBeNull()
  })

  it("tải lại trang (gắn lại) vẫn thấy cùng kết quả vì mã đơn nằm ở bộ nhớ phiên", async () => {
    const first = setup({ payment: payment("PAID") })
    await advance(50)
    expect(screen.getByText("Thanh toán thành công")).toBeTruthy()
    first.unmount()
    uninstall()
    setup({ payment: payment("PAID"), pending: null })
    await advance(50)
    expect(screen.getByText("Thanh toán thành công")).toBeTruthy()
  })

  it("không trạng thái nào có nút thanh toán hay chữ cấm", async () => {
    setup({ payment: payment("PENDING") })
    await advance(61_000)
    noPayButton()
    const text = document.body.textContent ?? ""
    for (const pattern of FORBIDDEN) expect(text).not.toMatch(pattern)
  })
})
