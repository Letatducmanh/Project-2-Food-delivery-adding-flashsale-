import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { PayButton } from "@/features/payments/components/PayButton"
import { gatewayNavigator } from "@/features/payments/gatewayNavigator"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

// T049 (FR-533, D172): nút "Thanh toán" của chi tiết và danh sách; không bao giờ tự lấy liên kết khi mount.

const customer = { id: 324, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const LINK_URL = "/api/payment-service/payments/orders/61/payment-link"
const FAKE_URL = "https://gateway.test.invalid/pay?token=abc"

const issued = (): Reply => ({
  status: 201,
  data: { orderId: 61, paymentStatus: "PENDING", amount: 105000, paymentUrl: FAKE_URL, expiresAt: "2026-12-16T09:40:00Z" },
})
const failure = (status: number, code: string): Reply => ({ status, data: { code, message: "x" } })

let mock: MockAdapter
let uninstall: () => void
let go: ReturnType<typeof vi.spyOn>

function setup(respond: Scenario["respond"], props: { onStale?: () => void; variant?: "block" | "inline"; delayMs?: number } = {}) {
  mock = createMockAdapter([{ method: "POST", url: LINK_URL, respond, delayMs: props.delayMs }])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  return render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <MemoryRouter>
        <PayButton orderId={61} amount={105000} variant={props.variant} onStale={props.onStale} />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

// Khi đang gửi, Button `loading` đổi chữ nên chọn theo vai trò (trang chỉ có một nút).
const button = () => screen.getByRole("button") as HTMLButtonElement
const posts = () => mock.count("POST", LINK_URL)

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

describe("PayButton", () => {
  it("nhãn 'Thanh toán {tổng từ server}'; mount không gọi API", async () => {
    setup(issued())
    await advance(500)
    expect(button().textContent).toBe("Thanh toán 105.000₫")
    expect(mock.calls).toHaveLength(0)
    expect(go).not.toHaveBeenCalled()
  })

  it("bấm một lần: một POST payment-link rồi chuyển cổng; khóa nút", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup(issued())
    await user.click(button())
    await advance(100)
    expect(posts()).toBe(1)
    expect(go).toHaveBeenCalledWith(FAKE_URL)
    expect(button().disabled).toBe(true)
  })

  it("bấm nhiều lần khi đang chờ vẫn một POST", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup(issued(), { delayMs: 300 })
    await user.click(button())
    await user.click(button())
    await user.click(button())
    await advance(800)
    expect(posts()).toBe(1)
  })

  it("lỗi thử lại được (503): câu dưới nút, nút mở khóa, bấm lại gọi lại payment-link", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    setup((_req, nth) => (nth === 1 ? failure(503, "PAYMENT_NOT_CONFIGURED") : issued()))
    await user.click(button())
    await advance(100)
    expect(screen.getByText("Cổng thanh toán đang bảo trì, vui lòng thử lại sau ít phút.")).toBeTruthy()
    expect(button().disabled).toBe(false)
    await user.click(button())
    await advance(100)
    expect(posts()).toBe(2)
    expect(go).toHaveBeenCalledTimes(1)
  })

  it.each([
    ["PAYMENT_NOT_PENDING", 409],
    ["PAYMENT_EXPIRED", 409],
    ["PAYMENT_NOT_FOUND", 404],
  ])("%s: gọi onStale và ẩn nút", async (code, status) => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const onStale = vi.fn()
    setup(failure(status, code), { onStale })
    await user.click(button())
    await advance(100)
    expect(onStale).toHaveBeenCalledTimes(1)
    expect(screen.queryByRole("button")).toBeNull()
  })

  it("PAYMENT_NOT_ONLINE: hiện câu, không gọi onStale", async () => {
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    const onStale = vi.fn()
    setup(failure(409, "PAYMENT_NOT_ONLINE"), { onStale })
    await user.click(button())
    await advance(100)
    expect(screen.getByText(/thanh toán khi nhận hàng/)).toBeTruthy()
    expect(onStale).not.toHaveBeenCalled()
  })

  it("biến thể inline: nút nhỏ, cùng nhãn", async () => {
    setup(issued(), { variant: "inline" })
    expect(button().textContent).toBe("Thanh toán 105.000₫")
  })
})
