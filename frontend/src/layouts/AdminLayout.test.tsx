import { focusManager } from "@tanstack/react-query"
import { act, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import {
  DISHES,
  DOCUMENTS,
  DOCUMENTS_URL,
  headerCount,
  license,
  LIST,
  newProfile,
  openRestaurant,
  PROFILES_URL,
  renderAdmin,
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
  it("logo, nhãn 'Quản trị', đúng hai mục, không vai trò, không công tắc nhận đơn", async () => {
    await renderAdmin(LIST, three())
    expect(screen.getByRole("link", { name: "DishDy, về trang chủ" }).getAttribute("href")).toBe(LIST)
    expect(within(screen.getByRole("banner")).getByText("Quản trị")).toBeTruthy()
    const links = within(screen.getByRole("navigation", { name: "Khu quản trị" })).getAllByRole("link")
    expect(links.map((link) => link.getAttribute("href"))).toEqual([LIST, DISHES])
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

describe("hỏi số đếm", () => {
  it("ở trang danh sách lấy cả trang; ở trang khác chỉ hỏi size=1", async () => {
    const { requests } = await renderAdmin(LIST, three())
    expect(requests.map(({ params }) => params)).toEqual([{ page: 0, size: 20 }, { page: 0, size: 20 }, { page: 0, size: 1 }])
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
