import { focusManager } from "@tanstack/react-query"
import { act, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { registration, session } from "@/features/merchant-flash-sale/testData"
import { restaurantView } from "@/features/merchant-restaurant/testData"
import {
  advance,
  click,
  failure,
  ok,
  OPEN_SESSIONS_URL,
  page,
  PUBLIC_SESSIONS_URL,
  REGISTRATIONS_URL,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
} from "@/test/merchantHarness"
import type { Reply, Scenario } from "@/test/mockAdapter"

const LIST = "/nha-hang/flash-sale"
const get = (url: string) => (respond: Scenario["respond"]): Scenario => ({ method: "GET", url, respond })
const sessions = get(OPEN_SESSIONS_URL)
const items = get(REGISTRATIONS_URL)
const published = get(PUBLIC_SESSIONS_URL)
const restaurant = get(RESTAURANT_URL)
const never = () => new Promise<Reply>(() => {})

const sessionBlock = () => within(screen.getByRole("region", { name: "Phiên đang nhận đăng ký" }))
const itemBlock = () => within(screen.getByRole("region", { name: "Món đã đăng ký" }))
const row = (name: string) => within(screen.getByText(name).closest("tr") as HTMLElement)

beforeEach(startMerchantSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopMerchantSession()
})

describe("phiên đang nhận đăng ký", () => {
  it("tên, huy hiệu, khung giờ và nút tới đúng phiên", async () => {
    await renderMerchant(LIST, [sessions(page([session(7, { name: "Flash Sale tối 18h" }), session(8, { name: "Flash Sale trưa 12h" })]))])
    expect(screen.getByRole("heading", { name: "Flash Sale", level: 1 })).toBeTruthy()
    const card = within(sessionBlock().getByText("Flash Sale tối 18h").closest("li") as HTMLElement)
    expect(card.getByText("Sắp diễn ra")).toBeTruthy()
    expect(card.getByText("18:00 – 19:00, 28/12/2026")).toBeTruthy()
    expect(card.getByRole("link", { name: "Đăng ký món vào Flash Sale tối 18h" }).getAttribute("href")).toBe("/nha-hang/flash-sale/dang-ky/7")
    expect(sessionBlock().getAllByRole("listitem")).toHaveLength(2)
  })

  it("không có phiên", async () => {
    await renderMerchant(LIST)
    expect(sessionBlock().getByText("Chưa có phiên nào nhận đăng ký")).toBeTruthy()
    expect(sessionBlock().getByText("Quản trị viên mở phiên mới thì phiên hiện ở đây.")).toBeTruthy()
  })
})

describe("món đã đăng ký", () => {
  it("bảng năm cột, đủ thông tin một dòng", async () => {
    await renderMerchant(LIST, [
      sessions(page([session(7, { name: "Flash Sale tối 18h" })])),
      items(page([registration(1, { dishName: "Cơm niêu cá kho tộ", imageUrl: "/api/restaurant-service/dishes/901/image", totalQuantity: 1200 })])),
    ])
    const headers = within(screen.getByRole("table")).getAllByRole("columnheader")
    expect(headers.map((th) => [th.textContent, th.getAttribute("scope")])).toEqual(
      ["Món", "Phiên", "Giá sale", "Số suất", "Trạng thái"].map((name) => [name, "col"])
    )
    const cells = row("Cơm niêu cá kho tộ")
    expect(cells.getByRole("img").getAttribute("src")).toMatch(/\/api\/restaurant-service\/dishes\/901\/image$/)
    expect(cells.getByText("Flash Sale tối 18h")).toBeTruthy()
    expect(cells.getByText("18:00 – 19:00, 28/12/2026")).toBeTruthy()
    expect(cells.getByText("45.000₫")).toBeTruthy()
    expect(cells.getByText(/65\.000₫/)).toBeTruthy()
    expect(cells.getByText("1.200 suất")).toBeTruthy()
    expect(cells.getByText("Tối đa 2 mỗi khách")).toBeTruthy()
    expect(cells.getByText("Chờ duyệt")).toBeTruthy()
    expect(cells.queryByRole("button")).toBeNull()
  })

  it("phần trăm giảm lấy từ máy chủ, không tự tính", async () => {
    await renderMerchant(LIST, [items(page([registration(1, { discountPercent: 77 })]))])
    expect(screen.getByRole("table").textContent).toContain("-77%")
  })

  it("dòng nhỏ dưới trạng thái: lý do từ chối và phiên đã hủy", async () => {
    await renderMerchant(LIST, [
      items(page([registration(1, { status: "REJECTED", sessionStatus: "CANCELLED", reviewNote: "Mức giảm quá thấp" })])),
    ])
    const cells = row("Món 901")
    expect(cells.getByText("Bị từ chối")).toBeTruthy()
    expect(cells.getByText("Lý do: Mức giảm quá thấp")).toBeTruthy()
    expect(cells.getByText("Phiên đã hủy nên món không được bán.")).toBeTruthy()
  })

  it("phiên đang mở lấy tên từ API công khai; phiên không biết tên ghi mã và giờ đăng ký", async () => {
    await renderMerchant(LIST, [
      published(
        ok({
          serverTime: "2026-12-28T05:10:00Z",
          sessions: [
            { sessionId: 5, name: "Flash Sale trưa 12h", startAt: "2026-12-28T05:00:00Z", endAt: "2026-12-28T06:00:00Z", status: "ACTIVE", itemsAvailable: true, items: [] },
          ],
        })
      ),
      items(page([registration(1, { sessionId: 5, sessionStatus: "ACTIVE" }), registration(2, { sessionId: 3, sessionStatus: "ENDED" })])),
    ])
    expect(row("Món 901").getByText("Flash Sale trưa 12h")).toBeTruthy()
    expect(row("Món 901").getByText("12:00 – 13:00, 28/12/2026")).toBeTruthy()
    expect(row("Món 902").getByText("Phiên #3")).toBeTruthy()
    expect(row("Món 902").getByText("Đã kết thúc")).toBeTruthy()
    expect(row("Món 902").getByText("Đăng ký lúc 27/12/2026 10:15")).toBeTruthy()
  })

  it("hai nguồn tên phiên đều lỗi: bảng vẫn hiện, chỉ thiếu tên", async () => {
    await renderMerchant(LIST, [sessions(failure(500, "INTERNAL_ERROR")), published(failure(500, "INTERNAL_ERROR")), items(page([registration(1)]))])
    expect(row("Món 901").getByText("Phiên #7")).toBeTruthy()
  })

  it("đang chờ tên phiên: chưa ghi mã phiên", async () => {
    await renderMerchant(LIST, [published(never), items(page([registration(1)]))])
    expect(row("Món 901").queryByText("Phiên #7")).toBeNull()
  })

  it("chưa đăng ký món nào", async () => {
    await renderMerchant(LIST)
    expect(itemBlock().getByText("Bạn chưa đăng ký món nào")).toBeTruthy()
    expect(screen.queryByRole("table")).toBeNull()
  })
})

describe("phân trang", () => {
  it("?trang=2 hỏi trang 1 của API; bấm trang 1 đổi địa chỉ", async () => {
    const { requests, router } = await renderMerchant(`${LIST}?trang=2`, [items(page([registration(1)], { totalElements: 21, totalPages: 2 }))])
    expect(requests.find((request) => request.url === REGISTRATIONS_URL)?.params).toEqual({ sessionId: undefined, page: 1, size: 20 })
    window.scrollTo = () => {}
    await click(screen.getByRole("button", { name: "Trang 1" }))
    expect(router.state.location.pathname + router.state.location.search).toBe(LIST)
  })

  it("trang quá cuối: tự chuyển (replace) về trang cuối", async () => {
    const { router } = await renderMerchant(`${LIST}?trang=5`, [
      items((_request, nth) => page(nth === 1 ? [] : [registration(9)], { totalElements: 21, totalPages: 2 })),
    ])
    await advance(20)
    expect(router.state.location.search).toBe("?trang=2")
    expect(router.state.historyAction).toBe("REPLACE")
    expect(screen.getByText("Món 909")).toBeTruthy()
  })
})

describe("hai khối độc lập", () => {
  it("phiên lỗi: bảng vẫn dùng được, 'Thử lại' tải lại đúng khối", async () => {
    const { mock } = await renderMerchant(LIST, [
      sessions((_request, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : page([session(7)]))),
      items(page([registration(1)])),
    ])
    expect(sessionBlock().getByRole("alert")).toBeTruthy()
    expect(screen.getByText("Món 901")).toBeTruthy()
    await click(sessionBlock().getByRole("button", { name: "Thử lại" }))
    expect(sessionBlock().getByText("Flash Sale phiên 7")).toBeTruthy()
    expect(mock.count("GET", REGISTRATIONS_URL)).toBe(1)
  })

  it("đăng ký lỗi: phiên vẫn dùng được", async () => {
    await renderMerchant(LIST, [
      sessions(page([session(7)])),
      items((_request, nth) => (nth === 1 ? { networkError: true } : page([registration(1)]))),
    ])
    expect(itemBlock().getByRole("alert")).toBeTruthy()
    expect(sessionBlock().getByRole("link", { name: /^Đăng ký món/ })).toBeTruthy()
    await click(itemBlock().getByRole("button", { name: "Thử lại" }))
    expect(screen.getByText("Món 901")).toBeTruthy()
  })

  it("đang tải: mỗi khối có khung xương riêng", async () => {
    await renderMerchant(LIST, [sessions(never), items(page([registration(1)]))])
    expect(sessionBlock().getByRole("status", { name: "Đang tải phiên" })).toBeTruthy()
    expect(screen.getByText("Món 901")).toBeTruthy()
  })
})

describe("hỏi lại", () => {
  it("mỗi 15 giây; tab ẩn thì ngừng, hiện lại thì hỏi ngay", async () => {
    const { mock } = await renderMerchant(LIST)
    const counts = () => [OPEN_SESSIONS_URL, REGISTRATIONS_URL].map((url) => mock.count("GET", url))
    expect(counts()).toEqual([1, 1])
    await advance(14_000)
    expect(counts()).toEqual([1, 1])
    await advance(1_500)
    expect(counts()).toEqual([2, 2])
    act(() => focusManager.setFocused(false))
    await advance(60_000)
    expect(counts()).toEqual([2, 2])
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(counts()).toEqual([3, 3])
  })

  it("hỏi lại lỗi: giữ dữ liệu cũ và nói chưa cập nhật được", async () => {
    await renderMerchant(LIST, [
      sessions((_request, nth) => (nth === 1 ? page([session(7)]) : failure(500, "INTERNAL_ERROR"))),
      items((_request, nth) => (nth === 1 ? page([registration(1)]) : failure(500, "INTERNAL_ERROR"))),
    ])
    expect(screen.queryByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeNull()
    await advance(15_500)
    expect(sessionBlock().getByRole("link", { name: /^Đăng ký món/ })).toBeTruthy()
    expect(screen.getByText("Món 901")).toBeTruthy()
    expect(screen.queryByRole("alert")).toBeNull()
    expect(screen.getByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeTruthy()
  })
})

describe("quán chưa dùng được", () => {
  it.each([
    ["chưa có hồ sơ", failure(404, "RESTAURANT_NOT_FOUND"), "Bạn chưa khai hồ sơ quán"],
    ["PENDING", ok(restaurantView({ approvalStatus: "PENDING" })), "Hồ sơ đang chờ duyệt"],
    ["REJECTED", ok(restaurantView({ approvalStatus: "REJECTED", reviewNote: "Ảnh mờ" })), "Lý do: Ảnh mờ"],
  ])("%s: thẻ trạng thái thay nội dung", async (_name, reply, text) => {
    await renderMerchant(LIST, [restaurant(reply)])
    expect(screen.getByRole("heading", { name: "Flash Sale", level: 1 })).toBeTruthy()
    expect(screen.getByText(text)).toBeTruthy()
    expect(screen.queryByRole("region", { name: "Món đã đăng ký" })).toBeNull()
  })

  it("chưa biết hồ sơ: chưa báo trống", async () => {
    await renderMerchant(LIST, [restaurant(never)])
    expect(screen.queryByText("Bạn chưa đăng ký món nào")).toBeNull()
    expect(screen.queryByText("Chưa có phiên nào nhận đăng ký")).toBeNull()
    expect(itemBlock().getByRole("status", { name: "Đang tải món đã đăng ký" })).toBeTruthy()
  })

  it("tải hồ sơ lỗi: vẫn hiện trang", async () => {
    await renderMerchant(LIST, [restaurant(failure(503, "DOWN")), sessions(page([session(7)]))])
    expect(sessionBlock().getByRole("link", { name: /^Đăng ký món/ })).toBeTruthy()
  })

  it("quán tạm ngưng nhận đơn: vẫn đăng ký được", async () => {
    await renderMerchant(LIST, [restaurant(ok(restaurantView({ operatingStatus: "PAUSED" }))), sessions(page([session(7)]))])
    expect(sessionBlock().getByRole("link", { name: /^Đăng ký món/ })).toBeTruthy()
  })
})
