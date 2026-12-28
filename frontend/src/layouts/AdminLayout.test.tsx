import { focusManager } from "@tanstack/react-query"
import { act, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { adminDish, adminSession, refund } from "@/test/adminData"
import {
  DISHES,
  DISHES_URL,
  DOCUMENTS,
  DOCUMENTS_URL,
  FLASH_SALE,
  headerCount,
  license,
  LIST,
  newProfile,
  openRestaurant,
  PROFILES_URL,
  REFUNDS,
  REFUNDS_URL,
  renderAdmin,
  SESSIONS_URL,
  startAdminSession,
  stopAdminSession,
  tabCount,
} from "@/test/adminHarness"
import { advance, failure, wait } from "@/test/merchantHarness"

beforeEach(startAdminSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const three = () => [newProfile(1), newProfile(2), openRestaurant(3, license(39))]

describe("thanh trên", () => {
  it("logo, nhãn 'Quản trị', đúng bốn mục, không vai trò, không công tắc nhận đơn", async () => {
    await renderAdmin(LIST, three())
    expect(screen.getByRole("link", { name: "DishDy, về trang chủ" }).getAttribute("href")).toBe(LIST)
    expect(within(screen.getByRole("banner")).getByText("Quản trị")).toBeTruthy()
    const links = within(screen.getByRole("navigation", { name: "Khu quản trị" })).getAllByRole("link")
    expect(links.map((link) => link.getAttribute("href"))).toEqual([LIST, DISHES, FLASH_SALE, REFUNDS])
    expect(screen.getByText("Quản trị viên hệ thống")).toBeTruthy()
    expect(screen.queryByText("Quản trị viên")).toBeNull()
    expect(screen.queryByRole("switch")).toBeNull()
  })

  it.each([LIST, DOCUMENTS, `${LIST}/1`])("%s: 'Nhà hàng' là mục đang mở, đọc được '3 việc chờ'", async (entry) => {
    await renderAdmin(entry, three())
    const link = within(screen.getByRole("navigation", { name: "Khu quản trị" })).getByRole("link", { name: "Nhà hàng, 3 việc chờ" })
    expect(link.getAttribute("aria-current")).toBe("page")
  })

  it("không còn việc thì không có viên số", async () => {
    await renderAdmin(LIST, [openRestaurant(3)])
    expect(headerCount()).toBeNull()
    expect(screen.getByRole("link", { name: "Nhà hàng" }).textContent).toBe("Nhà hàng")
  })

  it("một hàng chờ chưa tải được thì chưa có viên số; tải được thì hiện", async () => {
    await renderAdmin(LIST, three(), (serve) => [
      { method: "GET", url: DOCUMENTS_URL, respond: (request, nth) => (nth === 1 ? failure(503, "DOWN") : serve(request)) },
    ])
    expect(headerCount()).toBeNull()
    expect(tabCount("Hồ sơ mới")).toBe(2)
    await advance(15_000)
    expect(headerCount()).toBe(3)
  })
})

describe("bốn mục", () => {
  const extra = () => ({ sessions: [adminSession(7)], refunds: [refund(14), refund(15), refund(16, { status: "SUCCESS" })] })
  const labels = () => within(screen.getByRole("navigation", { name: "Khu quản trị" })).getAllByRole("link").map((link) => link.textContent)

  it.each([LIST, DISHES, FLASH_SALE, `${FLASH_SALE}/7`, REFUNDS, `${REFUNDS}?trang-thai=da-hoan`])("%s: đủ số chờ, 'Flash Sale' không có số", async (entry) => {
    await renderAdmin(entry, three(), undefined, [adminDish(1)], extra())
    expect(labels()).toEqual(["Nhà hàng3, 3 việc chờ", "Món ăn1, 1 việc chờ", "Flash Sale", "Hoàn tiền2, 2 việc chờ"])
  })

  it.each([
    ["payment-service", REFUNDS_URL, [3, 1, null]],
    ["restaurant-service, phần món", DISHES_URL, [3, null, 2]],
    ["flashsale-service", SESSIONS_URL, [3, 1, 2]],
  ])("%s lỗi: các số còn lại vẫn hiện, trang đang xem vẫn chạy", async (_name, url, counts) => {
    await renderAdmin(LIST, three(), () => [{ method: "GET", url, respond: failure(503, "DOWN") }], [adminDish(1)], extra())
    expect([headerCount("Nhà hàng"), headerCount("Món ăn"), headerCount("Hoàn tiền")]).toEqual(counts)
    expect(screen.getAllByRole("link", { name: /^Xét duyệt/ })).toHaveLength(2)
  })

  it("flashsale-service lỗi thì chỉ trang Flash Sale báo lỗi", async () => {
    await renderAdmin(FLASH_SALE, three(), () => [{ method: "GET", url: SESSIONS_URL, respond: failure(503, "DOWN") }], [adminDish(1)], extra())
    expect(screen.getByText("Không tải được danh sách")).toBeTruthy()
    expect([headerCount("Nhà hàng"), headerCount("Món ăn"), headerCount("Hoàn tiền")]).toEqual([3, 1, 2])
  })
})

describe("hỏi số đếm", () => {
  it("ở trang danh sách lấy cả trang; ở trang khác chỉ hỏi size=1", async () => {
    const { requests } = await renderAdmin(LIST, three())
    expect(requests.map(({ params }) => params)).toEqual([
      { page: 0, size: 20 },
      { page: 0, size: 20 },
      { page: 0, size: 1 },
      { status: "FAILED", page: 0, size: 1 },
    ])
    requests.length = 0
    stopAdminSession()
    startAdminSession()
    const detail = await renderAdmin(`${LIST}/1`, three())
    expect(detail.requests.filter(({ url }) => url === PROFILES_URL || url === DOCUMENTS_URL).map(({ params }) => params)).toEqual([
      { page: 0, size: 1 },
      { page: 0, size: 1 },
    ])
  })

  it("mỗi 15 giây ở mọi trang của khu; tab ẩn thì ngừng, hiện lại thì hỏi ngay", async () => {
    const { mock, server } = await renderAdmin(`${LIST}/3`, three())
    server.restaurants.push(newProfile(4))
    await advance(14_000)
    expect(headerCount()).toBe(3)
    await advance(1_100)
    expect(headerCount()).toBe(4)
    act(() => focusManager.setFocused(false))
    const before = mock.count("GET", PROFILES_URL)
    await advance(60_000)
    expect(mock.count("GET", PROFILES_URL)).toBe(before)
    server.restaurants.push(newProfile(5))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(headerCount()).toBe(5)
  })

  it("đổi trang: giữ số vừa thấy trong lúc tải, không quay về số cũ hơn", async () => {
    let slow = false
    const { router, server } = await renderAdmin(`${LIST}/3`, three(), (serve) => [
      {
        method: "GET",
        url: PROFILES_URL,
        respond: async (request) => {
          if (slow) await wait(500)
          return serve(request)
        },
      },
    ])
    expect(headerCount()).toBe(3)
    await act(() => router.navigate(LIST))
    server.restaurants.push(newProfile(4))
    await advance(15_100)
    expect(headerCount()).toBe(4)
    slow = true
    await act(() => router.navigate(`${LIST}/3`))
    await advance(100)
    expect(headerCount()).toBe(4)
    await advance(500)
    await act(() => router.navigate(LIST))
    await advance(100)
    expect(headerCount()).toBe(4)
    expect(tabCount("Hồ sơ mới")).toBe(3)
    // Chỉ mới có tổng số thì chưa vẽ danh sách.
    expect(screen.getByRole("status", { name: "Đang tải danh sách" })).toBeTruthy()
    await advance(500)
    expect(screen.getAllByRole("link", { name: /^Xét duyệt/ })).toHaveLength(3)
  })
})
