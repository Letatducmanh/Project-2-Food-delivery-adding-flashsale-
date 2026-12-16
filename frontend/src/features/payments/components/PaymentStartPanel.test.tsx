import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { StrictMode } from "react"
import { MemoryRouter } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { PaymentStartPanel } from "@/features/payments/components/PaymentStartPanel"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

// T038 (FR-503, FR-504, D172): bảng khởi động thanh toán sau khi đặt đơn VNPAY. Liên kết là liên kết GIẢ.

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const LINK_URL = "/api/payment-service/payments/orders/61/payment-link"
const FAKE_URL = "https://gateway.test.invalid/pay?token=abc"

let mock: MockAdapter
let uninstall: () => void
let client: QueryClient
let go: ReturnType<typeof vi.spyOn>

const issued = (): Reply => ({
  status: 201,
  data: { orderId: 61, paymentStatus: "PENDING", amount: 105000, paymentUrl: FAKE_URL, expiresAt: "2026-12-16T09:40:00Z" },
})
const preparing = (): Reply => ({ status: 200, data: { orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds: 2 } })
const failure = (status: number, code: string): Reply => ({ status, data: { code, message: "x" } })

function setup(respond: Scenario["respond"], { strict = false, cachedCode = true }: { strict?: boolean; cachedCode?: boolean } = {}) {
  mock = createMockAdapter([{ method: "POST", url: LINK_URL, respond }])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  if (cachedCode) client.setQueryData(["order", USER_ID, 61], { id: 61, orderCode: "DH-0061" })
  const tree = (
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <PaymentStartPanel orderId={61} />
      </MemoryRouter>
    </QueryClientProvider>
  )
  return render(strict ? <StrictMode>{tree}</StrictMode> : tree)
}

const posts = () => mock.count("POST", LINK_URL)

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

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

describe("PaymentStartPanel: tự khởi động (FR-503)", () => {
  it("dưới StrictMode chỉ gửi đúng một POST payment-link", async () => {
    setup(issued(), { strict: true })
    await advance(50)
    expect(posts()).toBe(1)
    expect(go).toHaveBeenCalledTimes(1)
    expect(go).toHaveBeenCalledWith(FAKE_URL)
  })

  it("hiện tiêu đề kèm mã đơn lấy từ bộ nhớ đệm, không gọi GET /orders", async () => {
    setup(issued())
    await advance(50)
    expect(screen.getByRole("heading", { name: "Đơn DH-0061 đã được tạo" })).toBeTruthy()
    expect(mock.calls.some((call) => call.method === "GET" && call.url.includes("/orders"))).toBe(false)
  })

  it("bộ nhớ đệm trống: tiêu đề 'Đơn đã được tạo' không kèm mã, vẫn không gọi GET /orders", async () => {
    setup(issued(), { cachedCode: false })
    await advance(50)
    expect(screen.getByRole("heading", { name: "Đơn đã được tạo" })).toBeTruthy()
    expect(mock.calls.some((call) => call.method === "GET")).toBe(false)
  })
})

describe("PaymentStartPanel: các pha", () => {
  it("creating: 'Đang chuẩn bị liên kết thanh toán'", async () => {
    mock = createMockAdapter([{ method: "POST", url: LINK_URL, respond: issued(), delayMs: 500 }])
    http.defaults.adapter = mock.adapter
    uninstall = installAuthInterceptors({ getAccessToken })
    client = new QueryClient()
    render(
      <QueryClientProvider client={client}>
        <MemoryRouter>
          <PaymentStartPanel orderId={61} />
        </MemoryRouter>
      </QueryClientProvider>
    )
    await advance(10)
    expect(screen.getByText("Đang chuẩn bị liên kết thanh toán")).toBeTruthy()
    await advance(600)
  })

  it("preparing: vẫn 'Đang chuẩn bị liên kết thanh toán'", async () => {
    setup((_req, nth) => (nth === 1 ? preparing() : issued()))
    await advance(50)
    expect(screen.getByText("Đang chuẩn bị liên kết thanh toán")).toBeTruthy()
    await advance(2100)
    expect(posts()).toBe(2)
  })

  it("redirecting: 'Đang chuyển sang cổng thanh toán'", async () => {
    setup(issued())
    await advance(50)
    expect(screen.getByText("Đang chuyển sang cổng thanh toán")).toBeTruthy()
  })

  it("failed không thử lại được (409 PAYMENT_NOT_PENDING): có câu lỗi và liên kết đơn, không có nút Thử lại", async () => {
    setup(failure(409, "PAYMENT_NOT_PENDING"))
    await advance(50)
    expect(screen.getByText(/không còn chờ thanh toán/)).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
    expect(screen.getByRole("link", { name: "Xem đơn của tôi" }).getAttribute("href")).toBe("/don-hang/61")
  })

  it("failed thử lại được (503): 'Thử lại' chỉ gọi lại payment-link, không đặt đơn mới", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup((_req, nth) => (nth === 1 ? failure(503, "PAYMENT_NOT_CONFIGURED") : issued()))
    await advance(50)
    expect(screen.getByText(/Cổng thanh toán đang bảo trì/)).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Thử lại" }))
    await advance(50)
    expect(posts()).toBe(2)
    expect(mock.calls.every((call) => call.url.endsWith("/payment-link"))).toBe(true)
    expect(go).toHaveBeenCalledWith(FAKE_URL)
  })

  it("timedOut: câu cố định, nút Thử lại và liên kết đơn", async () => {
    setup(() => ({ status: 200, data: { orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds: 5 } }))
    await advance(16000)
    expect(
      screen.getByText("Đơn đã được tạo nhưng chưa lấy được liên kết thanh toán. Bấm Thử lại sau vài giây.")
    ).toBeTruthy()
    expect(screen.getByRole("button", { name: "Thử lại" })).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem đơn của tôi" }).getAttribute("href")).toBe("/don-hang/61")
  })
})

describe("PaymentStartPanel: chữ (SC-006)", () => {
  it.each([
    ["409 PAYMENT_NOT_PENDING", () => failure(409, "PAYMENT_NOT_PENDING")],
    ["503", () => failure(503, "PAYMENT_NOT_CONFIGURED")],
    ["mạng", () => ({ networkError: true }) as Reply],
  ])("không chữ nào chứa 'giỏ hàng', 'đặt lại', 'mua lại' (%s)", async (_name, reply) => {
    setup(reply())
    await advance(50)
    const text = document.body.textContent ?? ""
    expect(text).not.toMatch(/giỏ hàng/i)
    expect(text).not.toMatch(/đặt lại/i)
    expect(text).not.toMatch(/mua lại/i)
  })
})
