import { QueryClientProvider, type QueryClient } from "@tanstack/react-query"
import { act, fireEvent, render } from "@testing-library/react"
import type { AxiosAdapter } from "axios"
import { createMemoryRouter, RouterProvider } from "react-router"
import { vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import { AddDishPage } from "@/features/merchant-dishes/pages/AddDishPage"
import { EditDishPage } from "@/features/merchant-dishes/pages/EditDishPage"
import { MerchantDishesPage } from "@/features/merchant-dishes/pages/MerchantDishesPage"
import { MerchantFlashSalePage } from "@/features/merchant-flash-sale/pages/MerchantFlashSalePage"
import { RegisterDishPage } from "@/features/merchant-flash-sale/pages/RegisterDishPage"
import { MerchantOrderPage } from "@/features/merchant-orders/pages/MerchantOrderPage"
import { MerchantOrdersPage } from "@/features/merchant-orders/pages/MerchantOrdersPage"
import type { MerchantOrderSummary } from "@/features/merchant-orders/api/types"
import { MerchantProfilePage } from "@/features/merchant-restaurant/pages/MerchantProfilePage"
import { restaurantView } from "@/features/merchant-restaurant/testData"
import { MerchantLayout } from "@/layouts/MerchantLayout"
import { http, installAuthInterceptors } from "@/lib/http"
import { createQueryClient } from "@/lib/queryClient"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

/** Dựng khu chủ quán (khung thật, hai trang đơn, ba trang món ăn, hai trang Flash Sale, trang hồ sơ) trên adapter giả, cho test của tính năng 017. */

export const PENDING_URL = "/api/order-service/merchant/orders/pending"
export const IN_PROGRESS_URL = "/api/order-service/merchant/orders/in-progress"
export const RESTAURANT_URL = "/api/restaurant-service/restaurants/me"
export const OPEN_SESSIONS_URL = "/api/flashsale-service/merchant/sessions"
export const REGISTRATIONS_URL = "/api/flashsale-service/merchant/items"
export const PUBLIC_SESSIONS_URL = "/api/flashsale-service/sessions"
export const DISHES_URL = "/api/restaurant-service/restaurants/me/dishes"
export const CATEGORIES_URL = "/api/restaurant-service/restaurants/me/menu-categories"
export const CUISINES_URL = "/api/restaurant-service/cuisine-types"
export const CUISINE_TYPES = ["Cơm", "Bún, phở, mì", "Đồ uống", "Món chay"].map((name, index) => ({ id: index + 1, name, slug: `loai-${index + 1}`, displayOrder: index + 1 }))
/** Ảnh món có đăng nhập, mọi mã. */
export const privateImageUrl = () => /\/restaurants\/me\/dishes\/\d+\/image$/
export const orderUrl = (id: number) => `/api/order-service/merchant/orders/${id}`

export const ok = (data: unknown): Reply => ({ status: 200, data })
export const failure = (status: number, code: string, extra: Record<string, unknown> = {}): Reply => ({
  status,
  data: { code, message: "câu máy chủ", ...extra },
})
export const page = <T = MerchantOrderSummary,>(content: T[], extra: Record<string, number> = {}): Reply =>
  ok({ content, page: 0, size: 20, totalElements: content.length, totalPages: content.length > 0 ? 1 : 0, ...extra })

export const wait = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms))

/** Lời hứa mà test tự quyết định lúc xong. */
export function deferred<T>() {
  let resolve!: (value: T) => void
  const promise = new Promise<T>((done) => {
    resolve = done
  })
  return { promise, resolve }
}

export async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

export async function click(element: HTMLElement) {
  fireEvent.click(element)
  await advance(20)
}

export interface Harness {
  mock: MockAdapter
  client: QueryClient
  /** Tham số truy vấn của mọi yêu cầu, theo thứ tự. */
  requests: Array<{ url: string; params: Record<string, unknown> }>
  router: ReturnType<typeof createMemoryRouter>
}

let uninstall: (() => void) | undefined

/** Địa chỉ `blob:` đang còn sống (jsdom không có `createObjectURL`). */
const objectUrls = new Set<string>()
export const liveObjectUrls = () => [...objectUrls]

export function startMerchantSession() {
  vi.useFakeTimers()
  let next = 0
  URL.createObjectURL = () => {
    const url = `blob:gia/${++next}`
    objectUrls.add(url)
    return url
  }
  URL.revokeObjectURL = (url) => void objectUrls.delete(url)
  resetSessionStoreForTests()
  setSession({
    accessToken: "AT",
    refreshToken: "RT",
    user: { id: 42, email: "quan@example.com", fullName: "Nguyễn Thị Hương", roles: ["MERCHANT"] },
  })
}

export function stopMerchantSession() {
  uninstall?.()
  uninstall = undefined
  objectUrls.clear()
  Reflect.deleteProperty(URL, "createObjectURL")
  Reflect.deleteProperty(URL, "revokeObjectURL")
  resetSessionStoreForTests()
  vi.useRealTimers()
}

/** Kịch bản trong `scenarios` thắng kịch bản mặc định (quán đang nhận đơn, mọi danh sách trống). */
export async function renderMerchant(entry: string, scenarios: Scenario[] = []): Promise<Harness> {
  const mock = createMockAdapter([
    ...scenarios,
    { method: "GET", url: RESTAURANT_URL, respond: ok(restaurantView()) },
    { method: "GET", url: PENDING_URL, respond: page([]) },
    { method: "GET", url: IN_PROGRESS_URL, respond: page([]) },
    { method: "GET", url: OPEN_SESSIONS_URL, respond: page([]) },
    { method: "GET", url: REGISTRATIONS_URL, respond: page([]) },
    { method: "GET", url: PUBLIC_SESSIONS_URL, respond: ok({ serverTime: "2026-12-28T05:00:00Z", sessions: [] }) },
    { method: "GET", url: DISHES_URL, respond: page([]) },
    { method: "GET", url: CATEGORIES_URL, respond: ok([]) },
    { method: "GET", url: CUISINES_URL, respond: ok(CUISINE_TYPES) },
    { method: "GET", url: /\/restaurants\/me\/(logo|cover)$/, respond: () => ok(new Blob(["anh"], { type: "image/png" })) },
    { method: "GET", url: privateImageUrl(), respond: () => ok(new Blob(["anh"], { type: "image/jpeg" })) },
  ])
  const requests: Harness["requests"] = []
  const adapter: AxiosAdapter = (config) => {
    requests.push({ url: config.url ?? "", params: (config.params ?? {}) as Record<string, unknown> })
    return mock.adapter(config)
  }
  http.defaults.adapter = adapter
  uninstall = installAuthInterceptors({ getAccessToken })
  const client = createQueryClient()
  const router = createMemoryRouter(
    [
      {
        path: "/nha-hang",
        element: <MerchantLayout />,
        children: [
          { path: "don-hang", element: <MerchantOrdersPage /> },
          { path: "don-hang/:id", element: <MerchantOrderPage /> },
          { path: "mon-an", element: <MerchantDishesPage /> },
          { path: "mon-an/them", element: <AddDishPage /> },
          { path: "mon-an/:id/sua", element: <EditDishPage /> },
          { path: "flash-sale", element: <MerchantFlashSalePage /> },
          { path: "flash-sale/dang-ky/:sessionId", element: <RegisterDishPage /> },
          { path: "ho-so", element: <MerchantProfilePage /> },
        ],
      },
    ],
    { initialEntries: [entry] }
  )
  render(
    <QueryClientProvider client={client}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  )
  await advance(20)
  return { mock, client, requests, router }
}
