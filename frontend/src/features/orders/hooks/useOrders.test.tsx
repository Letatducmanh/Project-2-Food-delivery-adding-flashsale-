import { focusManager, QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook, waitFor } from "@testing-library/react"
import type { ReactNode } from "react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import type { OrderStatus, OrderSummary } from "@/features/orders/api/types"
import { useOrders } from "@/features/orders/hooks/useOrders"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter } from "@/test/mockAdapter"

// T047 (D173): danh sách làm mới 5 giây CHỈ khi trang có đơn PENDING_PAYMENT; điều chỉnh có chủ đích FR-034 của 009.

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const LIST_URL = "/api/order-service/orders"

function row(id: number, status: OrderStatus, paymentMethod: "COD" | "VNPAY" = "VNPAY"): OrderSummary {
  return {
    id,
    orderCode: `DH${id}`,
    restaurantName: "Phở Bát Đá Ông Tư",
    status,
    paymentMethod,
    totalAmount: 105000,
    itemCount: 2,
    createdAt: "2026-12-16T02:00:00Z",
  }
}

let mock: MockAdapter
let uninstall: () => void

function setup(content: OrderSummary[]) {
  mock = createMockAdapter([
    {
      method: "GET",
      url: LIST_URL,
      respond: { status: 200, data: { content, page: 0, size: 10, totalElements: content.length, totalPages: 1 } },
    },
  ])
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>
  return renderHook(() => useOrders({ status: null, page: 1 }), { wrapper })
}

const gets = () => mock.count("GET", LIST_URL)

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

describe("useOrders: làm mới có điều kiện (D173)", () => {
  it("trang có đơn PENDING_PAYMENT: gọi lại mỗi 5 giây", async () => {
    const { result } = setup([row(1, "PENDING_PAYMENT"), row(2, "COMPLETED")])
    await waitFor(() => expect(result.current.data).toBeDefined())
    expect(gets()).toBe(1)
    await advance(4900)
    expect(gets()).toBe(1)
    await advance(200)
    expect(gets()).toBe(2)
    await advance(5000)
    expect(gets()).toBe(3)
  })

  it("trang không có đơn PENDING_PAYMENT: không làm mới (giữ hành vi 009)", async () => {
    const { result } = setup([row(1, "PENDING_CONFIRMATION", "COD"), row(2, "DELIVERING"), row(3, "CANCELLED")])
    await waitFor(() => expect(result.current.data).toBeDefined())
    await advance(20_000)
    expect(gets()).toBe(1)
  })

  it("danh sách rỗng: không làm mới", async () => {
    const { result } = setup([])
    await waitFor(() => expect(result.current.data).toBeDefined())
    await advance(20_000)
    expect(gets()).toBe(1)
  })

  it("tab ẩn: không làm mới dù có đơn chờ thanh toán", async () => {
    const { result } = setup([row(1, "PENDING_PAYMENT")])
    await waitFor(() => expect(result.current.data).toBeDefined())
    act(() => focusManager.setFocused(false))
    await advance(20_000)
    expect(gets()).toBe(1)
  })
})
