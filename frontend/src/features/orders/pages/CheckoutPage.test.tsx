import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter, Route, Routes } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { CartView } from "@/features/cart/api/types"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import type { OrderDetail } from "@/features/orders/api/types"
import { CheckoutPage } from "@/features/orders/pages/CheckoutPage"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

// T039 (FR-511–FR-513, D172): chọn phương thức thanh toán và hiện PaymentStartPanel ngay cả khi giỏ đã bị xóa.

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const CART_URL = "/api/order-service/cart"
const ORDERS_URL = "/api/order-service/orders"
const LINK_URL = "/api/payment-service/payments/orders/9001/payment-link"
const FAKE_URL = "https://gateway.test.invalid/pay?token=xyz"

const cart: CartView = {
  restaurant: { id: 186, name: "Phở Bát Đá Ông Tư", acceptingOrders: true, deliveryFee: 10000 },
  items: [
    {
      lineId: "a1",
      dishId: 640,
      name: "Phở bò tái nạm",
      imageUrl: null,
      note: null,
      quantity: 2,
      unitPrice: 55000,
      lineTotal: 110000,
      available: true,
    },
  ],
  lineCount: 1,
  subtotal: 110000,
  shippingFee: 10000,
  total: 120000,
  expiresAt: null,
}
const newCart: CartView = { ...cart, subtotal: 120000, total: 130000 }

const order = { id: 9001, orderCode: "DH-0001", status: "PENDING_CONFIRMATION", paymentMethod: "VNPAY" } as unknown as OrderDetail
const created: Reply = { status: 201, data: order }
const linkIssued: Reply = {
  status: 201,
  data: { orderId: 9001, paymentStatus: "PENDING", amount: 120000, paymentUrl: FAKE_URL, expiresAt: "2026-12-16T09:40:00Z" },
}

let mock: MockAdapter
let uninstall: () => void
let go: ReturnType<typeof vi.spyOn>

function setup(orderReply: Scenario["respond"], { orderDelayMs }: { orderDelayMs?: number } = {}) {
  mock = createMockAdapter([
    { method: "GET", url: CART_URL, respond: { status: 200, data: cart } },
    { method: "POST", url: ORDERS_URL, respond: orderReply, delayMs: orderDelayMs },
    { method: "POST", url: LINK_URL, respond: linkIssued },
  ])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={["/thanh-toan"]}>
        <Routes>
          <Route path="/thanh-toan" element={<CheckoutPage />} />
          <Route path="/don-hang/:id" element={<p>TRANG CHI TIẾT ĐƠN</p>} />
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

async function fillForm(user: ReturnType<typeof userEvent.setup>) {
  await screen.findByLabelText("Họ tên người nhận")
  await user.type(screen.getByLabelText("Họ tên người nhận"), "Trần Minh Khang")
  await user.type(screen.getByLabelText("Số điện thoại"), "0901234567")
  await user.type(screen.getByLabelText("Địa chỉ (số nhà, đường)"), "12 Lê Lợi")
  await user.type(screen.getByLabelText("Phường / Xã"), "Bến Nghé")
  await user.type(screen.getByLabelText("Tỉnh / Thành phố"), "TP. Hồ Chí Minh")
}

const orderPosts = () => mock.calls.filter((call) => call.method === "POST" && call.url.endsWith("/orders"))
const linkPosts = () => mock.calls.filter((call) => call.url.includes("/api/payment-service/"))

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

describe("CheckoutPage: COD giữ nguyên (FR-513)", () => {
  it("COD: sang /don-hang/:id, thân COD, không gọi payment-service", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ status: 201, data: { ...order, paymentMethod: "COD" } })
    await fillForm(user)
    expect(screen.getByText("Bạn có thể hủy đơn khi quán chưa xác nhận")).toBeTruthy()
    await user.click(screen.getByRole("button", { name: /^Đặt hàng · / }))
    await advance(100)
    expect(screen.getByText("TRANG CHI TIẾT ĐƠN")).toBeTruthy()
    expect((orderPosts()[0]!.body as { paymentMethod: string }).paymentMethod).toBe("COD")
    expect(linkPosts()).toHaveLength(0)
    expect(go).not.toHaveBeenCalled()
  })
})

describe("CheckoutPage: VNPay (FR-511, FR-512)", () => {
  it("chọn VNPay: nút chính và câu dưới nút đổi chữ", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup(created)
    await screen.findByLabelText("Họ tên người nhận")
    await user.click(screen.getByRole("radio", { name: /Thanh toán qua VNPay/ }))
    expect(screen.getByRole("button", { name: /^Thanh toán qua VNPay · / })).toBeTruthy()
    expect(
      screen.getAllByText("Bạn sẽ được chuyển sang cổng VNPay để thanh toán. Đơn chỉ được gửi tới quán sau khi thanh toán thành công.")
        .length
    ).toBeGreaterThan(0)
    expect(screen.queryByText("Bạn có thể hủy đơn khi quán chưa xác nhận")).toBeNull()
  })

  it("VNPay: thân VNPAY, hiện PaymentStartPanel (không 'Giỏ hàng trống'), không navigate, một payment-link", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup(created)
    await fillForm(user)
    await user.click(screen.getByRole("radio", { name: /Thanh toán qua VNPay/ }))
    await user.click(screen.getByRole("button", { name: /^Thanh toán qua VNPay · / }))
    await advance(100)
    expect((orderPosts()[0]!.body as { paymentMethod: string }).paymentMethod).toBe("VNPAY")
    expect(screen.getByRole("heading", { name: "Đơn DH-0001 đã được tạo" })).toBeTruthy()
    expect(screen.queryByText(/Giỏ hàng trống/)).toBeNull()
    expect(screen.queryByText("TRANG CHI TIẾT ĐƠN")).toBeNull()
    expect(linkPosts()).toHaveLength(1)
    expect(go).toHaveBeenCalledWith(FAKE_URL)
  })

  it("bấm nhiều lần chỉ tạo một đơn và một payment-link", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup(created, { orderDelayMs: 300 })
    await fillForm(user)
    await user.click(screen.getByRole("radio", { name: /Thanh toán qua VNPay/ }))
    const button = screen.getByRole("button", { name: /^Thanh toán qua VNPay · / })
    await user.click(button)
    await user.click(button)
    await user.click(button)
    await advance(800)
    expect(orderPosts()).toHaveLength(1)
    expect(linkPosts()).toHaveLength(1)
  })

  it("server trả đơn cũ (HTTP 200, cùng khóa) vẫn hiện PaymentStartPanel", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ status: 200, data: order })
    await fillForm(user)
    await user.click(screen.getByRole("radio", { name: /Thanh toán qua VNPay/ }))
    await user.click(screen.getByRole("button", { name: /^Thanh toán qua VNPay · / }))
    await advance(100)
    expect(screen.getByRole("heading", { name: "Đơn DH-0001 đã được tạo" })).toBeTruthy()
    expect(linkPosts()).toHaveLength(1)
  })

  it("PRICE_CHANGED vẫn mở hộp thoại 009 và không gọi payment-service", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ status: 409, data: { code: "PRICE_CHANGED", message: "Giá đã thay đổi", details: { cart: newCart } } })
    await fillForm(user)
    await user.click(screen.getByRole("radio", { name: /Thanh toán qua VNPay/ }))
    await user.click(screen.getByRole("button", { name: /^Thanh toán qua VNPay · / }))
    await advance(100)
    expect(screen.getByText("Giá đã thay đổi")).toBeTruthy()
    expect(linkPosts()).toHaveLength(0)
    expect(screen.queryByRole("heading", { name: /đã được tạo/ })).toBeNull()
  })
})
