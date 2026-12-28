import { focusManager } from "@tanstack/react-query"
import { act, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { detail, summary } from "@/features/merchant-orders/testData"
import { restaurantView } from "@/features/merchant-restaurant/testData"
import {
  advance,
  click,
  failure,
  IN_PROGRESS_URL,
  ok,
  orderUrl,
  page,
  PENDING_URL,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
  wait,
} from "@/test/merchantHarness"
import type { Reply, Scenario } from "@/test/mockAdapter"

const LIST = "/nha-hang/don-hang"
const WORKING = "/nha-hang/don-hang?the=dang-xu-ly"

const pending = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: PENDING_URL, respond })
const working = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: IN_PROGRESS_URL, respond })
const restaurant = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: RESTAURANT_URL, respond })
const post = (id: number, step: string, respond: Scenario["respond"]): Scenario => ({ method: "POST", url: `${orderUrl(id)}/${step}`, respond })

const tab = (name: RegExp) => screen.getByRole("button", { name })
const card = (code: string) => screen.getByRole("heading", { name: code }).closest("article") as HTMLElement
const posts = (calls: Array<{ method: string; url: string }>) => calls.filter((call) => call.method === "POST").map((call) => call.url)

beforeEach(startMerchantSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopMerchantSession()
})

describe("hai thẻ và địa chỉ trang", () => {
  it("hỏi cả hai danh sách, số đếm lấy từ totalElements, cỡ trang 20", async () => {
    const { requests } = await renderMerchant(LIST, [
      pending(page([summary(1, "PENDING_CONFIRMATION")], { totalElements: 3 })),
      working(page([summary(2, "CONFIRMED")], { totalElements: 24, totalPages: 2 })),
    ])
    expect(tab(/^Chờ xác nhận/).textContent).toBe("Chờ xác nhận (3)")
    expect(tab(/^Đang xử lý/).textContent).toBe("Đang xử lý (24)")
    expect(tab(/^Chờ xác nhận/).getAttribute("aria-pressed")).toBe("true")
    const lists = requests.filter((request) => request.url.includes("/merchant/orders/"))
    expect(lists.map((request) => request.params)).toEqual([{ page: 0, size: 20 }, { page: 0, size: 20 }])
  })

  it("chưa có dữ liệu thì không ghi số, có khung xương", async () => {
    const never = () => new Promise<Reply>(() => {})
    await renderMerchant(LIST, [pending(never), working(never)])
    expect(tab(/^Chờ xác nhận/).textContent).toBe("Chờ xác nhận")
    expect(tab(/^Đang xử lý/).textContent).toBe("Đang xử lý")
    expect(screen.getByRole("status", { name: "Đang tải đơn" })).toBeTruthy()
  })

  it("?the=dang-xu-ly&trang=2: thẻ thứ hai ở trang 2, thẻ đang ẩn dùng trang đầu", async () => {
    const { requests } = await renderMerchant(`${WORKING}&trang=2`, [working(page([summary(2, "CONFIRMED")], { totalElements: 21, totalPages: 2 }))])
    expect(tab(/^Đang xử lý/).getAttribute("aria-pressed")).toBe("true")
    expect(requests.find((request) => request.url === IN_PROGRESS_URL)?.params).toEqual({ page: 1, size: 20 })
    expect(requests.find((request) => request.url === PENDING_URL)?.params).toEqual({ page: 0, size: 20 })
    expect(screen.getByRole("button", { name: "Trang 2" }).getAttribute("aria-current")).toBe("page")
  })

  it("bấm thẻ đổi địa chỉ và về trang 1", async () => {
    const { router } = await renderMerchant(`${LIST}?trang=2`, [pending(page([summary(1, "PENDING_CONFIRMATION")], { totalPages: 2 }))])
    await click(tab(/^Đang xử lý/))
    expect(router.state.location.search).toBe("?the=dang-xu-ly")
  })

  it("trang hiện tại không còn đơn: tự chuyển (replace) về trang cuối", async () => {
    // Trang 3 (đã hết đơn) hỏi trước; trang 2 hỏi sau khi chuyển.
    const harness = await renderMerchant(`${WORKING}&trang=3`, [
      working((_request, nth) => page(nth === 1 ? [] : [summary(9, "CONFIRMED")], { totalElements: 21, totalPages: 2 })),
    ])
    await advance(50)
    expect(harness.router.state.location.search).toBe("?the=dang-xu-ly&trang=2")
    expect(harness.router.state.historyAction).toBe("REPLACE")
    expect(harness.requests.filter((request) => request.url === IN_PROGRESS_URL).map((request) => request.params.page)).toEqual([2, 1])
    expect(card("DH9")).toBeTruthy()
    expect(screen.queryByText("Không có đơn nào đang xử lý")).toBeNull()
  })

  it("trống ở từng thẻ", async () => {
    await renderMerchant(LIST)
    expect(screen.getByText("Chưa có đơn nào chờ xác nhận")).toBeTruthy()
    await click(tab(/^Đang xử lý/))
    expect(screen.getByText("Không có đơn nào đang xử lý")).toBeTruthy()
  })
})

describe("thẻ Chờ xác nhận", () => {
  it("nội dung một đơn và liên kết sang chi tiết", async () => {
    await renderMerchant(LIST, [
      pending(
        page([
          summary(1, "PENDING_CONFIRMATION", { paymentMethod: "VNPAY", confirmRemainingSeconds: 250, itemCount: 3 }),
          summary(2, "PENDING_CONFIRMATION"),
        ])
      ),
    ])
    const first = within(card("DH1"))
    expect(first.getByText("28/12/2026 11:52 · 3 món")).toBeTruthy()
    expect(first.getByText("Khách 1")).toBeTruthy()
    expect(first.getByText("Còn 04:10")).toBeTruthy()
    expect(first.getByText("105.000₫")).toBeTruthy()
    expect(first.getByText("VNPay")).toBeTruthy()
    expect(first.getByRole("link", { name: /Xem và xác nhận/ }).getAttribute("href")).toBe("/nha-hang/don-hang/1")
    expect(within(card("DH2")).getByText("COD")).toBeTruthy()
  })

  it("qua mốc 2 phút thì cả thẻ đổi kiểu, không cần dữ liệu mới", async () => {
    await renderMerchant(LIST, [pending(page([summary(1, "PENDING_CONFIRMATION", { confirmRemainingSeconds: 122 })]))])
    expect(card("DH1").className).not.toContain("bg-action-tint")
    expect(screen.getByRole("timer").className).toContain("bg-tone-warning")
    await advance(3_000)
    expect(card("DH1").className).toContain("bg-action-tint")
    expect(card("DH1").className).toContain("border-action")
    expect(screen.getByRole("timer").className).toContain("bg-tone-danger")
  })

  it("nhiều đơn cùng gấp thì cùng đỏ", async () => {
    await renderMerchant(LIST, [
      pending(page([30, 110, 400].map((seconds, i) => summary(i + 1, "PENDING_CONFIRMATION", { confirmRemainingSeconds: seconds })))),
    ])
    expect(["DH1", "DH2", "DH3"].map((code) => card(code).className.includes("bg-action-tint"))).toEqual([true, true, false])
  })

  it("về 0: đổi chữ, nút vẫn dùng được", async () => {
    await renderMerchant(LIST, [pending(page([summary(1, "PENDING_CONFIRMATION", { confirmRemainingSeconds: 0 })]))])
    expect(screen.getByText("Đã quá hạn, sắp tự hủy")).toBeTruthy()
    expect(screen.getByRole("link", { name: /Xem và xác nhận/ })).toBeTruthy()
  })

  it("đổi thẻ qua lại khi máy chủ không trả lời được: đồng hồ không nhảy lên", async () => {
    await renderMerchant(LIST, [
      pending((_request, nth) => (nth === 1 ? page([summary(1, "PENDING_CONFIRMATION", { confirmRemainingSeconds: 300 })]) : failure(503, "DOWN"))),
    ])
    await advance(60_000)
    expect(screen.getByText(/^Còn (04:00|03:59)$/)).toBeTruthy()
    await click(tab(/^Đang xử lý/))
    await advance(10_000)
    await click(tab(/^Chờ xác nhận/))
    expect(screen.getByText(/^Còn (03:50|03:49)$/)).toBeTruthy()
  })
})

describe("hỏi lại định kỳ và lỗi", () => {
  it("5 giây một lần cho cả hai danh sách; tab ẩn thì ngừng, hiện lại thì hỏi ngay", async () => {
    const { mock } = await renderMerchant(LIST)
    const counts = () => [mock.count("GET", PENDING_URL), mock.count("GET", IN_PROGRESS_URL)]
    expect(counts()).toEqual([1, 1])
    await advance(5_000)
    expect(counts()).toEqual([2, 2])
    act(() => focusManager.setFocused(false))
    await advance(20_000)
    expect(counts()).toEqual([2, 2])
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(counts()).toEqual([3, 3])
  })

  it("lỗi khi chưa có dữ liệu: báo lỗi và 'Thử lại'", async () => {
    await renderMerchant(LIST, [pending((_request, nth) => (nth === 1 ? { networkError: true } : page([summary(1, "PENDING_CONFIRMATION")])))])
    expect(screen.getByRole("alert").textContent).toContain("Không tải được đơn")
    await click(screen.getByRole("button", { name: "Thử lại" }))
    expect(card("DH1")).toBeTruthy()
  })

  it("lỗi khi đã có dữ liệu: giữ dữ liệu cũ, báo nhỏ", async () => {
    await renderMerchant(LIST, [pending((_request, nth) => (nth === 1 ? page([summary(1, "PENDING_CONFIRMATION")]) : failure(503, "DOWN")))])
    await advance(5_100)
    expect(card("DH1")).toBeTruthy()
    expect(screen.getByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeTruthy()
  })
})

describe("trạng thái quán", () => {
  it("chưa có hồ sơ (404): thẻ thay danh sách, nút tới Hồ sơ quán", async () => {
    await renderMerchant(LIST, [restaurant(failure(404, "RESTAURANT_NOT_FOUND"))])
    expect(screen.getByText("Bạn chưa khai hồ sơ quán")).toBeTruthy()
    expect(screen.getByText("Khai hồ sơ và được duyệt thì quán mới bán được.")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Tới Hồ sơ quán" }).getAttribute("href")).toBe("/nha-hang/ho-so")
    expect(screen.queryByText("Chưa có đơn nào chờ xác nhận")).toBeNull()
  })

  it("PENDING: thẻ thay danh sách", async () => {
    await renderMerchant(LIST, [restaurant(ok(restaurantView({ approvalStatus: "PENDING", operatingStatus: "PAUSED" })))])
    expect(screen.getByText("Hồ sơ đang chờ duyệt")).toBeTruthy()
    expect(screen.getByText("Quản trị viên duyệt xong thì quán mới bán được.")).toBeTruthy()
    expect(screen.queryByRole("button", { name: /^Chờ xác nhận/ })).toBeNull()
  })

  it("REJECTED kèm reviewNote", async () => {
    await renderMerchant(LIST, [
      restaurant(ok(restaurantView({ approvalStatus: "REJECTED", operatingStatus: "PAUSED", reviewNote: "Địa chỉ không khớp giấy phép" }))),
    ])
    expect(screen.getByText("Hồ sơ bị từ chối")).toBeTruthy()
    expect(screen.getByText(/Địa chỉ không khớp giấy phép/)).toBeTruthy()
  })

  it("PAUSED: có dòng báo, danh sách vẫn hiện", async () => {
    await renderMerchant(LIST, [
      restaurant(ok(restaurantView({ operatingStatus: "PAUSED" }))),
      pending(page([summary(1, "PENDING_CONFIRMATION")])),
    ])
    expect(screen.getByText("Quán đang tạm ngưng nhận đơn. Đơn đã có vẫn cần xử lý.")).toBeTruthy()
    expect(card("DH1")).toBeTruthy()
  })

  it("lỗi khác khi tải hồ sơ: vẫn hiện danh sách đơn", async () => {
    await renderMerchant(LIST, [restaurant(failure(503, "DOWN")), pending(page([summary(1, "PENDING_CONFIRMATION")]))])
    expect(card("DH1")).toBeTruthy()
  })
})

describe("thẻ Đang xử lý: đổi trạng thái", () => {
  it.each([
    ["CONFIRMED", "Bắt đầu chuẩn bị", "start-preparing", "PREPARING"],
    ["PREPARING", "Giao hàng", "start-delivering", "DELIVERING"],
  ] as const)("%s: '%s' gọi %s ngay, không thân", async (from, label, step, to) => {
    let status: typeof from | typeof to = from
    const { mock } = await renderMerchant(WORKING, [
      working(() => page([summary(7, status)])),
      post(7, step, () => {
        status = to
        return ok(detail(7, to))
      }),
    ])
    await click(within(card("DH7")).getByRole("button", { name: new RegExp(label) }))
    expect(posts(mock.calls)).toEqual([`${orderUrl(7)}/${step}`])
    expect(mock.calls.find((call) => call.method === "POST")?.body).toBeUndefined()
  })

  it("bấm đúp: một yêu cầu, không nhảy bước; nút bước sau khóa thêm 1 giây", async () => {
    let status: "CONFIRMED" | "PREPARING" = "CONFIRMED"
    const { mock } = await renderMerchant(WORKING, [
      working(() => page([summary(7, status)])),
      post(7, "start-preparing", () => {
        status = "PREPARING"
        return ok(detail(7, "PREPARING"))
      }),
      post(7, "start-delivering", ok(detail(7, "DELIVERING"))),
    ])
    const button = within(card("DH7")).getByRole("button", { name: /Bắt đầu chuẩn bị/ })
    act(() => {
      button.click()
      button.click()
    })
    await advance(50)
    const next = () => within(card("DH7")).getByRole<HTMLButtonElement>("button", { name: /Giao hàng/ })
    expect(next().disabled).toBe(true)
    await click(next())
    expect(posts(mock.calls)).toEqual([`${orderUrl(7)}/start-preparing`])
    await advance(1_000)
    expect(next().disabled).toBe(false)
  })

  it("'Hoàn tất': chưa xác nhận thì không có POST; xong thì báo và có 'Xem đơn'", async () => {
    let done = false
    const { mock } = await renderMerchant(WORKING, [
      working(() => page(done ? [] : [summary(7, "DELIVERING")])),
      post(7, "complete", () => {
        done = true
        return ok(detail(7, "COMPLETED"))
      }),
    ])
    await click(within(card("DH7")).getByRole("button", { name: /Hoàn tất/ }))
    const dialog = within(screen.getByRole("alertdialog"))
    expect(dialog.getByText("Chỉ bấm khi khách đã nhận món và quán đã thu đủ 105.000₫. Không thể hoàn tác.")).toBeTruthy()
    expect(dialog.getByRole("button", { name: "Hoàn tất" }).getAttribute("data-variant")).toBe("default")
    expect(posts(mock.calls)).toEqual([])
    await click(dialog.getByRole("button", { name: "Hoàn tất" }))
    expect(posts(mock.calls)).toEqual([`${orderUrl(7)}/complete`])
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.getByText("Đã hoàn tất đơn DH7")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem đơn" }).getAttribute("href")).toBe("/nha-hang/don-hang/7")
    expect(screen.queryByRole("heading", { name: "DH7" })).toBeNull()
  })

  it("'Hoàn tất' đơn VNPay không nói tới thu tiền", async () => {
    await renderMerchant(WORKING, [working(page([summary(7, "DELIVERING", { paymentMethod: "VNPAY" })]))])
    await click(within(card("DH7")).getByRole("button", { name: /Hoàn tất/ }))
    expect(screen.getByText("Chỉ bấm khi khách đã nhận món. Không thể hoàn tác.")).toBeTruthy()
  })

  it.each([
    [{ details: { currentStatus: "CANCELLED" } }, "Đơn này đã bị hủy nên không thao tác được nữa."],
    [{}, "Đơn vừa đổi trạng thái."],
  ])("409 %o: câu thông tin, tải lại danh sách, không tự gửi lại", async (extra, text) => {
    const { mock } = await renderMerchant(WORKING, [
      working(page([summary(7, "CONFIRMED")])),
      post(7, "start-preparing", failure(409, "INVALID_STATUS_TRANSITION", extra)),
    ])
    const before = mock.count("GET", IN_PROGRESS_URL)
    await click(within(card("DH7")).getByRole("button", { name: /Bắt đầu chuẩn bị/ }))
    expect(screen.getByText(text).closest('[data-slot="alert"]')?.getAttribute("role")).toBe("status")
    expect(mock.count("GET", IN_PROGRESS_URL)).toBe(before + 1)
    expect(posts(mock.calls)).toHaveLength(1)
  })

  it("thông báo và dòng lỗi cập nhật nằm ngoài luồng của danh sách: không đẩy nút của đơn khác vào dưới con trỏ", async () => {
    await renderMerchant(WORKING, [
      working((_request, nth) => (nth < 3 ? page([summary(7, "CONFIRMED")]) : failure(503, "DOWN"))),
      post(7, "start-preparing", failure(409, "INVALID_STATUS_TRANSITION")),
    ])
    const list = card("DH7").closest("ul")!
    const above = () => Array.from(list.parentElement!.children).indexOf(list)
    const sections = list.parentElement!.parentElement!.children.length
    const position = above()
    await click(within(card("DH7")).getByRole("button", { name: /Bắt đầu chuẩn bị/ }))
    expect(screen.getByRole("list", { name: "Nhóm đơn" }).parentElement!.textContent).toContain("Đơn vừa đổi trạng thái.")
    await advance(5_100)
    expect(screen.getByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeTruthy()
    expect(above()).toBe(position)
    expect(list.parentElement!.parentElement!.children.length).toBe(sections)
  })

  it("mất mạng: câu lỗi, tải lại danh sách, nút dùng lại được ngay", async () => {
    const { mock } = await renderMerchant(WORKING, [
      working(page([summary(7, "CONFIRMED")])),
      post(7, "start-preparing", { networkError: true }),
    ])
    await click(within(card("DH7")).getByRole("button", { name: /Bắt đầu chuẩn bị/ }))
    expect(screen.getByRole("alert").textContent).toContain("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")
    expect(mock.count("GET", IN_PROGRESS_URL)).toBe(2)
    expect(within(card("DH7")).getByRole<HTMLButtonElement>("button", { name: /Bắt đầu chuẩn bị/ }).disabled).toBe(false)
  })

  it("lượt hỏi cũ về muộn không đưa nút cũ trở lại", async () => {
    let status: "CONFIRMED" | "PREPARING" = "CONFIRMED"
    await renderMerchant(WORKING, [
      working(async (_request, nth) => {
        const seen = status
        if (nth === 2) await wait(3_000)
        return page([summary(7, seen)])
      }),
      post(7, "start-preparing", () => {
        status = "PREPARING"
        return ok(detail(7, "PREPARING"))
      }),
    ])
    await advance(5_000) // lượt hỏi thứ hai đang chạy, mang trạng thái cũ
    await click(within(card("DH7")).getByRole("button", { name: /Bắt đầu chuẩn bị/ }))
    await advance(3_500)
    expect(within(card("DH7")).queryByRole("button", { name: /Bắt đầu chuẩn bị/ })).toBeNull()
    expect(within(card("DH7")).getByRole("button", { name: /Giao hàng/ })).toBeTruthy()
  })
})
