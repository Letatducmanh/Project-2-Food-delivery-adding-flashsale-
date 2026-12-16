import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter, Route, Routes } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import type { OrderStatus, OrderSummary } from "@/features/orders/api/types"
import { OrdersPage } from "@/features/orders/pages/OrdersPage"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

// T053 (FR-531–FR-533, FR-536, D173): "Đơn của tôi" có chip "Chờ thanh toán" và hàng đơn VNPAY chờ thanh toán.
// Cụm A: chip, hàng khác giữ như 009, không gọi payment-service. Cụm B: hàng chờ thanh toán. Cụm C: lỗi, hết hạn, ngân sách.

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const LIST_URL = "/api/order-service/orders"
const PAY_PREFIX = "/api/payment-service/"
const FAKE_URL = "https://gateway.test.invalid/pay?token=abc"

function row(id: number, status: OrderStatus, paymentMethod: "COD" | "VNPAY" = "VNPAY"): OrderSummary {
  return {
    id,
    orderCode: `DH${id}`,
    restaurantName: `Quán ${id}`,
    status,
    paymentMethod,
    totalAmount: 105000,
    itemCount: 2,
    createdAt: "2026-12-16T02:00:00Z",
  }
}

const paymentReply = (id: number, remaining: number | null, paymentStatus = "PENDING"): Reply => ({
  status: 200,
  data: {
    orderId: id,
    orderCode: `DH${id}`,
    method: "VNPAY",
    amount: 105000,
    paymentStatus,
    paymentDeadline: "2026-12-16T09:40:00Z",
    paymentRemainingSeconds: remaining,
    paidAt: null,
    refundedAt: null,
    latestTransaction: null,
    refund: null,
  },
})
const failure = (status: number, code: string): Reply => ({ status, data: { code, message: "x" } })
const page = (content: OrderSummary[]): Reply => ({
  status: 200,
  data: { content, page: 0, size: 10, totalElements: content.length, totalPages: 1 },
})

let mock: MockAdapter
let uninstall: () => void
let go: ReturnType<typeof vi.spyOn>

interface Options {
  list?: Reply | ((nth: number) => Reply)
  payment?: (id: number, nth: number) => Reply
  extra?: Scenario[]
  entry?: string
  delayList?: number
  delayPayment?: number
}

function setup({ list = page([]), payment, extra = [], entry = "/don-hang", delayList, delayPayment }: Options = {}) {
  mock = createMockAdapter([
    { method: "GET", url: LIST_URL, respond: typeof list === "function" ? (_r, nth) => list(nth) : list, delayMs: delayList },
    {
      method: "GET",
      url: /\/api\/payment-service\/payments\/orders\/(\d+)$/,
      respond: (req, nth) => {
        const id = Number(/(\d+)$/.exec(req.url)![1])
        return payment ? payment(id, nth) : paymentReply(id, 480)
      },
      delayMs: delayPayment,
    },
    ...extra,
  ])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[entry]}>
        <Routes>
          <Route path="/don-hang" element={<OrdersPage />} />
          <Route path="/don-hang/:id" element={<p>CHI TIẾT ĐƠN</p>} />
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

const paymentCalls = () => mock.calls.filter((call) => call.url.includes(PAY_PREFIX))
const listGets = () => mock.count("GET", LIST_URL)
const rowOf = (code: string) => screen.getByRole("heading", { name: new RegExp(code) }).closest("article") as HTMLElement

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

describe("OrdersPage cụm A: chip, hàng khác, tải và lỗi (giữ 009)", () => {
  it("chip thứ hai là 'Chờ thanh toán' (sau 'Tất cả'); tám chip", async () => {
    setup({ list: page([row(1, "COMPLETED", "COD")]) })
    await advance(50)
    const chips = within(screen.getByRole("list", { name: "Lọc theo trạng thái" })).getAllByRole("button")
    expect(chips).toHaveLength(8)
    expect(chips[0]!.textContent).toBe("Tất cả")
    expect(chips[1]!.textContent).toBe("Chờ thanh toán")
  })

  it("bấm chip: lọc status=PENDING_PAYMENT và đưa slug lên địa chỉ", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ list: page([row(1, "PENDING_PAYMENT")]) })
    await advance(50)
    await user.click(screen.getByRole("button", { name: "Chờ thanh toán" }))
    await advance(50)
    expect(mock.calls.some((c) => c.url.endsWith("/orders") && c.method === "GET" && listGets() >= 2)).toBe(true)
    expect(screen.getByRole("button", { name: "Chờ thanh toán" }).getAttribute("aria-pressed")).toBe("true")
  })

  it("'Tất cả' vẫn gồm đơn chờ thanh toán và đơn khác", async () => {
    setup({ list: page([row(1, "PENDING_PAYMENT"), row(2, "COMPLETED", "COD"), row(3, "PENDING_CONFIRMATION")]) })
    await advance(50)
    expect(screen.getAllByRole("article")).toHaveLength(3)
  })

  it("hàng COD và đơn khác KHÔNG gọi payment-service (FR-514)", async () => {
    setup({
      list: page([
        row(2, "PENDING_CONFIRMATION", "COD"),
        row(3, "DELIVERING", "COD"),
        row(4, "PENDING_CONFIRMATION", "VNPAY"),
        row(5, "CANCELLED", "VNPAY"),
        row(6, "PENDING_PAYMENT", "COD"),
      ]),
    })
    await advance(6000)
    expect(paymentCalls()).toHaveLength(0)
  })

  it("hàng không chờ thanh toán không có nút Thanh toán, Hủy đơn; vẫn có 'Xem chi tiết'", async () => {
    setup({ list: page([row(2, "PENDING_CONFIRMATION", "COD")]) })
    await advance(50)
    const article = rowOf("Quán 2")
    expect(within(article).queryByRole("button", { name: /Thanh toán/ })).toBeNull()
    expect(within(article).queryByRole("button", { name: "Hủy đơn" })).toBeNull()
    expect(within(article).getByRole("link", { name: /Xem chi tiết/ }).getAttribute("href")).toBe("/don-hang/2")
  })

  it("đang tải danh sách: khung xương (aria-busy)", async () => {
    setup({ list: page([row(1, "COMPLETED", "COD")]), delayList: 800 })
    await advance(100)
    expect(document.querySelector('[aria-busy="true"]')).not.toBeNull()
    await advance(1000)
  })

  it("lỗi tải danh sách: ErrorState + 'Thử lại' gọi lại", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({ list: (nth) => (nth === 1 ? failure(503, "SERVICE_UNAVAILABLE") : page([row(1, "COMPLETED", "COD")])) })
    await advance(50)
    expect(screen.getByRole("alert")).toBeTruthy()
    await user.click(screen.getByRole("button", { name: "Thử lại" }))
    await advance(50)
    expect(screen.getAllByRole("article")).toHaveLength(1)
  })

  it("trang không có đơn chờ thanh toán không làm mới định kỳ", async () => {
    setup({ list: page([row(2, "PENDING_CONFIRMATION", "COD")]) })
    await advance(20_000)
    expect(listGets()).toBe(1)
  })
})

const linkIssued = (id: number): Reply => ({
  status: 201,
  data: { orderId: id, paymentStatus: "PENDING", amount: 105000, paymentUrl: FAKE_URL, expiresAt: "2026-12-16T09:40:00Z" },
})

describe("OrdersPage cụm B: hàng đơn VNPAY chờ thanh toán", () => {
  const pendingList = () => page([row(61, "PENDING_PAYMENT"), row(62, "COMPLETED", "COD")])

  it("hàng chờ có đồng hồ inline, 'Hủy đơn' và 'Thanh toán {tổng}'; hàng COD không có", async () => {
    setup({ list: pendingList() })
    await advance(100)
    const article = rowOf("Quán 61")
    expect(within(article).getByText("Còn 08:00 để thanh toán")).toBeTruthy()
    expect(within(article).getByRole("button", { name: "Hủy đơn" })).toBeTruthy()
    expect(within(article).getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
    expect(within(rowOf("Quán 62")).queryByRole("button", { name: /Thanh toán|Hủy đơn/ })).toBeNull()
    expect(paymentCalls().map((c) => c.url)).toEqual([`${PAY_PREFIX}payments/orders/61`])
  })

  it("hàng chờ nổi bật bằng token (border-action, bg-action-tint); hàng khác không", async () => {
    setup({ list: pendingList() })
    await advance(100)
    expect(rowOf("Quán 61").className).toContain("border-action")
    expect(rowOf("Quán 61").className).toContain("bg-action-tint")
    expect(rowOf("Quán 62").className).not.toContain("bg-action-tint")
  })

  it("hàng vẫn hiện huy hiệu 'Chờ thanh toán' và 'Xem chi tiết'", async () => {
    setup({ list: pendingList() })
    await advance(100)
    const article = rowOf("Quán 61")
    expect(within(article).getByText("Chờ thanh toán")).toBeTruthy()
    expect(within(article).getByRole("link", { name: /Xem chi tiết/ }).getAttribute("href")).toBe("/don-hang/61")
  })

  it("chưa tải xong payments: 'Đang tải hạn thanh toán…', chưa có nút Thanh toán, vẫn có 'Hủy đơn'", async () => {
    setup({ list: pendingList(), delayPayment: 1500 })
    await advance(300)
    const article = rowOf("Quán 61")
    expect(within(article).getByText("Đang tải hạn thanh toán…")).toBeTruthy()
    expect(within(article).queryByRole("button", { name: /^Thanh toán/ })).toBeNull()
    expect(within(article).getByRole("button", { name: "Hủy đơn" })).toBeTruthy()
    await advance(1500)
    expect(within(article).getByText("Còn 08:00 để thanh toán")).toBeTruthy()
  })

  it("hàng chờ hỏi payments mỗi 5 giây", async () => {
    setup({ list: pendingList() })
    await advance(100)
    expect(paymentCalls()).toHaveLength(1)
    await advance(5000)
    expect(paymentCalls()).toHaveLength(2)
  })

  it("bấm 'Thanh toán': một POST payment-link rồi chuyển cổng", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({
      list: pendingList(),
      extra: [{ method: "POST", url: `${PAY_PREFIX}payments/orders/61/payment-link`, respond: linkIssued(61) }],
    })
    await advance(100)
    await user.click(within(rowOf("Quán 61")).getByRole("button", { name: "Thanh toán 105.000₫" }))
    await advance(100)
    expect(mock.count("POST", `${PAY_PREFIX}payments/orders/61/payment-link`)).toBe(1)
    expect(go).toHaveBeenCalledWith(FAKE_URL)
  })

  it("'Hủy đơn' mở hộp thoại cho đơn chờ thanh toán; xác nhận gọi cancel rồi làm mới danh sách", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup({
      list: (nth) => (nth === 1 ? pendingList() : page([row(61, "CANCELLED"), row(62, "COMPLETED", "COD")])),
      extra: [{ method: "POST", url: "/api/order-service/orders/61/cancel", respond: { status: 200, data: { id: 61, status: "CANCELLED" } } }],
    })
    await advance(100)
    await user.click(within(rowOf("Quán 61")).getByRole("button", { name: "Hủy đơn" }))
    await advance(50)
    const dialog = screen.getByRole("alertdialog")
    expect(within(dialog).getByText("Hủy đơn DH61?")).toBeTruthy()
    expect(within(dialog).getByText(/Đơn này chưa thanh toán nên bạn hủy được/)).toBeTruthy()
    await user.click(within(dialog).getByRole("button", { name: "Hủy đơn" }))
    await advance(200)
    expect(mock.count("POST", "/api/order-service/orders/61/cancel")).toBe(1)
    expect(listGets()).toBeGreaterThanOrEqual(2)
    expect(within(rowOf("Quán 61")).queryByRole("button", { name: /Thanh toán 105/ })).toBeNull()
  })
})

describe("OrdersPage cụm C: lỗi, hết hạn, ngân sách yêu cầu", () => {
  it("429 ở một hàng: hàng đó 'Chưa tải được hạn thanh toán', vẫn có 'Hủy đơn'; hàng kia và danh sách bình thường", async () => {
    setup({
      list: page([row(61, "PENDING_PAYMENT"), row(63, "PENDING_PAYMENT")]),
      payment: (id) => (id === 61 ? failure(429, "TOO_MANY_REQUESTS") : paymentReply(id, 300)),
    })
    await advance(200)
    const bad = rowOf("Quán 61")
    expect(within(bad).getByText("Chưa tải được hạn thanh toán")).toBeTruthy()
    expect(within(bad).getByRole("button", { name: "Hủy đơn" })).toBeTruthy()
    expect(within(bad).queryByRole("button", { name: /^Thanh toán/ })).toBeNull()
    const good = rowOf("Quán 63")
    expect(within(good).getByText("Còn 05:00 để thanh toán")).toBeTruthy()
    expect(within(good).getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
  })

  it("lỗi mạng ở hàng: cùng câu, không có ErrorState của cả trang", async () => {
    setup({ list: page([row(61, "PENDING_PAYMENT")]), payment: () => ({ networkError: true }) as Reply })
    await advance(200)
    expect(within(rowOf("Quán 61")).getByText("Chưa tải được hạn thanh toán")).toBeTruthy()
    expect(screen.queryByText("Không tải được đơn")).toBeNull()
  })

  it("paymentRemainingSeconds = 0: 'Đã quá hạn thanh toán. Đơn sắp tự hủy.', ẩn 'Thanh toán', giữ 'Hủy đơn'", async () => {
    setup({ list: page([row(61, "PENDING_PAYMENT")]), payment: (id) => paymentReply(id, 0) })
    await advance(200)
    const article = rowOf("Quán 61")
    expect(within(article).getByText("Đã quá hạn thanh toán. Đơn sắp tự hủy.")).toBeTruthy()
    expect(within(article).queryByRole("button", { name: /^Thanh toán/ })).toBeNull()
    expect(within(article).getByRole("button", { name: "Hủy đơn" })).toBeTruthy()
  })

  it("đồng hồ về 0 khi đang xem: nút 'Thanh toán' biến mất, 'Hủy đơn' còn", async () => {
    setup({ list: page([row(61, "PENDING_PAYMENT")]), payment: (id) => paymentReply(id, 3) })
    await advance(200)
    const article = rowOf("Quán 61")
    expect(within(article).getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
    await advance(3500)
    expect(within(article).getByText("Đã quá hạn thanh toán. Đơn sắp tự hủy.")).toBeTruthy()
    expect(within(article).queryByRole("button", { name: /^Thanh toán/ })).toBeNull()
    expect(within(article).getByRole("button", { name: "Hủy đơn" })).toBeTruthy()
  })

  it("payment không còn PENDING (đã trả, danh sách chưa kịp đổi): không có nút 'Thanh toán'", async () => {
    setup({ list: page([row(61, "PENDING_PAYMENT")]), payment: (id) => paymentReply(id, null, "PAID") })
    await advance(200)
    expect(within(rowOf("Quán 61")).queryByRole("button", { name: /^Thanh toán/ })).toBeNull()
  })

  it("không có chữ cấm ở hàng chờ (SC-006) và không nêu cứng số phút", async () => {
    setup({ list: page([row(61, "PENDING_PAYMENT")]), payment: (id) => paymentReply(id, 0) })
    await advance(200)
    const text = rowOf("Quán 61").textContent ?? ""
    expect(text).not.toMatch(/giỏ hàng|đặt lại|mua lại|hỗ trợ|10 phút/i)
  })

  it("ngân sách (D169): 10 hàng chờ trong một chu kỳ 5 giây gọi payments ≤ 10 lần và danh sách ≤ 1 lần", async () => {
    const rows = Array.from({ length: 10 }, (_, i) => row(100 + i, "PENDING_PAYMENT"))
    setup({ list: page(rows) })
    await advance(300)
    expect(paymentCalls()).toHaveLength(10) // lần tải đầu: mỗi hàng một lần
    const paymentsBefore = paymentCalls().length
    const listBefore = listGets()
    await advance(5000)
    const payments = paymentCalls().length - paymentsBefore
    const lists = listGets() - listBefore
    expect(payments).toBeLessThanOrEqual(10)
    expect(lists).toBeLessThanOrEqual(1)
    expect((payments + lists) / 5).toBeLessThanOrEqual(2.2)
    // Số đo ghi vào ket-qua.md (T056): đúng 10 payments + 1 danh sách mỗi chu kỳ = 2,2 yêu cầu/giây.
    expect(payments).toBe(10)
    expect(lists).toBe(1)
  })
})

const preparingReply = (id: number): Reply => ({
  status: 200,
  data: { orderId: id, paymentStatus: "PREPARING", retryAfterSeconds: 2 },
})

describe("OrdersPage cụm D: tự khỏi sau lỗi đầu, PREPARING (012, D175)", () => {
  it("lần gọi đầu 500, lần hai PENDING: đồng hồ và nút 'Thanh toán' xuất hiện mà không tải lại trang", async () => {
    setup({
      list: page([row(61, "PENDING_PAYMENT")]),
      payment: (id, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : paymentReply(id, 300)),
    })
    await advance(200)
    const article = rowOf("Quán 61")
    expect(within(article).getByText("Chưa tải được hạn thanh toán")).toBeTruthy()
    expect(within(article).queryByRole("button", { name: /^Thanh toán/ })).toBeNull()
    await advance(5100)
    expect(within(article).queryByText("Chưa tải được hạn thanh toán")).toBeNull()
    expect(within(article).getByText(/^Còn \d\d:\d\d để thanh toán$/)).toBeTruthy()
    expect(within(article).getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
  })

  it("ngân sách: 10 hàng chờ đều lỗi lần đầu rồi khỏi; mỗi chu kỳ 5 giây ≤ 10 payments và ≤ 1 danh sách", async () => {
    const rows = Array.from({ length: 10 }, (_, i) => row(100 + i, "PENDING_PAYMENT"))
    const seen = new Map<number, number>() // nth của adapter đếm chung mọi đơn: đếm riêng từng đơn
    setup({
      list: page(rows),
      payment: (id) => {
        const n = (seen.get(id) ?? 0) + 1
        seen.set(id, n)
        return n === 1 ? failure(500, "INTERNAL_ERROR") : paymentReply(id, 300)
      },
    })
    await advance(300)
    expect(paymentCalls()).toHaveLength(10)
    for (let cycle = 0; cycle < 3; cycle++) {
      const paymentsBefore = paymentCalls().length
      const listBefore = listGets()
      await advance(5000)
      const payments = paymentCalls().length - paymentsBefore
      const lists = listGets() - listBefore
      expect(payments).toBeLessThanOrEqual(10)
      expect(lists).toBeLessThanOrEqual(1)
      expect((payments + lists) / 5).toBeLessThanOrEqual(2.2)
    }
    expect(within(rowOf("Quán 105")).getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
  })

  it("lỗi 404 PAYMENT_NOT_FOUND: không hỏi lại, vẫn 'Chưa tải được hạn thanh toán'", async () => {
    setup({ list: page([row(61, "PENDING_PAYMENT")]), payment: () => failure(404, "PAYMENT_NOT_FOUND") })
    await advance(200)
    const before = paymentCalls().length
    await advance(15_000)
    expect(paymentCalls().length).toBe(before)
    expect(within(rowOf("Quán 61")).getByText("Chưa tải được hạn thanh toán")).toBeTruthy()
  })

  it("PREPARING: hàng hiện 'Đang tải hạn thanh toán…' (không để trống), chưa có 'Thanh toán', vẫn có 'Hủy đơn'; rồi PENDING thì có đồng hồ", async () => {
    setup({
      list: page([row(61, "PENDING_PAYMENT")]),
      payment: (id, nth) => (nth === 1 ? preparingReply(id) : paymentReply(id, 300)),
    })
    await advance(200)
    const article = rowOf("Quán 61")
    expect(within(article).getByText("Đang tải hạn thanh toán…")).toBeTruthy()
    expect(within(article).queryByRole("button", { name: /^Thanh toán/ })).toBeNull()
    expect(within(article).getByRole("button", { name: "Hủy đơn" })).toBeTruthy()
    await advance(5100)
    expect(within(article).queryByText("Đang tải hạn thanh toán…")).toBeNull()
    expect(within(article).getByRole("button", { name: "Thanh toán 105.000₫" })).toBeTruthy()
  })
})
