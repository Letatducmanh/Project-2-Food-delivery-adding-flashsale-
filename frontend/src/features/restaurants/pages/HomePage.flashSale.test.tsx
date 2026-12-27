import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { render, screen, waitFor, within } from "@testing-library/react"
import { MemoryRouter } from "react-router"
import { afterEach, describe, expect, it } from "vitest"
import type { FlashSaleSession } from "@/features/flash-sale/api/types"
import { active, item, response, scheduled } from "@/features/flash-sale/testData"
import { HomePage } from "@/features/restaurants/pages/HomePage"
import { http } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply } from "@/test/mockAdapter"

const SESSIONS = "/api/flashsale-service/sessions"
const originalAdapter = http.defaults.adapter
let mock: MockAdapter

const restaurant = {
  id: 5,
  name: "Bún Chả Hàng Mành",
  cuisines: [{ id: 1, name: "Bún, phở, miến", slug: "bun-pho" }],
  ratingAvg: 4.5,
  ratingCount: 12,
  deliveryFee: 15000,
  operatingStatus: "OPEN",
  hasLogo: false,
  hasCover: false,
}

function setup(sessions: Reply) {
  mock = createMockAdapter([
    { method: "GET", url: SESSIONS, respond: sessions },
    { method: "GET", url: "/cuisine-types", respond: { status: 200, data: [] } },
    {
      method: "GET",
      url: "/restaurants",
      respond: { status: 200, data: { content: [restaurant], page: 0, size: 12, totalElements: 1, totalPages: 1 } },
    },
  ])
  http.defaults.adapter = mock.adapter
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <HomePage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}
const ok = (sessions: FlashSaleSession[]): Reply => ({ status: 200, data: response(sessions) })
const strip = () => screen.findByRole("region", { name: "Flash Sale" })

afterEach(() => {
  http.defaults.adapter = originalAdapter
})

describe("dải Flash Sale ở trang chủ", () => {
  it.each<[string, Reply]>([
    ["lỗi 500", { status: 500, data: { code: "INTERNAL_ERROR", message: "x" } }],
    ["mất mạng", { networkError: true }],
    ["không có phiên", ok([])],
    ["phiên không có món", ok([active({ items: [] })])],
    ["itemsAvailable false", ok([active({ itemsAvailable: false, items: [] })])],
  ])("%s: không có dải, danh sách quán vẫn hiện", async (_name, reply) => {
    setup(reply)
    expect(await screen.findByText("Bún Chả Hàng Mành")).toBeTruthy()
    await waitFor(() => expect(mock.count("GET", SESSIONS)).toBe(1))
    await new Promise((resolve) => setTimeout(resolve, 20))
    expect(screen.queryByRole("region", { name: "Flash Sale" })).toBeNull()
  })

  it("phiên đang mở: tên phiên, đồng hồ, Xem tất cả, món còn suất dẫn tới trang mua", async () => {
    setup(ok([scheduled(), active()]))
    const region = await strip()
    expect(within(region).getByText("Flash Sale đợt 1")).toBeTruthy()
    expect(within(region).getByRole("timer").textContent).toBe("Kết thúc sau24:35")
    expect(within(region).getByRole("link", { name: "Xem tất cả" }).getAttribute("href")).toBe("/flash-sale")
    const card = within(region).getByRole("link", { name: /Cơm niêu cá kho tộ/ })
    expect(card.getAttribute("href")).toBe("/flash-sale/mua/31")
    expect(card.textContent).toContain("Còn 87 suất")
  })

  it("món hết suất: có nhãn, không phải liên kết; tối đa bốn món", async () => {
    const items = [
      item({ itemId: 1, dishName: "Bánh mì thịt nướng", remaining: 0 }),
      ...[2, 3, 4].map((itemId) => item({ itemId, dishName: `Món còn ${itemId}` })),
      item({ itemId: 5, dishName: "Món thứ năm", remaining: 0 }),
    ]
    setup(ok([active({ items })]))
    const region = await strip()
    expect(within(region).getAllByRole("listitem")).toHaveLength(4)
    expect(within(region).getByText("Hết suất")).toBeTruthy()
    expect(within(region).queryByRole("link", { name: /Bánh mì thịt nướng/ })).toBeNull()
    expect(within(region).queryByText("Món thứ năm")).toBeNull()
  })

  it("chỉ có phiên sắp mở: đồng hồ Mở sau, thẻ dẫn tới /flash-sale, không có số suất", async () => {
    setup(ok([scheduled()]))
    const region = await strip()
    expect(within(region).getByRole("timer").textContent).toBe("Mở sau05:24:35")
    expect(within(region).getByRole("link", { name: /Phở gà ta/ }).getAttribute("href")).toBe("/flash-sale")
    expect(region.textContent).not.toContain("suất")
  })
})
