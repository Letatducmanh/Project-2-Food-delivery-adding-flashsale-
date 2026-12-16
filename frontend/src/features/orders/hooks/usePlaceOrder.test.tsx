import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook } from "@testing-library/react"
import type { ReactNode } from "react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { EMPTY_CART, type CartView } from "@/features/cart/api/types"
import { cartQueryKey } from "@/features/cart/hooks/useCart"
import type { OrderDetail, PlaceOrderBody } from "@/features/orders/api/types"
import { usePlaceOrder } from "@/features/orders/hooks/usePlaceOrder"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const KEY_PATTERN = /^[A-Za-z0-9_-]{8,64}$/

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

const newCart: CartView = {
  ...cart,
  items: [{ ...cart.items[0]!, unitPrice: 60000, lineTotal: 120000 }],
  subtotal: 120000,
  total: 130000,
}

const body: PlaceOrderBody = {
  paymentMethod: "COD",
  expectedTotal: 120000,
  recipientName: "Trần Minh Khang",
  recipientPhone: "0901234567",
  deliveryStreet: "12 Lê Lợi",
  deliveryWard: "Bến Nghé",
  deliveryProvince: "TP. Hồ Chí Minh",
}

const order = { id: 9001, orderCode: "DH-0001", status: "PENDING_CONFIRMATION" } as unknown as OrderDetail

const created: Reply = { status: 201, data: order }
const unavailable503: Reply = { status: 503, data: { code: "RESTAURANT_SERVICE_UNAVAILABLE", message: "Tạm thời gián đoạn" } }
const priceChanged: Reply = {
  status: 409,
  data: { code: "PRICE_CHANGED", message: "Giá đã thay đổi", details: { cart: newCart } },
}

let mock: MockAdapter
let uninstall: () => void
let client: QueryClient

function setup(scenarios: Scenario[]) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  client = new QueryClient({ defaultOptions: { mutations: { retry: false }, queries: { retry: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  )
  return renderHook(() => usePlaceOrder(), { wrapper })
}

function orderCalls() {
  return mock.calls.filter((call) => call.method === "POST" && call.url.endsWith("/api/order-service/orders"))
}

beforeEach(() => {
  resetSessionStoreForTests()
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
})

afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
})

describe("usePlaceOrder (D105, D119, FR-028, FR-029)", () => {
  it("thành công 201: gửi Idempotency-Key hợp lệ, giỏ thành EMPTY_CART, ghi đơn, trả id", async () => {
    const { result } = setup([{ method: "POST", url: "/orders", respond: created }])
    client.setQueryData(cartQueryKey(USER_ID), cart)
    client.setQueryData(["orders", USER_ID, { page: 0 }], { content: [] })
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.place(body)
    })
    expect(outcome).toEqual({ kind: "placed", id: 9001 })
    const [call] = orderCalls()
    expect(call?.idempotencyKey).toMatch(KEY_PATTERN)
    expect(call?.body).toEqual(body)
    expect(client.getQueryData(cartQueryKey(USER_ID))).toEqual(EMPTY_CART)
    expect(client.getQueryData(["order", USER_ID, 9001])).toEqual(order)
    expect(client.getQueryState(["orders", USER_ID, { page: 0 }])?.isInvalidated).toBe(true)
  })

  // 012 (FR-511, T036): thân VNPAY đi nguyên văn; thành công vẫn dọn giỏ như COD.
  it("thân VNPAY gửi paymentMethod: \"VNPAY\"; thành công vẫn thành EMPTY_CART", async () => {
    const { result } = setup([{ method: "POST", url: "/orders", respond: created }])
    client.setQueryData(cartQueryKey(USER_ID), cart)
    const vnpayBody: PlaceOrderBody = { ...body, paymentMethod: "VNPAY" }
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.place(vnpayBody)
    })
    expect(outcome).toEqual({ kind: "placed", id: 9001 })
    const call = orderCalls()[0]!
    expect((call.body as PlaceOrderBody).paymentMethod).toBe("VNPAY")
    expect(client.getQueryData(cartQueryKey(USER_ID))).toEqual(EMPTY_CART)
    expect(client.getQueryData(["order", USER_ID, 9001])).toEqual(order)
  })

  it("200 (khóa đã dùng, đơn cũ) cũng là thành công", async () => {
    const { result } = setup([{ method: "POST", url: "/orders", respond: { status: 200, data: order } }])
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.place(body)
    })
    expect(outcome).toEqual({ kind: "placed", id: 9001 })
  })

  it("mất mạng rồi thử lại: gửi CÙNG Idempotency-Key", async () => {
    const { result } = setup([
      { method: "POST", url: "/orders", respond: (_r, nth) => (nth === 1 ? { networkError: true } : created) },
    ])
    let first: unknown
    await act(async () => {
      first = await result.current.place(body)
    })
    expect(first).toMatchObject({ kind: "error", retryable: true })
    let second: unknown
    await act(async () => {
      second = await result.current.retry()
    })
    expect(second).toEqual({ kind: "placed", id: 9001 })
    const calls = orderCalls()
    expect(calls).toHaveLength(2)
    expect(calls[1]?.idempotencyKey).toBe(calls[0]?.idempotencyKey)
    expect(calls[1]?.body).toEqual(calls[0]?.body)
  })

  it("503 rồi thử lại: gửi cùng khóa", async () => {
    const { result } = setup([
      { method: "POST", url: "/orders", respond: (_r, nth) => (nth === 1 ? unavailable503 : created) },
    ])
    await act(async () => {
      await result.current.place(body)
    })
    await act(async () => {
      await result.current.place(body)
    })
    const calls = orderCalls()
    expect(calls).toHaveLength(2)
    expect(calls[1]?.idempotencyKey).toBe(calls[0]?.idempotencyKey)
  })

  it("ORDER_REQUEST_IN_PROGRESS: thử lại được, giữ khóa", async () => {
    const inProgress: Reply = { status: 409, data: { code: "ORDER_REQUEST_IN_PROGRESS", message: "Đang xử lý" } }
    const { result } = setup([
      { method: "POST", url: "/orders", respond: (_r, nth) => (nth === 1 ? inProgress : created) },
    ])
    let first: unknown
    await act(async () => {
      first = await result.current.place(body)
    })
    expect(first).toMatchObject({ kind: "error", retryable: true })
    await act(async () => {
      await result.current.retry()
    })
    const calls = orderCalls()
    expect(calls[1]?.idempotencyKey).toBe(calls[0]?.idempotencyKey)
  })

  it("IDEMPOTENCY_KEY_REUSED: không thử lại được; đặt lại gửi khóa KHÁC", async () => {
    const reused: Reply = { status: 409, data: { code: "IDEMPOTENCY_KEY_REUSED", message: "Khóa đã dùng cho đơn khác" } }
    const { result } = setup([
      { method: "POST", url: "/orders", respond: (_r, nth) => (nth === 1 ? reused : created) },
    ])
    let first: unknown
    await act(async () => {
      first = await result.current.place(body)
    })
    expect(first).toMatchObject({ kind: "error", retryable: false })
    await act(async () => {
      await result.current.place(body)
    })
    const calls = orderCalls()
    expect(calls).toHaveLength(2)
    expect(calls[1]?.idempotencyKey).toMatch(KEY_PATTERN)
    expect(calls[1]?.idempotencyKey).not.toBe(calls[0]?.idempotencyKey)
  })

  it("PRICE_CHANGED: ghi details.cart vào giỏ; đặt lại gửi khóa KHÁC và expectedTotal mới", async () => {
    const { result } = setup([
      { method: "POST", url: "/orders", respond: (_r, nth) => (nth === 1 ? priceChanged : created) },
    ])
    client.setQueryData(cartQueryKey(USER_ID), cart)
    let first: unknown
    await act(async () => {
      first = await result.current.place(body)
    })
    expect(first).toEqual({ kind: "priceChanged", previousTotal: 120000, cart: newCart })
    expect(client.getQueryData(cartQueryKey(USER_ID))).toEqual(newCart)
    await act(async () => {
      await result.current.place({ ...body, expectedTotal: newCart.total })
    })
    const calls = orderCalls()
    expect(calls).toHaveLength(2)
    expect(calls[1]?.idempotencyKey).not.toBe(calls[0]?.idempotencyKey)
    expect(calls[1]?.body).toMatchObject({ expectedTotal: 130000 })
  })

  it("PRICE_CHANGED rồi gửi lại ĐÚNG thân cũ vẫn dùng khóa mới (lỗi không thử lại được)", async () => {
    const { result } = setup([{ method: "POST", url: "/orders", respond: priceChanged }])
    await act(async () => {
      await result.current.place(body)
    })
    await act(async () => {
      await result.current.place(body)
    })
    const calls = orderCalls()
    expect(calls[1]?.idempotencyKey).not.toBe(calls[0]?.idempotencyKey)
  })

  it("DISH_UNAVAILABLE: ghi details.cart, trả removedLines", async () => {
    const remaining: CartView = { ...EMPTY_CART }
    const removedLines = [{ lineId: "a1", dishId: 640, name: null, note: "ít hành" }]
    const { result } = setup([
      {
        method: "POST",
        url: "/orders",
        respond: {
          status: 409,
          data: { code: "DISH_UNAVAILABLE", message: "Món đã hết", details: { cart: remaining, removedLines } },
        },
      },
    ])
    client.setQueryData(cartQueryKey(USER_ID), cart)
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.place(body)
    })
    expect(outcome).toEqual({ kind: "dishUnavailable", removedLines, cart: remaining })
    expect(client.getQueryData(cartQueryKey(USER_ID))).toEqual(remaining)
  })

  it("sửa biểu mẫu sau lỗi mạng: khóa mới", async () => {
    const { result } = setup([
      { method: "POST", url: "/orders", respond: (_r, nth) => (nth === 1 ? { networkError: true } : created) },
    ])
    await act(async () => {
      await result.current.place(body)
    })
    await act(async () => {
      await result.current.place({ ...body, recipientName: "Người khác" })
    })
    const calls = orderCalls()
    expect(calls[1]?.idempotencyKey).not.toBe(calls[0]?.idempotencyKey)
  })

  it("gọi hai lần liên tiếp khi lần đầu chưa xong: chỉ một yêu cầu", async () => {
    const { result } = setup([{ method: "POST", url: "/orders", respond: created, delayMs: 30 }])
    let a: unknown
    let b: unknown
    await act(async () => {
      const first = result.current.place(body)
      const second = result.current.place(body)
      ;[a, b] = await Promise.all([first, second])
    })
    expect(orderCalls()).toHaveLength(1)
    expect(a).toEqual({ kind: "placed", id: 9001 })
    expect(b).toEqual({ kind: "placed", id: 9001 })
  })

  it("lỗi 500: không thử lại được, khóa sau là khóa mới", async () => {
    const { result } = setup([{ method: "POST", url: "/orders", respond: { status: 500, data: { code: "INTERNAL_ERROR" } } }])
    let first: unknown
    await act(async () => {
      first = await result.current.place(body)
    })
    expect(first).toMatchObject({ kind: "error", retryable: false })
    await act(async () => {
      await result.current.place(body)
    })
    const calls = orderCalls()
    expect(calls[1]?.idempotencyKey).not.toBe(calls[0]?.idempotencyKey)
  })
})
