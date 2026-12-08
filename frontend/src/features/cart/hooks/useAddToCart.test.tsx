import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, renderHook } from "@testing-library/react"
import type { ReactNode } from "react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { CartView } from "@/features/cart/api/types"
import { useAddToCart } from "@/features/cart/hooks/useAddToCart"
import { cartQueryKey } from "@/features/cart/hooks/useCart"
import { menuQueryKey, restaurantQueryKey } from "@/features/restaurants/hooks/useRestaurant"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { ApiError } from "@/lib/errors"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Scenario } from "@/test/mockAdapter"

const USER_ID = 324
const customer = { id: USER_ID, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }

const cartOfRestaurant2: CartView = {
  restaurant: { id: 186, name: "Phở Bát Đá Ông Tư", acceptingOrders: true, deliveryFee: 10000 },
  items: [
    {
      lineId: "a1",
      dishId: 640,
      name: "Phở bò tái nạm",
      imageUrl: "/api/restaurant-service/dishes/640/image",
      note: "ít hành",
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
  expiresAt: "2026-12-09T00:00:00Z",
}

const conflictReply = {
  status: 409,
  data: {
    code: "CART_RESTAURANT_CONFLICT",
    message: "Giỏ đang có món của quán khác",
    details: { currentRestaurant: { id: 185, name: "Cơm Niêu Hương Sen" } },
  },
}

let mock: MockAdapter
let uninstall: () => void
let client: QueryClient

function setup(scenarios: Scenario[], restaurantId = 186) {
  mock = createMockAdapter(scenarios)
  http.defaults.adapter = mock.adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  client = new QueryClient({ defaultOptions: { mutations: { retry: false }, queries: { retry: false } } })
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  )
  return renderHook(() => useAddToCart(restaurantId), { wrapper })
}

beforeEach(() => {
  resetSessionStoreForTests()
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
})

afterEach(() => {
  uninstall()
  resetSessionStoreForTests()
})

describe("useAddToCart (D118, FR-021)", () => {
  it("thành công: ghi CartView của server vào ['cart', userId], không gọi lại GET /cart", async () => {
    const { result } = setup([{ method: "POST", url: "/cart/items", respond: { status: 200, data: cartOfRestaurant2 } }])
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.submit({ dishId: 640, quantity: 2, note: "ít hành" })
    })
    expect(outcome).toEqual({ kind: "added", cart: cartOfRestaurant2 })
    expect(client.getQueryData(cartQueryKey(USER_ID))).toEqual(cartOfRestaurant2)
    expect(mock.count("GET", "/cart")).toBe(0)
  })

  it("409 CART_RESTAURANT_CONFLICT: báo xung đột với tên quán cũ, KHÔNG ghi giỏ", async () => {
    const before: CartView = { ...cartOfRestaurant2, restaurant: { ...cartOfRestaurant2.restaurant!, id: 185 } }
    const { result } = setup([{ method: "POST", url: "/cart/items", respond: conflictReply }])
    client.setQueryData(cartQueryKey(USER_ID), before)
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.submit({ dishId: 640, quantity: 2, note: "ít hành" })
    })
    expect(outcome).toEqual({ kind: "conflict", currentRestaurant: { id: 185, name: "Cơm Niêu Hương Sen" } })
    expect(result.current.conflict).toEqual({ currentRestaurant: { id: 185, name: "Cơm Niêu Hương Sen" } })
    expect(client.getQueryData(cartQueryKey(USER_ID))).toBe(before)
    expect(mock.count("POST", "/cart/items")).toBe(1)
  })

  it("xác nhận đổi quán: gửi lại ĐÚNG dishId, quantity, note kèm replaceCart: true và ghi CartView", async () => {
    const { result } = setup([
      {
        method: "POST",
        url: "/cart/items",
        respond: (_request, nth) => (nth === 1 ? conflictReply : { status: 200, data: cartOfRestaurant2 }),
      },
    ])
    await act(async () => {
      await result.current.submit({ dishId: 640, quantity: 2, note: "ít hành" })
    })
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.confirmReplace()
    })
    expect(mock.calls.map((call) => call.body)).toEqual([
      { dishId: 640, quantity: 2, note: "ít hành" },
      { dishId: 640, quantity: 2, note: "ít hành", replaceCart: true },
    ])
    expect(outcome).toEqual({ kind: "added", cart: cartOfRestaurant2 })
    expect(client.getQueryData(cartQueryKey(USER_ID))).toEqual(cartOfRestaurant2)
    expect(result.current.conflict).toBeNull()
  })

  it("từ chối (Giữ giỏ cũ): không gửi gì thêm, xóa trạng thái xung đột", async () => {
    const { result } = setup([{ method: "POST", url: "/cart/items", respond: conflictReply }])
    await act(async () => {
      await result.current.submit({ dishId: 640, quantity: 1 })
    })
    act(() => {
      result.current.cancelReplace()
    })
    expect(result.current.conflict).toBeNull()
    expect(mock.calls).toHaveLength(1)
  })

  it("409 CART_RESTAURANT_CONFLICT có details sai hình dạng: vẫn báo xung đột, tên quán null", async () => {
    const { result } = setup([
      { method: "POST", url: "/cart/items", respond: { status: 409, data: { code: "CART_RESTAURANT_CONFLICT" } } },
    ])
    let outcome: unknown
    await act(async () => {
      outcome = await result.current.submit({ dishId: 640, quantity: 1 })
    })
    expect(outcome).toEqual({ kind: "conflict", currentRestaurant: null })
  })

  it.each(["DISH_UNAVAILABLE", "DISH_NOT_FOUND", "RESTAURANT_NOT_ACCEPTING_ORDERS"])(
    "%s: ném ApiError và làm mất hiệu lực quán + thực đơn đang xem",
    async (code) => {
      const { result } = setup([
        { method: "POST", url: "/cart/items", respond: { status: code === "DISH_NOT_FOUND" ? 404 : 409, data: { code } } },
      ])
      client.setQueryData(restaurantQueryKey(186), { id: 186 })
      client.setQueryData(menuQueryKey(186), { categories: [] })
      let thrown: unknown
      await act(async () => {
        try {
          await result.current.submit({ dishId: 640, quantity: 1 })
        } catch (error) {
          thrown = error
        }
      })
      expect(thrown).toBeInstanceOf(ApiError)
      expect((thrown as ApiError).code).toBe(code)
      expect(client.getQueryState(restaurantQueryKey(186))?.isInvalidated).toBe(true)
      expect(client.getQueryState(menuQueryKey(186))?.isInvalidated).toBe(true)
    }
  )

  it("lỗi khác (CART_FULL): ném ApiError, không làm mất hiệu lực thực đơn", async () => {
    const { result } = setup([{ method: "POST", url: "/cart/items", respond: { status: 409, data: { code: "CART_FULL" } } }])
    client.setQueryData(menuQueryKey(186), { categories: [] })
    await act(async () => {
      await expect(result.current.submit({ dishId: 640, quantity: 1 })).rejects.toBeInstanceOf(ApiError)
    })
    expect(client.getQueryState(menuQueryKey(186))?.isInvalidated).toBe(false)
  })
})
