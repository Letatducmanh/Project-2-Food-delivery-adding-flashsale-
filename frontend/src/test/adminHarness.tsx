import { QueryClientProvider } from "@tanstack/react-query"
import { render, screen, within } from "@testing-library/react"
import type { AxiosAdapter } from "axios"
import { createMemoryRouter, RouterProvider } from "react-router"
import type { AdminDishView } from "@/features/admin-dishes/api/types"
import { AdminDishesPage } from "@/features/admin-dishes/pages/AdminDishesPage"
import { AdminDishPage } from "@/features/admin-dishes/pages/AdminDishPage"
import { AdminSessionPage } from "@/features/admin-flash-sale/pages/AdminSessionPage"
import { AdminSessionsPage } from "@/features/admin-flash-sale/pages/AdminSessionsPage"
import { AdminRefundsPage } from "@/features/admin-refunds/pages/AdminRefundsPage"
import { AdminRestaurantPage } from "@/features/admin-restaurants/pages/AdminRestaurantPage"
import { AdminRestaurantsPage } from "@/features/admin-restaurants/pages/AdminRestaurantsPage"
import { getAccessToken, setSession } from "@/features/auth/session/sessionStore"
import type { DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { documentView, restaurantView } from "@/features/merchant-restaurant/testData"
import { AdminLayout } from "@/layouts/AdminLayout"
import { http, installAuthInterceptors } from "@/lib/http"
import { createQueryClient } from "@/lib/queryClient"
import { ADMIN_ID, createAdminServer, type AdminServer, type AdminServerExtra } from "@/test/adminServer"
import { advance, startMerchantSession, stopMerchantSession, type Harness } from "@/test/merchantHarness"
import { createMockAdapter, type RecordedRequest, type Reply, type Scenario } from "@/test/mockAdapter"

/** Dựng khu quản trị (khung thật, các trang nhà hàng, món ăn, Flash Sale, hoàn tiền) trên máy chủ giả, cho test của tính năng 018. */

const BASE = "/api/restaurant-service/admin/restaurants"
export const PROFILES_URL = `${BASE}/pending`
export const DOCUMENTS_URL = `${BASE}/pending-documents`
export const DISHES_URL = "/api/restaurant-service/admin/dishes/pending"
export const SESSIONS_URL = "/api/flashsale-service/admin/sessions"
export const REFUNDS_URL = "/api/payment-service/admin/refunds"
export const PICKER_URL = "/api/restaurant-service/restaurants"
export const LIST = "/quan-tri/nha-hang"
export const DISHES = "/quan-tri/mon-an"
export const FLASH_SALE = "/quan-tri/flash-sale"
export const REFUNDS = "/quan-tri/hoan-tien"
export const BY_RESTAURANT = `${DISHES}?the=theo-quan`
export const DOCUMENTS = "/quan-tri/nha-hang?the=giay-moi"
export const restaurantUrl = (id: number) => `${BASE}/${id}`
export const sessionUrl = (id: number, action?: "cancel" | "items") => `${SESSIONS_URL}/${id}${action ? `/${action}` : ""}`
export const itemUrl = (id: number, action: "approve" | "reject") => `/api/flashsale-service/admin/items/${id}/${action}`
export const retryUrl = (id: number) => `${REFUNDS_URL}/${id}/retry`
export const dishUrl = (id: number) => `/api/restaurant-service/admin/dishes/${id}`
export const restaurantDishesUrl = (id: number) => `${BASE}/${id}/dishes`
export const documentUrl = (id: number, documentId: number, action: "approve" | "reject" | "file") => `${BASE}/${id}/documents/${documentId}/${action}`

export const license = (id: number, overrides: Partial<DocumentView> = {}) =>
  documentView(id, { status: "PENDING", fileName: `giay-phep-${id}.pdf`, ...overrides })
export const safety = (id: number, overrides: Partial<DocumentView> = {}) =>
  documentView(id, { docType: "FOOD_SAFETY_CERTIFICATE", status: "PENDING", fileName: `an-toan-${id}.pdf`, ...overrides })

/** Hồ sơ mới khai: chờ duyệt, hai giấy chờ. */
export function newProfile(id: number, overrides: Partial<RestaurantView> = {}): RestaurantView {
  return restaurantView({
    id,
    name: `Quán ${id}`,
    approvalStatus: "PENDING",
    operatingStatus: "PAUSED",
    reviewedBy: null,
    reviewedAt: null,
    documents: [license(id * 10 + 1), safety(id * 10 + 2)],
    ...overrides,
  })
}

/** Quán đã duyệt, giấy cũ còn hiệu lực, kèm các giấy mới. */
export function openRestaurant(id: number, ...newDocuments: DocumentView[]): RestaurantView {
  const documents = [license(id * 10 + 1, { status: "APPROVED" }), safety(id * 10 + 2, { status: "APPROVED" }), ...newDocuments]
  return restaurantView({ id, name: `Quán ${id}`, documents })
}

export interface AdminHarness extends Harness {
  server: AdminServer
  /** Yêu cầu ghi đã gửi, theo thứ tự. */
  writes: () => Array<[url: string, body: unknown]>
}

let uninstall: (() => void) | undefined

export function startAdminSession() {
  startMerchantSession()
  setSession({
    accessToken: "AT",
    refreshToken: "RT",
    user: { id: ADMIN_ID, email: "admin@example.com", fullName: "Quản trị viên hệ thống", roles: ["ADMIN"] },
  })
}

export function stopAdminSession() {
  uninstall?.()
  uninstall = undefined
  stopMerchantSession()
}

/** `scenarios` thắng máy chủ giả; muốn máy chủ vẫn làm việc rồi mới trả lời khác thì gọi `serve` trong kịch bản. */
export async function renderAdmin(
  entry: string,
  restaurants: RestaurantView[],
  scenarios: (serve: (request: RecordedRequest) => Reply) => Scenario[] = () => [],
  dishes: AdminDishView[] = [],
  extra: AdminServerExtra = {}
): Promise<AdminHarness> {
  const server = createAdminServer(restaurants, dishes, extra)
  const requests: Harness["requests"] = []
  const serve = ({ method, url, body }: RecordedRequest): Reply => {
    const reply = server.handle(method, url, requests.findLast((request) => request.url === url)?.params ?? {}, body)
    if (!reply) throw new Error(`Máy chủ giả: không có đường ${method} ${url}`)
    return reply
  }
  const mock = createMockAdapter([
    ...scenarios(serve),
    { method: "GET", url: /./, respond: serve },
    { method: "POST", url: /./, respond: serve },
    { method: "PUT", url: /./, respond: serve },
  ])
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
        path: "/quan-tri",
        element: <AdminLayout />,
        children: [
          { path: "nha-hang", element: <AdminRestaurantsPage /> },
          { path: "nha-hang/:id", element: <AdminRestaurantPage /> },
          { path: "mon-an", element: <AdminDishesPage /> },
          { path: "mon-an/:id", element: <AdminDishPage /> },
          { path: "flash-sale", element: <AdminSessionsPage /> },
          { path: "flash-sale/:id", element: <AdminSessionPage /> },
          { path: "hoan-tien", element: <AdminRefundsPage /> },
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
  const writes = () => mock.calls.filter((call) => call.method !== "GET").map((call): [string, unknown] => [call.url, call.body])
  return { mock, client, requests, router, server, writes }
}

/** Số việc chờ ở thanh trên, đọc như trình đọc màn hình; không có viên số thì `null`. Đọc được cả khi hộp thoại đang mở. */
export function headerCount(label: "Nhà hàng" | "Món ăn" | "Flash Sale" | "Hoàn tiền" = "Nhà hàng"): number | null {
  const link = within(screen.getByRole("navigation", { name: "Khu quản trị", hidden: true })).getByRole("link", { name: new RegExp(`^${label}`), hidden: true })
  const match = /(\d+) việc chờ$/.exec(link.textContent ?? "")
  return match ? Number(match[1]) : null
}

/** Số trên nút thẻ; chưa có số thì `null`. */
export function tabCount(label: "Hồ sơ mới" | "Giấy mới" | "Chờ duyệt"): number | null {
  const match = /\((\d+)\)$/.exec(screen.getByRole("button", { name: new RegExp(`^${label}`), hidden: true }).textContent ?? "")
  return match ? Number(match[1]) : null
}
