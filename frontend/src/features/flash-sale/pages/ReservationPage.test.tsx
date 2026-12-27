import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter, Route, Routes } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import type { Reservation } from "@/features/flash-sale/api/types"
import { ReservationPage } from "@/features/flash-sale/pages/ReservationPage"
import { response } from "@/features/flash-sale/testData"
import type { OrderDetail } from "@/features/orders/api/types"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply } from "@/test/mockAdapter"

const ID = "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33"
const RESERVATION = `/api/flashsale-service/reservations/${ID}`
const ORDER = "/api/order-service/orders/61"
const PAY = "/api/payment-service/payments/orders/61"
const customer = { id: 324, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const held = { itemId: 31, dishName: "Cơm niêu cá kho tộ", restaurantName: "Cơm Niêu Hương Sen", imageUrl: null, quantity: 2, unitPrice: 45000 }
const originalAdapter = http.defaults.adapter

const ok = (data: unknown): Reply => ({ status: 200, data })
const reservation = (status: Reservation["status"], over: Partial<Reservation> = {}): Reply =>
  ok({ reservationId: ID, status, expiresAt: "2026-12-27T05:40:25Z", orderId: status === "RESERVED" ? null : 61, releaseReason: null, ...over })
const order = (status: OrderDetail["status"], over: Partial<OrderDetail> = {}): Reply =>
  ok({
    id: 61,
    orderCode: "DH2612270015",
    status,
    paymentMethod: "VNPAY",
    paymentStatus: "UNPAID",
    restaurant: { id: 144, name: "Cơm Niêu Hương Sen" },
    items: [{ dishId: 901, name: "Cơm niêu cá kho tộ", imageUrl: null, unitPrice: 45000, quantity: 2, note: null, lineTotal: 90000 }],
    subtotal: 90000,
    shippingFee: 15000,
    discountAmount: 0,
    totalAmount: 105000,
    cancelReason: null,
    ...over,
  })
const payment = (paymentStatus: string, remaining: number | null = null): Reply =>
  ok({ orderId: 61, orderCode: "DH2612270015", method: "VNPAY", amount: 105000, paymentStatus, paymentDeadline: null, paymentRemainingSeconds: remaining, paidAt: null, refundedAt: null, latestTransaction: null, refund: null })

type Source = Reply | ((nth: number) => Reply)
const pick = (value: Source) => (typeof value === "function" ? (_r: unknown, nth: number) => value(nth) : value)

let mock: MockAdapter
let uninstall: () => void
let client: QueryClient
let go: ReturnType<typeof vi.spyOn>

function setup({
  lookup,
  orderReply = order("PENDING_PAYMENT"),
  pay = payment("PENDING", 278),
  sessions = ok(response([])),
  state = held,
  id = ID,
}: { lookup: Source; orderReply?: Source; pay?: Source; sessions?: Source; state?: unknown; id?: string }) {
  mock = createMockAdapter([
    { method: "GET", url: "/api/flashsale-service/sessions", respond: pick(sessions) },
    { method: "GET", url: RESERVATION, respond: pick(lookup) },
    { method: "GET", url: ORDER, respond: pick(orderReply) },
    { method: "GET", url: PAY, respond: pick(pay) },
    {
      method: "POST",
      url: `${PAY}/payment-link`,
      respond: { status: 201, data: { orderId: 61, paymentStatus: "PENDING", amount: 105000, paymentUrl: "https://gateway.test.invalid/x", expiresAt: "2026-12-27T05:40:25Z" } },
    },
  ])
  http.defaults.adapter = mock.adapter
  client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[{ pathname: `/flash-sale/giu-suat/${id}`, state }]}>
        <Routes>
          <Route path="/flash-sale/giu-suat/:reservationId" element={<ReservationPage />} />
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

const heading = (text: string) => screen.findByRole("heading", { name: text })
const lookups = () => mock.count("GET", RESERVATION)
const links = () => mock.count("POST", `${PAY}/payment-link`)
const PAY_BUTTON = "Thanh toán qua VNPay · 105.000₫"

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  resetSessionStoreForTests()
  uninstall = installAuthInterceptors({ getAccessToken })
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
  sessionStorage.clear()
  go = vi.spyOn(gatewayNavigator, "go").mockImplementation(() => {})
})

afterEach(() => {
  uninstall()
  http.defaults.adapter = originalAdapter
  resetSessionStoreForTests()
  sessionStorage.clear()
  vi.restoreAllMocks()
  vi.useRealTimers()
})

describe("trang giữ suất: tạo đơn", () => {
  it("RESERVED: ba bước, đồng hồ theo giờ máy chủ, khối món, không nút", async () => {
    setup({ lookup: reservation("RESERVED") })
    await heading("Đã giữ suất cho bạn")
    expect(screen.getAllByRole("listitem").map((li) => li.textContent)).toEqual(["Giữ suất (đã xong)", "Tạo đơn", "3Thanh toán"])
    expect(screen.getByRole("timer").textContent).toBe("Suất được giữ trong05:00")
    expect(screen.getByText("Cơm niêu cá kho tộ")).toBeTruthy()
    expect(screen.getByText("2 suất")).toBeTruthy()
    expect(screen.getByText("Trang tự cập nhật. Bạn không cần bấm mua lại.")).toBeTruthy()
    expect(screen.queryByRole("button")).toBeNull()
    expect(screen.queryByText(/lâu hơn thường lệ/)).toBeNull()
  })

  it("hỏi 1,5 giây; quá 20 giây thì báo lâu và giãn 5 giây", async () => {
    setup({ lookup: reservation("RESERVED") })
    await heading("Đã giữ suất cho bạn")
    const before = lookups()
    await advance(6000)
    expect(lookups() - before).toBe(4)
    await advance(15_000)
    expect(screen.getByText("Tạo đơn lâu hơn thường lệ. Suất vẫn đang được giữ cho bạn.")).toBeTruthy()
    const slow = lookups()
    await advance(10_000)
    expect(lookups() - slow).toBeLessThanOrEqual(3)
    expect(lookups() - slow).toBeGreaterThanOrEqual(1)
  })

  it("không có state: ẩn khối món, trang vẫn chạy", async () => {
    setup({ lookup: reservation("RESERVED"), state: null })
    await heading("Đã giữ suất cho bạn")
    expect(screen.queryByText("Cơm niêu cá kho tộ")).toBeNull()
  })

  it("giờ máy chủ chỉ tải một lần", async () => {
    setup({ lookup: reservation("RESERVED") })
    await heading("Đã giữ suất cho bạn")
    await advance(20_000)
    expect(mock.count("GET", "/sessions")).toBe(1)
  })

  it("RESERVED hết giờ: báo đang trả lại, vẫn hỏi tiếp", async () => {
    setup({ lookup: reservation("RESERVED", { expiresAt: "2026-12-27T05:35:27Z" }) })
    await heading("Đã giữ suất cho bạn")
    await advance(2500)
    expect(screen.getByRole("heading", { name: "Đã hết thời gian giữ suất" })).toBeTruthy()
    expect(screen.getByText("Đang trả lại suất…")).toBeTruthy()
    const before = lookups()
    await advance(3000)
    expect(lookups()).toBeGreaterThan(before)
  })

  it("hỏi lại bị lỗi: giữ màn hình cũ và hỏi tiếp", async () => {
    setup({ lookup: (nth) => (nth === 2 ? { networkError: true } : nth === 1 ? reservation("RESERVED") : reservation("ORDERED")) })
    await heading("Đã giữ suất cho bạn")
    await advance(1600)
    expect(screen.getByRole("heading", { name: "Đã giữ suất cho bạn" })).toBeTruthy()
    await advance(1600)
    expect(await heading("Đơn đã sẵn sàng")).toBeTruthy()
  })
})

describe("trang giữ suất: có đơn", () => {
  it("chờ trả tiền: đơn, các số tiền của máy chủ, nút thanh toán; chưa bấm thì không lấy liên kết", async () => {
    setup({ lookup: (nth) => (nth === 1 ? reservation("RESERVED") : reservation("ORDERED")) })
    const invalidate = vi.spyOn(client, "invalidateQueries")
    await heading("Đã giữ suất cho bạn")
    await advance(1600)
    await heading("Đơn đã sẵn sàng")
    const button = await screen.findByRole("button", { name: PAY_BUTTON })
    expect(screen.getByText("Đơn DH2612270015")).toBeTruthy()
    expect(screen.getByText("Chờ thanh toán")).toBeTruthy()
    expect(screen.getAllByText("90.000₫")).toHaveLength(2)
    expect(screen.getByText("15.000₫")).toBeTruthy()
    expect(screen.getByText(/^Còn 04:3\d để thanh toán$/)).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem chi tiết đơn" }).getAttribute("href")).toBe("/don-hang/61")
    expect(invalidate).toHaveBeenCalledTimes(1)
    expect(invalidate).toHaveBeenCalledWith({ queryKey: ["orders", 324] })
    await advance(12_000)
    expect(links()).toBe(0)
    expect(invalidate).toHaveBeenCalledTimes(1)
    await userEvent.setup({ advanceTimers: vi.advanceTimersByTime }).click(button)
    expect(links()).toBe(1)
    expect(go).toHaveBeenCalledTimes(1)
  })

  it("PREPARING: đang tải hạn, chưa cho bấm", async () => {
    setup({ lookup: reservation("ORDERED"), pay: ok({ orderId: 61, paymentStatus: "PREPARING", retryAfterSeconds: 1 }) })
    await heading("Đơn đã sẵn sàng")
    expect(await screen.findByText("Đang tải hạn thanh toán…")).toBeTruthy()
    expect((screen.getByRole("button", { name: PAY_BUTTON }) as HTMLButtonElement).disabled).toBe(true)
  })

  it("hết giờ thanh toán khi đang xem: ẩn nút, vẫn hỏi, rồi hiện suất đã được trả lại", async () => {
    let released = false
    setup({
      lookup: () => (released ? reservation("RELEASED", { releaseReason: "PAYMENT_TIMEOUT" }) : reservation("ORDERED")),
      pay: (nth) => payment("PENDING", nth === 1 ? 3 : 0),
    })
    await screen.findByRole("button", { name: PAY_BUTTON })
    await advance(3500)
    expect(screen.getByRole("heading", { name: "Đã hết thời gian giữ suất" })).toBeTruthy()
    expect(screen.queryByRole("button", { name: /Thanh toán/ })).toBeNull()
    released = true
    await advance(5100)
    expect(screen.getByRole("heading", { name: "Suất đã được trả lại" })).toBeTruthy()
  })

  it("đơn lỗi: Thử lại và liên kết xem đơn", async () => {
    setup({ lookup: reservation("ORDERED"), orderReply: (nth) => (nth === 1 ? { status: 503, data: {} } : order("PENDING_PAYMENT")) })
    const retry = await screen.findByRole("button", { name: "Thử lại" })
    expect(screen.getByRole("link", { name: "Xem đơn" }).getAttribute("href")).toBe("/don-hang/61")
    await userEvent.setup({ advanceTimers: vi.advanceTimersByTime }).click(retry)
    await heading("Đơn đã sẵn sàng")
  })

  it.each<[string, Parameters<typeof setup>[0], string, string | null]>([
    ["đơn đã trả", { lookup: reservation("ORDERED"), orderReply: order("PENDING_CONFIRMATION", { paymentStatus: "PAID" }), pay: payment("PAID") }, "Đơn đã được thanh toán", "Xem đơn"],
    ["COMPLETED", { lookup: reservation("COMPLETED"), orderReply: order("COMPLETED", { paymentStatus: "PAID" }), pay: payment("PAID") }, "Đơn đã được thanh toán", "Xem đơn"],
    ["RELEASED PAYMENT_TIMEOUT", { lookup: reservation("RELEASED", { releaseReason: "PAYMENT_TIMEOUT" }), orderReply: order("CANCELLED"), pay: payment("CANCELLED") }, "Suất đã được trả lại", "Về Flash Sale"],
    ["RELEASED ORDER_CANCELLED", { lookup: reservation("RELEASED", { releaseReason: "ORDER_CANCELLED" }), orderReply: order("CANCELLED"), pay: payment("CANCELLED") }, "Suất đã được trả lại", "Xem đơn"],
    ["RELEASED ORDER_NOT_CREATED", { lookup: reservation("RELEASED", { releaseReason: "ORDER_NOT_CREATED", orderId: null }) }, "Chưa tạo được đơn", "Về Flash Sale"],
  ])("%s: đúng câu, ngừng hỏi lại", async (_name, options, title, link) => {
    setup(options)
    await heading(title)
    if (link) expect(screen.getByRole("link", { name: link })).toBeTruthy()
    await advance(1000)
    const before = lookups()
    await advance(20_000)
    expect(lookups()).toBe(before)
    expect(links()).toBe(0)
  })

  it("đơn đã hủy mà suất chưa trả xong: báo đang trả lại, vẫn hỏi", async () => {
    setup({ lookup: reservation("ORDERED"), orderReply: order("CANCELLED"), pay: payment("CANCELLED") })
    await heading("Đơn đã hủy")
    expect(screen.getByText("Đang trả lại suất…")).toBeTruthy()
    const before = lookups()
    await advance(5100)
    expect(lookups()).toBeGreaterThan(before)
  })

  it("đã trả tiền, đang mở trang thì đơn tự hủy: hỏi lượt giữ lại, hiện suất đã trả lại, không nói chưa bị trừ tiền", async () => {
    let cancelled = false
    setup({
      lookup: () => (cancelled ? reservation("RELEASED", { releaseReason: "ORDER_CANCELLED" }) : reservation("ORDERED")),
      orderReply: () => (cancelled ? order("CANCELLED", { paymentStatus: "PAID" }) : order("PENDING_CONFIRMATION", { paymentStatus: "PAID" })),
      pay: payment("PAID"),
    })
    await heading("Đơn đã được thanh toán")
    cancelled = true
    await advance(5100)
    await advance(5100)
    expect(screen.getByRole("heading", { name: "Suất đã được trả lại" })).toBeTruthy()
    expect(screen.queryByText(/chưa bị trừ tiền/)).toBeNull()
    expect(screen.getByRole("link", { name: "Xem đơn" })).toBeTruthy()
  })

  it("RELEASED: nói lý do và nhắc mua lại; ORDER_NOT_CREATED nói chưa bị trừ tiền, không gọi đơn", async () => {
    setup({ lookup: reservation("RELEASED", { releaseReason: "ORDER_NOT_CREATED", orderId: null }) })
    await heading("Chưa tạo được đơn")
    expect(screen.getByText(/Bạn chưa bị trừ tiền\./)).toBeTruthy()
    expect(screen.getByText("Nếu phiên còn mở và còn suất, bạn có thể mua lại.")).toBeTruthy()
    expect(mock.count("GET", ORDER)).toBe(0)
  })
})

describe("trang giữ suất: không tìm thấy và lỗi tải", () => {
  it("404: không tìm thấy, ngừng hỏi", async () => {
    setup({ lookup: { status: 404, data: { code: "NOT_FOUND" } } })
    await heading("Không tìm thấy lượt giữ này")
    await advance(10_000)
    expect(lookups()).toBe(1)
  })

  it("mã sai dạng: không gọi API", async () => {
    setup({ lookup: reservation("RESERVED"), id: "abc" })
    await heading("Không tìm thấy lượt giữ này")
    expect(mock.calls).toHaveLength(0)
  })

  it("lần đầu lỗi: báo lỗi, có Thử lại, tự hỏi lại", async () => {
    setup({ lookup: (nth) => (nth === 1 ? { status: 503, data: {} } : reservation("RESERVED")) })
    await screen.findByRole("button", { name: "Thử lại" })
    await advance(5100)
    await heading("Đã giữ suất cho bạn")
  })
})
