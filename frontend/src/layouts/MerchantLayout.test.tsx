import { focusManager } from "@tanstack/react-query"
import { act, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { restaurantView } from "@/features/merchant-restaurant/testData"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import { detail } from "@/features/merchant-orders/testData"
import {
  advance,
  click,
  failure,
  ok,
  orderUrl,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
  wait,
} from "@/test/merchantHarness"
import type { Scenario } from "@/test/mockAdapter"

const STATUS_URL = `${RESTAURANT_URL}/operating-status`
const PROFILE = "/nha-hang/ho-so"
const profile = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: RESTAURANT_URL, respond })
const put = (respond: Scenario["respond"]): Scenario => ({ method: "PUT", url: STATUS_URL, respond })
const toggle = () => screen.getByRole<HTMLButtonElement>("switch", { name: "Nhận đơn" })

beforeEach(startMerchantSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopMerchantSession()
})

describe("thanh trên", () => {
  it("logo về đơn hàng, đúng bốn mục, không hiện vai trò", async () => {
    await renderMerchant(PROFILE)
    expect(screen.getByRole("link", { name: "DishDy, về trang chủ" }).getAttribute("href")).toBe("/nha-hang/don-hang")
    const links = within(screen.getByRole("navigation", { name: "Khu chủ quán" })).getAllByRole("link")
    expect(links.map((link) => [link.textContent, link.getAttribute("href")])).toEqual([
      ["Đơn hàng", "/nha-hang/don-hang"],
      ["Món ăn", "/nha-hang/mon-an"],
      ["Flash Sale", "/nha-hang/flash-sale"],
      ["Hồ sơ quán", "/nha-hang/ho-so"],
    ])
    expect(screen.getByText("Nguyễn Thị Hương")).toBeTruthy()
    expect(screen.queryByText("Chủ nhà hàng")).toBeNull()
  })

  it.each([
    [PROFILE, "Hồ sơ quán"],
    ["/nha-hang/don-hang?the=dang-xu-ly", "Đơn hàng"],
    ["/nha-hang/don-hang/41", "Đơn hàng"],
    ["/nha-hang/mon-an?trang=2", "Món ăn"],
    ["/nha-hang/mon-an/them", "Món ăn"],
    ["/nha-hang/mon-an/abc/sua", "Món ăn"],
    ["/nha-hang/flash-sale?trang=2", "Flash Sale"],
    ["/nha-hang/flash-sale/dang-ky/7", "Flash Sale"],
  ])("%s: mục đang mở là '%s'", async (entry, label) => {
    await renderMerchant(entry, [{ method: "GET", url: orderUrl(41), respond: ok(detail(41, "CONFIRMED")) }])
    const current = within(screen.getByRole("navigation", { name: "Khu chủ quán" })).getAllByRole("link").filter((link) => link.getAttribute("aria-current") === "page")
    expect(current.map((link) => link.textContent)).toEqual([label])
  })
})

describe("công tắc nhận đơn", () => {
  it.each([
    ["OPEN", "PAUSED", "Đang nhận đơn", "Tạm ngưng nhận đơn"],
    ["PAUSED", "OPEN", "Tạm ngưng nhận đơn", "Đang nhận đơn"],
  ] as const)("%s → %s: gửi, khóa, không đổi lạc quan, ghi cả RestaurantView", async (from, to, before, after) => {
    const { mock, client } = await renderMerchant(PROFILE, [
      profile(ok(restaurantView({ operatingStatus: from }))),
      put(async () => {
        await wait(1_000)
        return ok(restaurantView({ operatingStatus: to, version: 4 }))
      }),
    ])
    expect(screen.getByText(before)).toBeTruthy()
    await click(toggle())
    expect(toggle().disabled).toBe(true)
    expect(toggle().getAttribute("aria-checked")).toBe(String(from === "OPEN"))
    expect(screen.getByText(before)).toBeTruthy()
    await click(toggle())
    await advance(1_000)
    expect(mock.calls.filter((call) => call.method === "PUT").map((call) => call.body)).toEqual([{ status: to }])
    expect(screen.getByText(after)).toBeTruthy()
    expect(toggle().disabled).toBe(false)
    const cached = client.getQueriesData<RestaurantView>({ queryKey: ["merchant-restaurant", 42] }).map(([, data]) => data?.version)
    expect(cached).toEqual([4])
  })

  it.each([
    [failure(409, "RESTAURANT_STATE_INVALID"), "Quán được duyệt rồi mới nhận đơn được."],
    [{ networkError: true } as const, "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."],
  ])("lỗi: giữ trạng thái cũ, báo ở đầu nội dung (%#)", async (reply, text) => {
    await renderMerchant(PROFILE, [profile(ok(restaurantView({ operatingStatus: "PAUSED" }))), put(reply)])
    await click(toggle())
    expect(within(screen.getByRole("main")).getByRole("alert").textContent).toContain(text)
    expect(toggle().getAttribute("aria-checked")).toBe("false")
    expect(toggle().disabled).toBe(false)
  })

  it.each(["PENDING", "REJECTED"] as const)("quán %s: không có công tắc", async (approvalStatus) => {
    await renderMerchant(PROFILE, [profile(ok(restaurantView({ approvalStatus, operatingStatus: "PAUSED" })))])
    expect(screen.queryByRole("switch")).toBeNull()
  })

  it("chưa có hồ sơ (404): không công tắc, không báo lỗi", async () => {
    await renderMerchant(PROFILE, [profile(failure(404, "RESTAURANT_NOT_FOUND"))])
    expect(screen.queryByRole("switch")).toBeNull()
    expect(screen.queryByText("Chưa tải được trạng thái nhận đơn")).toBeNull()
  })

  it("tải lỗi: câu báo và 'Tải lại'", async () => {
    await renderMerchant(PROFILE, [profile((_request, nth) => (nth === 1 ? failure(503, "DOWN") : ok(restaurantView())))])
    expect(screen.getByText("Chưa tải được trạng thái nhận đơn")).toBeTruthy()
    await click(screen.getByRole("button", { name: "Tải lại" }))
    expect(toggle()).toBeTruthy()
  })

  it("hồ sơ: không hỏi định kỳ, không tải lại khi đổi trang; tab hiện lại thì tải", async () => {
    const { mock, router } = await renderMerchant("/nha-hang/don-hang")
    await advance(20_000)
    await act(() => router.navigate(PROFILE))
    await act(() => router.navigate("/nha-hang/don-hang"))
    await advance(50)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(1)
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(2)
  })
})
