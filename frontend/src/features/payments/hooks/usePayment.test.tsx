import { focusManager, QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook, waitFor } from "@testing-library/react"
import type { ReactNode } from "react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import type { PaymentResponse, PaymentStatus, PaymentStatusView } from "@/features/payments/api/types"
import { paymentQueryKey, usePayment } from "@/features/payments/hooks/usePayment"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter } from "@/test/mockAdapter"

// D168, D169, D173, D174: truy vấn trạng thái thanh toán, chỉ GET, khóa theo userId.

const USER_ID = 324
const URL = "/api/payment-service/payments/orders/16"
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }

function view(paymentStatus: PaymentStatus): PaymentStatusView {
  return {
    orderId: 16,
    orderCode: "DH2612160016",
    method: "VNPAY",
    amount: 105000,
    paymentStatus,
    paymentDeadline: "2026-12-16T09:40:00Z",
    paymentRemainingSeconds: paymentStatus === "PENDING" ? 540 : null,
    paidAt: null,
    refundedAt: null,
    latestTransaction: null,
    refund: null,
  }
}

let mock: MockAdapter
let uninstall: () => void
let client: QueryClient

function setup(
  reply: PaymentResponse | { status: number; data?: unknown },
  options?: Parameters<typeof usePayment>[1],
  orderId: number | null = 16
) {
  const respond = "status" in reply && typeof reply.status === "number" && !("paymentStatus" in reply) ? reply : { status: 200, data: reply }
  mock = createMockAdapter([{ method: "GET", url: URL, respond: respond as { status: number; data?: unknown } }])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>
  return renderHook(() => usePayment(orderId, options), { wrapper })
}

const gets = () => mock.count("GET", URL)

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  resetSessionStoreForTests()
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
  focusManager.setFocused(true)
})

afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
  focusManager.setFocused(undefined)
  vi.useRealTimers()
})

function setupSequence(replies: Array<{ status: number; data?: unknown }>, options: Parameters<typeof usePayment>[1]) {
  mock = createMockAdapter([
    { method: "GET", url: URL, respond: (_req, nth) => replies[Math.min(nth, replies.length) - 1] },
  ])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>
  return renderHook(() => usePayment(16, options), { wrapper })
}
const fail500 = { status: 500, data: { code: "INTERNAL_ERROR", message: "x" } }

describe("usePayment (D168, D169)", () => {
  it("khóa truy vấn có userId và orderId; chỉ gọi GET", async () => {
    const { result } = setup(view("PENDING"))
    await waitFor(() => expect(result.current.data?.paymentStatus).toBe("PENDING"))
    expect(paymentQueryKey(USER_ID, 16)).toEqual(["payment", USER_ID, 16])
    expect(client.getQueryData(["payment", USER_ID, 16])).toBeDefined()
    expect(client.getQueryData(["payment", 999, 16])).toBeUndefined()
    expect(mock.calls.every((c) => c.method === "GET")).toBe(true)
  })

  it("không có pollMs: hỏi một lần, không làm mới định kỳ", async () => {
    const { result } = setup(view("PENDING"))
    await waitFor(() => expect(result.current.data).toBeDefined())
    await advance(20_000)
    expect(gets()).toBe(1)
  })

  it("PENDING với pollMs 2000: hỏi lại mỗi 2 giây", async () => {
    const { result } = setup(view("PENDING"), { pollMs: 2000 })
    await waitFor(() => expect(result.current.data).toBeDefined())
    expect(gets()).toBe(1)
    await advance(1900)
    expect(gets()).toBe(1)
    await advance(200)
    expect(gets()).toBe(2)
    await advance(2000)
    expect(gets()).toBe(3)
  })

  it("PREPARING cũng còn hỏi tiếp", async () => {
    const { result } = setup({ orderId: 16, paymentStatus: "PREPARING", retryAfterSeconds: 2 }, { pollMs: 2000 })
    await waitFor(() => expect(result.current.data).toBeDefined())
    await advance(4100)
    expect(gets()).toBeGreaterThanOrEqual(3)
  })

  it.each(["PAID", "FAILED", "CANCELLED", "REFUNDED"] as const)("trạng thái cuối %s: dừng hỏi, kể cả khi tab hiện lại", async (status) => {
    const { result } = setup(view(status), { pollMs: 2000 })
    await waitFor(() => expect(result.current.data?.paymentStatus).toBe(status))
    await advance(15_000)
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(gets()).toBe(1)
  })

  it("tab ẩn: không gửi; tab hiện lại: hỏi ngay (FR-518)", async () => {
    const { result } = setup(view("PENDING"), { pollMs: 2000 })
    await waitFor(() => expect(result.current.data).toBeDefined())
    act(() => focusManager.setFocused(false))
    await advance(12_000)
    expect(gets()).toBe(1)
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(gets()).toBe(2)
  })

  it("windowExpired: ngừng hỏi định kỳ và không hỏi khi tab hiện lại", async () => {
    const { result } = setup(view("PENDING"), { pollMs: 2000, windowExpired: true })
    await waitFor(() => expect(result.current.data).toBeDefined())
    await advance(10_000)
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(gets()).toBe(1)
  })

  it("404 PAYMENT_NOT_FOUND: không thử lại, kể cả khi retry bật", async () => {
    const { result } = setup({ status: 404, data: { code: "PAYMENT_NOT_FOUND", message: "x" } }, { retry: true })
    await waitFor(() => expect(result.current.isError).toBe(true))
    await advance(10_000)
    expect(gets()).toBe(1)
    expect(result.current.error).toMatchObject({ code: "PAYMENT_NOT_FOUND", status: 404 })
  })

  it("retry: false được tôn trọng: lỗi 500 chỉ gọi một lần", async () => {
    const { result } = setup({ status: 500, data: { code: "INTERNAL_ERROR", message: "x" } }, { retry: false })
    await waitFor(() => expect(result.current.isError).toBe(true))
    await advance(10_000)
    expect(gets()).toBe(1)
  })

  it("retry: true: lỗi 500 được thử lại", async () => {
    const { result } = setup({ status: 500, data: { code: "INTERNAL_ERROR", message: "x" } }, { retry: true })
    await waitFor(() => expect(result.current.isError).toBe(true), { timeout: 20_000 })
    expect(gets()).toBeGreaterThan(1)
  }, 30_000) // chờ thử lại thật 1 giây + 2 giây: trần mặc định 5 giây của Vitest quá sát khi máy bận

  it("lỗi 5xx có pollMs: không hỏi định kỳ khi chưa có dữ liệu", async () => {
    const { result } = setup({ status: 500, data: { code: "INTERNAL_ERROR", message: "x" } }, { pollMs: 2000 })
    await waitFor(() => expect(result.current.isError).toBe(true))
    await advance(10_000)
    expect(gets()).toBe(1)
  })

  describe("pollUntilLoaded (012, D175)", () => {

    it("lần đầu lỗi 500 rồi PENDING: hỏi lại theo pollMs và có dữ liệu mà không cần tải lại trang", async () => {
      const { result } = setupSequence([fail500, { status: 200, data: view("PENDING") }], { pollMs: 5000, pollUntilLoaded: true })
      await waitFor(() => expect(result.current.isError).toBe(true))
      expect(gets()).toBe(1)
      await advance(5100)
      await waitFor(() => expect(result.current.data?.paymentStatus).toBe("PENDING"))
      expect(gets()).toBe(2)
    })

    it("lỗi liên tục: cứ mỗi pollMs hỏi một lần, không dồn", async () => {
      setupSequence([fail500], { pollMs: 5000, pollUntilLoaded: true })
      await advance(100)
      expect(gets()).toBe(1)
      await advance(5000)
      expect(gets()).toBe(2)
      await advance(5000)
      expect(gets()).toBe(3)
    })

    it("có dữ liệu trạng thái cuối: dừng hỏi", async () => {
      const { result } = setupSequence([fail500, { status: 200, data: view("PAID") }], { pollMs: 5000, pollUntilLoaded: true })
      await waitFor(() => expect(result.current.isError).toBe(true))
      await advance(5100)
      await waitFor(() => expect(result.current.data?.paymentStatus).toBe("PAID"))
      await advance(20_000)
      expect(gets()).toBe(2)
    })

    it("không có pollMs: pollUntilLoaded không làm gì", async () => {
      setupSequence([fail500], { pollUntilLoaded: true })
      await advance(20_000)
      expect(gets()).toBe(1)
    })

    it("mặc định (false): lỗi đầu tiên thì không hỏi lại dù có pollMs", async () => {
      setupSequence([fail500, { status: 200, data: view("PENDING") }], { pollMs: 5000 })
      await advance(20_000)
      expect(gets()).toBe(1)
    })

    it("lỗi 404 PAYMENT_NOT_FOUND: không hỏi lại (không bao giờ tự khỏi)", async () => {
      setupSequence([{ status: 404, data: { code: "PAYMENT_NOT_FOUND", message: "x" } }], { pollMs: 5000, pollUntilLoaded: true })
      await advance(20_000)
      expect(gets()).toBe(1)
    })

    it("windowExpired: ngừng hỏi", async () => {
      setupSequence([fail500], { pollMs: 5000, pollUntilLoaded: true, windowExpired: true })
      await advance(20_000)
      expect(gets()).toBe(1)
    })

    it("tab ẩn: không hỏi lại khi chưa có dữ liệu", async () => {
      setupSequence([fail500], { pollMs: 5000, pollUntilLoaded: true })
      await advance(100)
      act(() => focusManager.setFocused(false))
      await advance(20_000)
      expect(gets()).toBe(1)
    })
  })

  describe("alsoPollWhile: theo dõi hoàn tiền sau khi thanh toán đã PAID (012, D176)", () => {
    const paidWithRefund = (status: "PENDING" | "SUCCESS" | "FAILED") => ({
      status: 200,
      data: { ...view("PAID"), refund: { status, reason: "CUSTOMER_CANCELLED" } },
    })
    const refundPending = (data?: PaymentResponse) =>
      data !== undefined && "refund" in data && data.refund?.status === "PENDING"

    it("PAID có lệnh hoàn PENDING: hỏi lại theo pollMs, dừng khi lệnh hoàn SUCCESS", async () => {
      const { result } = setupSequence([paidWithRefund("PENDING"), paidWithRefund("PENDING"), paidWithRefund("SUCCESS")], {
        pollMs: 5000,
        alsoPollWhile: refundPending,
      })
      await waitFor(() => expect(result.current.data).toBeDefined())
      expect(gets()).toBe(1)
      await advance(5100)
      expect(gets()).toBe(2)
      await advance(5000)
      expect(gets()).toBe(3)
      await advance(20_000)
      expect(gets()).toBe(3)
    })

    it("lệnh hoàn FAILED: dừng hỏi", async () => {
      const { result } = setupSequence([paidWithRefund("FAILED")], { pollMs: 5000, alsoPollWhile: refundPending })
      await waitFor(() => expect(result.current.data).toBeDefined())
      await advance(20_000)
      expect(gets()).toBe(1)
    })

    it("không có alsoPollWhile: PAID có lệnh hoàn PENDING không bị hỏi lại (giữ hành vi cũ)", async () => {
      const { result } = setupSequence([paidWithRefund("PENDING")], { pollMs: 5000 })
      await waitFor(() => expect(result.current.data).toBeDefined())
      await advance(20_000)
      expect(gets()).toBe(1)
    })

    it("tab ẩn: không hỏi; tab hiện lại: hỏi ngay", async () => {
      const { result } = setupSequence([paidWithRefund("PENDING")], { pollMs: 5000, alsoPollWhile: refundPending })
      await waitFor(() => expect(result.current.data).toBeDefined())
      act(() => focusManager.setFocused(false))
      await advance(20_000)
      expect(gets()).toBe(1)
      act(() => focusManager.setFocused(true))
      await advance(50)
      expect(gets()).toBe(2)
    })

    it("không có pollMs: không hỏi lại", async () => {
      const { result } = setupSequence([paidWithRefund("PENDING")], { alsoPollWhile: refundPending })
      await waitFor(() => expect(result.current.data).toBeDefined())
      await advance(20_000)
      expect(gets()).toBe(1)
    })
  })

  it("mã đơn không hợp lệ (null): không gọi server", async () => {
    setup(view("PENDING"), { pollMs: 2000 }, null)
    await advance(6000)
    expect(mock.calls).toHaveLength(0)
  })

  it("không giữ liên kết thanh toán trong dữ liệu truy vấn", async () => {
    const { result } = setup(view("PENDING"))
    await waitFor(() => expect(result.current.data).toBeDefined())
    expect(JSON.stringify(client.getQueryCache().getAll().map((q) => q.state.data))).not.toContain("paymentUrl")
  })
})
