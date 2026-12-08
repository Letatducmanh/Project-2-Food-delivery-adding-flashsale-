import { focusManager, QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook, waitFor } from "@testing-library/react"
import type { ReactNode } from "react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { OrderDetail, OrderStatus } from "@/features/orders/api/types"
import { useOrderDetail } from "@/features/orders/hooks/useOrderDetail"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter } from "@/test/mockAdapter"

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }

function order(status: OrderStatus): OrderDetail {
  return { id: 16, orderCode: "DH2612080016", status } as OrderDetail
}

let mock: MockAdapter
let uninstall: () => void

function setup(status: OrderStatus) {
  mock = createMockAdapter([{ method: "GET", url: "/api/order-service/orders/16", respond: { status: 200, data: order(status) } }])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  // Mặc định toàn cục như app/providers.tsx: refetchOnWindowFocus false (truy vấn đơn tự ghi đè).
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>
  return renderHook(() => useOrderDetail(16), { wrapper })
}

const gets = () => mock.count("GET", "/api/order-service/orders/16")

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

describe("useOrderDetail (D108, FR-034; SC-004)", () => {
  it("đơn PENDING_CONFIRMATION: gọi lại sau 5 giây", async () => {
    const { result } = setup("PENDING_CONFIRMATION")
    await waitFor(() => expect(result.current.data?.status).toBe("PENDING_CONFIRMATION"))
    expect(gets()).toBe(1)
    await advance(4900)
    expect(gets()).toBe(1)
    await advance(200)
    expect(gets()).toBe(2)
  })

  it("tab ẩn (setFocused false): không gọi; hiện lại (true): gọi ngay", async () => {
    const { result } = setup("DELIVERING")
    await waitFor(() => expect(result.current.data).toBeDefined())
    act(() => focusManager.setFocused(false))
    await advance(12_000)
    expect(gets()).toBe(1)
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(gets()).toBe(2)
  })

  it("đơn COMPLETED: không gọi lại, kể cả khi tab hiện lại", async () => {
    const { result } = setup("COMPLETED")
    await waitFor(() => expect(result.current.data?.status).toBe("COMPLETED"))
    await advance(15_000)
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(gets()).toBe(1)
  })

  it("mã đơn không hợp lệ (null): không gọi server", async () => {
    mock = createMockAdapter([])
    http.defaults.adapter = mock.adapter
    uninstall = installAuthInterceptors({ getAccessToken })
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>
    renderHook(() => useOrderDetail(null), { wrapper })
    await advance(6000)
    expect(mock.calls).toHaveLength(0)
  })
})
