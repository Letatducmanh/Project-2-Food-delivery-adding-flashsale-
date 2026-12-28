import { focusManager } from "@tanstack/react-query"
import { act, cleanup, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi, type MockInstance } from "vitest"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { dish } from "@/features/merchant-flash-sale/testData"
import { categories } from "@/features/merchant-menu-categories/testData"
import { restaurantView } from "@/features/merchant-restaurant/testData"
import {
  advance,
  CATEGORIES_URL,
  click,
  DISHES_URL,
  failure,
  liveObjectUrls,
  ok,
  page,
  privateImageUrl,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
  wait,
} from "@/test/merchantHarness"
import type { Reply, Scenario } from "@/test/mockAdapter"

const LIST = "/nha-hang/mon-an"
const list = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: DISHES_URL, respond })
const on = (method: string, path: string, respond: Scenario["respond"]): Scenario => ({ method, url: DISHES_URL + path, respond })
const never = () => new Promise<Reply>(() => {})
const reply = (content: MerchantDish[], extra: Record<string, number> = {}) => page(content, { size: 10, ...extra })

const PHO = dish(31, { name: "Phở gà", price: 45000, version: 2, categoryId: 1, categoryName: "Món chính" })
const REJECTED = dish(33, { name: "Nước sấu đá", price: 22000, version: 5, approvalStatus: "REJECTED", reviewNote: "Ảnh món không rõ" })

const row = (name: string) => within(screen.getByLabelText(`Xóa ${name}`).closest("tr") as HTMLElement)
const button = (name: string) => screen.getByRole<HTMLButtonElement>("button", { name })
const toggle = (name: string) => screen.getByRole<HTMLButtonElement>("switch", { name: `Còn món: ${name}` })
const dialog = () => within(screen.getByRole("dialog"))
const confirmation = () => within(screen.getByRole("alertdialog"))
const bodies = (mock: { calls: Array<{ method: string; body: unknown }> }, method = "PUT") => mock.calls.filter((call) => call.method === method).map((call) => call.body)
const type = (element: HTMLElement, value: string) => fireEvent.change(element, { target: { value } })

beforeEach(startMerchantSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopMerchantSession()
})

describe("bảng món", () => {
  it("tiêu đề, hai nút và bảng sáu cột", async () => {
    await renderMerchant(LIST, [list(reply([PHO]))])
    expect(screen.getByRole("heading", { name: "Món ăn", level: 1 })).toBeTruthy()
    expect(screen.getByText("Món mới hoặc món vừa sửa phải được quản trị viên duyệt trước khi khách nhìn thấy.")).toBeTruthy()
    expect(button("Quản lý danh mục").disabled).toBe(false)
    expect(screen.getByRole("link", { name: "Thêm món" }).getAttribute("href")).toBe("/nha-hang/mon-an/them")
    const headers = within(screen.getByRole("table")).getAllByRole("columnheader")
    expect(headers.map((th) => [th.textContent, th.getAttribute("scope")])).toEqual(
      ["Món", "Danh mục", "Giá", "Trạng thái duyệt", "Còn món", "Thao tác"].map((name) => [name, "col"])
    )
    expect(row("Phở gà").getByText("45.000₫")).toBeTruthy()
    expect(row("Phở gà").getByText("Món chính")).toBeTruthy()
  })

  it.each([
    ["PENDING", "Chờ duyệt", null, true],
    ["APPROVED", "Đã duyệt", null, false],
    ["REJECTED", "Bị từ chối", "Ảnh món không rõ", false],
    ["REMOVED", "Đã bị gỡ", "Vi phạm quy định", true],
  ] as const)("món %s: nhãn, lý do, thao tác bị khóa thì nút vẫn hiện; xóa luôn bấm được", async (approvalStatus, label, reviewNote, locked) => {
    await renderMerchant(LIST, [list(reply([dish(31, { name: "Phở gà", approvalStatus, reviewNote })]))])
    const cells = row("Phở gà")
    expect(cells.getByText(label)).toBeTruthy()
    expect(cells.queryByText(/^Lý do:/)?.textContent ?? null).toBe(reviewNote && `Lý do: ${reviewNote}`)
    expect(cells.getByText("Chưa có danh mục")).toBeTruthy()
    expect(button("Đổi giá Phở gà").disabled).toBe(locked)
    expect(button("Đổi danh mục Phở gà").disabled).toBe(locked)
    expect(toggle("Phở gà").disabled).toBe(locked)
    if (locked) expect(button("Sửa Phở gà").disabled).toBe(true)
    else expect(screen.getByRole("link", { name: "Sửa Phở gà" }).getAttribute("href")).toBe("/nha-hang/mon-an/31/sua")
    expect(button("Xóa Phở gà").disabled).toBe(false)
  })

  it("công tắc hiện đúng giá trị ở mọi trạng thái; tắt thì ghi 'Hết món'", async () => {
    await renderMerchant(LIST, [
      list(reply([dish(1, { name: "A", approvalStatus: "PENDING" }), dish(2, { name: "B", approvalStatus: "PENDING", available: false }), dish(3, { name: "C", available: false })])),
    ])
    expect(["A", "B", "C"].map((name) => toggle(name).getAttribute("aria-checked"))).toEqual(["true", "false", "false"])
    expect(["A", "B", "C"].map((name) => row(name).queryByText("Hết món") !== null)).toEqual([false, true, true])
  })
})

describe("ảnh món", () => {
  it("món đã duyệt dùng ảnh công khai, không gọi đường có đăng nhập; món khác tải kèm token", async () => {
    const { mock } = await renderMerchant(LIST, [list(reply([PHO, REJECTED]))])
    expect(row("Phở gà").getByRole("img").getAttribute("src")).toMatch(/\/api\/restaurant-service\/dishes\/31\/image$/)
    expect(row("Nước sấu đá").getByRole("img").getAttribute("src")).toMatch(/^blob:/)
    expect(mock.calls.filter((call) => privateImageUrl().test(call.url)).map((call) => call.url)).toEqual([`${DISHES_URL}/33/image`])
  })

  it("hỏi lại danh sách không tải lại ảnh; món gửi duyệt lại thì tải ảnh mới và thu hồi địa chỉ cũ; rời trang thu hồi hết", async () => {
    const { mock } = await renderMerchant(LIST, [
      list((_request, nth) => reply([nth < 3 ? REJECTED : { ...REJECTED, approvalStatus: "PENDING", submittedAt: "2026-12-28T05:00:00Z" }])),
    ])
    const images = () => mock.calls.filter((call) => privateImageUrl().test(call.url)).length
    const first = row("Nước sấu đá").getByRole("img").getAttribute("src")
    await advance(15_000)
    expect(images()).toBe(1)
    await advance(15_000)
    expect(images()).toBe(2)
    const second = row("Nước sấu đá").getByRole("img").getAttribute("src")
    expect(second).not.toBe(first)
    expect(liveObjectUrls()).toEqual([second])
    cleanup()
    expect(liveObjectUrls()).toEqual([])
  })

  it("tải ảnh lỗi: khung thay thế, không báo lỗi ra trang", async () => {
    await renderMerchant(LIST, [{ method: "GET", url: privateImageUrl(), respond: failure(500, "IMAGE_FILE_MISSING") }, list(reply([REJECTED]))])
    const image = row("Nước sấu đá").getByRole("img")
    expect([image.tagName, image.getAttribute("aria-label")]).toEqual(["DIV", "Nước sấu đá"])
    expect(screen.queryByRole("alert")).toBeNull()
  })
})

describe("trống, lỗi, chưa dùng được", () => {
  it("chưa có món", async () => {
    await renderMerchant(LIST)
    expect(screen.getByText("Quán chưa có món nào")).toBeTruthy()
    expect(screen.getAllByRole("link", { name: "Thêm món" })).toHaveLength(2)
    expect(screen.queryByRole("table")).toBeNull()
  })

  it("đang tải", async () => {
    await renderMerchant(LIST, [list(never)])
    expect(screen.getByRole("status", { name: "Đang tải món" })).toBeTruthy()
  })

  it("lỗi: thẻ lỗi, bấm 'Thử lại' thì tải lại", async () => {
    await renderMerchant(LIST, [list((_request, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : reply([PHO])))])
    expect(screen.getByRole("heading", { name: "Không tải được món" })).toBeTruthy()
    await click(button("Thử lại"))
    expect(row("Phở gà")).toBeTruthy()
  })

  it("hỏi lại bị lỗi: giữ bảng, chỉ báo nhỏ", async () => {
    await renderMerchant(LIST, [list((_request, nth) => (nth === 1 ? reply([PHO]) : failure(500, "INTERNAL_ERROR")))])
    await advance(15_000)
    expect(row("Phở gà")).toBeTruthy()
    expect(screen.getByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeTruthy()
  })

  it.each([
    ["chưa có hồ sơ", failure(404, "RESTAURANT_NOT_FOUND")],
    ["chờ duyệt", ok(restaurantView({ approvalStatus: "PENDING" }))],
    ["bị từ chối", ok(restaurantView({ approvalStatus: "REJECTED", reviewNote: "Thiếu giấy tờ" }))],
  ])("quán %s: thẻ trạng thái quán thay bảng và hai nút", async (_name, respond) => {
    await renderMerchant(LIST, [{ method: "GET", url: RESTAURANT_URL, respond }, list(failure(409, "RESTAURANT_STATE_INVALID"))])
    expect(screen.getByRole("heading", { name: "Món ăn", level: 1 })).toBeTruthy()
    expect(screen.queryByText("Không tải được món")).toBeNull()
    expect(screen.queryByRole("link", { name: "Thêm món" })).toBeNull()
    expect(screen.queryByRole("button", { name: "Quản lý danh mục" })).toBeNull()
  })
})

describe("chưa đủ căn cứ để kết luận", () => {
  it.each<[string, Reply]>([
    ["trống", page([])],
    ["lỗi", failure(500, "INTERNAL_ERROR")],
  ])("hồ sơ quán chưa tải xong mà danh sách %s: còn khung xương", async (_name, respond) => {
    await renderMerchant(LIST, [{ method: "GET", url: RESTAURANT_URL, respond: never }, list(respond)])
    expect(screen.getByRole("status", { name: "Đang tải món" })).toBeTruthy()
    expect(screen.queryByText("Quán chưa có món nào")).toBeNull()
    expect(screen.queryByText("Không tải được món")).toBeNull()
  })

  it("đang lỗi mà nhịp hỏi lại tự chạy: giữ thẻ lỗi, không nháy về khung xương", async () => {
    const { mock } = await renderMerchant(LIST, [list((_request, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : never()))])
    await advance(15_000)
    expect(mock.count("GET", DISHES_URL)).toBe(2)
    expect(screen.getByRole("heading", { name: "Không tải được món" })).toBeTruthy()
    expect(screen.queryByRole("status", { name: "Đang tải món" })).toBeNull()
  })
})

describe("phân trang và hỏi lại", () => {
  it("?trang=2 hỏi trang 1 của API, 10 món mỗi trang; 'Sửa' nhớ trang đang đứng", async () => {
    const { requests } = await renderMerchant(`${LIST}?trang=2`, [list(reply([PHO], { totalElements: 11, totalPages: 2 }))])
    expect(requests.find((request) => request.url === DISHES_URL)?.params).toEqual({ page: 1, size: 10 })
    expect(screen.getByRole("link", { name: "Sửa Phở gà" }).getAttribute("href")).toBe("/nha-hang/mon-an/31/sua?trang=2")
    expect(button("Trang 1")).toBeTruthy()
  })

  it("trang quá cuối: tự chuyển (replace) về trang cuối", async () => {
    const { router } = await renderMerchant(`${LIST}?trang=9`, [
      list((_request, nth) => reply(nth === 1 ? [] : [PHO], { totalElements: 11, totalPages: 2 })),
    ])
    await advance(20)
    expect(router.state.location.search).toBe("?trang=2")
    expect(router.state.historyAction).toBe("REPLACE")
    expect(row("Phở gà")).toBeTruthy()
  })

  it("mỗi 15 giây hỏi lại một lần", async () => {
    const { mock } = await renderMerchant(LIST, [list(reply([PHO]))])
    await advance(14_900)
    expect(mock.count("GET", DISHES_URL)).toBe(1)
    await advance(200)
    expect(mock.count("GET", DISHES_URL)).toBe(2)
    act(() => focusManager.setFocused(false))
    await advance(30_000)
    expect(mock.count("GET", DISHES_URL)).toBe(2)
  })
})

describe("đổi giá", () => {
  const open = (name = "Phở gà") => click(button(`Đổi giá ${name}`))
  const priceBox = () => dialog().getByLabelText<HTMLInputElement>("Giá món (đồng)")
  const saveButton = () => dialog().getByRole<HTMLButtonElement>("button", { name: "Lưu" })

  it("món đã duyệt: gửi version và giá, bảng nhận kết quả ngay, lần sau dùng version mới", async () => {
    let current = PHO
    const { mock } = await renderMerchant(LIST, [
      on("PUT", "/31/price", ({ body }) => {
        current = { ...current, version: current.version + 1, price: (body as { price: number }).price }
        return ok(current)
      }),
      list(() => reply([current])),
    ])
    await open()
    expect(dialog().getByText("Giá mới có hiệu lực ngay.")).toBeTruthy()
    expect(priceBox().value).toBe("45.000")
    expect(saveButton().disabled).toBe(true)
    type(priceBox(), "50.000")
    await click(saveButton())
    expect(screen.queryByRole("dialog")).toBeNull()
    expect(row("Phở gà").getByText("50.000₫")).toBeTruthy()

    await open()
    type(priceBox(), "52000")
    await click(saveButton())
    expect(bodies(mock)).toEqual([
      { version: 2, price: 50000 },
      { version: 3, price: 52000 },
    ])
  })

  it("món bị từ chối: nhắc quay về chờ duyệt; lưu xong khóa nút và con trỏ không rơi mất", async () => {
    const saved: MerchantDish = { ...REJECTED, version: 6, price: 20000, approvalStatus: "PENDING", reviewNote: null }
    await renderMerchant(LIST, [on("PUT", "/33/price", ok(saved)), list((_request, nth) => reply([nth === 1 ? REJECTED : saved]))])
    await open("Nước sấu đá")
    expect(dialog().getByText("Lưu xong món sẽ quay về chờ duyệt.")).toBeTruthy()
    type(priceBox(), "20000")
    await click(saveButton())
    expect(row("Nước sấu đá").getByText("Chờ duyệt")).toBeTruthy()
    expect(button("Đổi giá Nước sấu đá").disabled).toBe(true)
    await advance(20)
    expect(document.activeElement).toBe(screen.getByRole("link", { name: "Thêm món" }))
  })

  it("giá sai: báo dưới ô, không gửi", async () => {
    const { mock } = await renderMerchant(LIST, [list(reply([PHO]))])
    await open()
    type(priceBox(), "10.000.001")
    await click(saveButton())
    expect(dialog().getByRole("alert").textContent).toBe("Giá món phải từ 1₫ đến 10.000.000₫")
    await advance(20)
    expect(document.activeElement).toBe(priceBox())
    expect(bodies(mock)).toEqual([])
  })

  it("bấm đúp chỉ gửi một lần; đang gửi thì không đóng được", async () => {
    const { mock } = await renderMerchant(LIST, [on("PUT", "/31/price", never), list(reply([PHO]))])
    await open()
    type(priceBox(), "50000")
    const save = saveButton()
    act(() => {
      save.click()
      save.click()
    })
    await advance(20)
    expect(bodies(mock)).toHaveLength(1)
    fireEvent.keyDown(document.activeElement ?? document.body, { key: "Escape" })
    await advance(20)
    expect(screen.getByRole("dialog")).toBeTruthy()
  })

  it("STALE_VERSION: tải lại món, giữ giá đang nhập, lần sau dùng version mới", async () => {
    const fresh = { ...PHO, version: 9, price: 47000 }
    const { mock } = await renderMerchant(LIST, [
      on("PUT", "/31/price", (_request, nth) => (nth === 1 ? failure(409, "STALE_VERSION") : ok({ ...fresh, version: 10, price: 50000 }))),
      on("GET", "/31", ok(fresh)),
      list(reply([PHO])),
    ])
    await open()
    type(priceBox(), "50000")
    await click(saveButton())
    expect(dialog().getByText("Món vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa.")).toBeTruthy()
    expect(dialog().getByText(/47\.000₫/)).toBeTruthy()
    expect(priceBox().value).toBe("50000")
    await click(saveButton())
    expect(bodies(mock)).toEqual([
      { version: 2, price: 50000 },
      { version: 9, price: 50000 },
    ])
    expect(screen.queryByRole("dialog")).toBeNull()
  })

  it("STALE_VERSION mà món đã về chờ duyệt: đóng hộp thoại và báo kèm tên món", async () => {
    await renderMerchant(LIST, [
      on("PUT", "/31/price", failure(409, "STALE_VERSION")),
      on("GET", "/31", ok({ ...PHO, version: 9, approvalStatus: "PENDING" })),
      list(reply([PHO])),
    ])
    await open()
    type(priceBox(), "50000")
    await click(saveButton())
    expect(screen.queryByRole("dialog")).toBeNull()
    expect(screen.getByRole("alert").textContent).toBe("Phở gà: Món đang chờ duyệt nên chưa sửa được.")
  })

  it.each([
    [409, "DISH_LOCKED", "Món đang chờ duyệt nên chưa sửa được."],
    [409, "DISH_REMOVED", "Món đã bị gỡ nên không sửa được. Hãy tạo món mới."],
    [404, "DISH_NOT_FOUND", "Không tìm thấy món này. Món có thể đã bị xóa."],
  ])("%i %s: đóng hộp thoại, báo ở đầu trang, tải lại danh sách", async (status, code, text) => {
    const { mock } = await renderMerchant(LIST, [on("PUT", "/31/price", failure(status, code)), list(reply([PHO]))])
    await open()
    type(priceBox(), "50000")
    await click(saveButton())
    expect(screen.queryByRole("dialog")).toBeNull()
    expect(screen.getByRole("alert").textContent).toBe(`Phở gà: ${text}`)
    expect(mock.count("GET", DISHES_URL)).toBe(2)
  })

  it("mất mạng: giữ hộp thoại và giá đang nhập", async () => {
    await renderMerchant(LIST, [on("PUT", "/31/price", { networkError: true }), list(reply([PHO]))])
    await open()
    type(priceBox(), "50000")
    await click(saveButton())
    expect(dialog().getByRole("alert").textContent).toBe("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")
    expect(priceBox().value).toBe("50000")
    expect(saveButton().disabled).toBe(false)
  })

  it("lượt hỏi lại đọc trước khi lưu, về muộn: không ghi đè kết quả vừa lưu", async () => {
    const saved = { ...PHO, version: 3, price: 50000 }
    const { mock } = await renderMerchant(LIST, [
      on("PUT", "/31/price", async () => {
        await wait(1_000)
        return ok(saved)
      }),
      list(async (_request, nth) => {
        if (nth === 1) return reply([PHO])
        if (nth === 2) {
          // Nhịp hỏi chen vào giữa lúc gửi: đọc bản cũ, về sau khi đã lưu xong.
          await wait(2_000)
          return reply([PHO])
        }
        return never()
      }),
    ])
    await open()
    type(priceBox(), "50000")
    await advance(14_500)
    fireEvent.click(saveButton())
    await advance(1_100)
    expect(row("Phở gà").getByText("50.000₫")).toBeTruthy()
    await advance(3_000)
    expect(mock.count("GET", DISHES_URL)).toBe(3)
    expect(row("Phở gà").getByText("50.000₫")).toBeTruthy()
  })

  it("mọi bản đệm có món đó nhận kết quả: trang khác, một món, danh sách đầy đủ của trang Flash Sale", async () => {
    const saved = { ...PHO, version: 3, price: 50000 }
    const { client } = await renderMerchant(LIST, [on("PUT", "/31/price", ok(saved)), list(reply([PHO]))])
    const key = ["merchant-dishes", 42]
    client.setQueryData([...key, "all"], [dish(1), PHO])
    client.setQueryData([...key, "dish", 31], PHO)
    await open()
    type(priceBox(), "50000")
    await click(saveButton())
    expect(client.getQueryData([...key, "all"])).toEqual([dish(1), saved])
    expect(client.getQueryData([...key, "dish", 31])).toEqual(saved)
    expect(client.getQueryState([...key, "all"])?.isInvalidated).toBe(true)
  })
})

describe("đổi danh mục", () => {
  const open = () => click(button("Đổi danh mục Phở gà"))
  const select = () => dialog().getByLabelText<HTMLSelectElement>("Danh mục")
  const saveButton = () => dialog().getByRole<HTMLButtonElement>("button", { name: "Lưu" })
  const menu: Scenario = { method: "GET", url: CATEGORIES_URL, respond: ok(categories("Món chính", "Đồ uống")) }

  it("chọn danh mục khác; bỏ danh mục thì gửi categoryId null", async () => {
    const { mock } = await renderMerchant(LIST, [menu, on("PUT", "/31/category", ok({ ...PHO, version: 3, categoryId: null, categoryName: null })), list((_r, nth) => (nth === 1 ? reply([PHO]) : never()))])
    await open()
    expect([...select().options].map((option) => option.textContent)).toEqual(["Chưa có danh mục", "Món chính", "Đồ uống"])
    expect(select().value).toBe("1")
    expect(saveButton().disabled).toBe(true)
    type(select(), "2")
    expect(saveButton().disabled).toBe(false)
    type(select(), "")
    await click(saveButton())
    expect(bodies(mock)).toEqual([{ version: 2, categoryId: null }])
    expect(row("Phở gà").getByText("Chưa có danh mục")).toBeTruthy()
  })

  it("danh mục vừa bị xóa: lỗi dưới ô, danh sách danh mục tải lại", async () => {
    const { mock } = await renderMerchant(LIST, [
      { ...menu, respond: (_request, nth) => ok(categories(...(nth === 1 ? ["Món chính", "Đồ uống"] : ["Món chính"]))) },
      on("PUT", "/31/category", failure(400, "VALIDATION_ERROR", { errors: [{ field: "categoryId", message: "Danh mục không tồn tại" }] })),
      list(reply([PHO])),
    ])
    await open()
    type(select(), "2")
    await click(saveButton())
    expect(dialog().getByRole("alert").textContent).toBe("Danh mục không tồn tại")
    expect(mock.count("GET", CATEGORIES_URL)).toBe(2)
    expect([...select().options].map((option) => option.textContent)).toEqual(["Danh mục không còn nữa", "Chưa có danh mục", "Món chính"])
  })

  it("không tải được danh mục: ô khóa, có 'Thử lại'", async () => {
    await renderMerchant(LIST, [{ ...menu, respond: (_request, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : ok(categories("Món chính"))) }, list(reply([PHO]))])
    await open()
    expect(select().disabled).toBe(true)
    expect(dialog().getByRole("alert").textContent).toBe("Chưa tải được danh mục.")
    await click(dialog().getByRole("button", { name: "Thử lại" }))
    expect(select().disabled).toBe(false)
  })
})

describe("còn món, hết món", () => {
  it("không đổi lạc quan, chỉ khóa món đang gửi, không gửi version", async () => {
    const { mock } = await renderMerchant(LIST, [
      on("PUT", "/31/availability", async () => {
        await wait(1_000)
        return ok({ ...PHO, version: 3, available: false })
      }),
      list((_r, nth) => (nth === 1 ? reply([PHO, REJECTED]) : never())),
    ])
    const control = toggle("Phở gà")
    act(() => {
      control.click()
      control.click()
    })
    await advance(20)
    expect([toggle("Phở gà").disabled, toggle("Phở gà").getAttribute("aria-checked")]).toEqual([true, "true"])
    expect(button("Đổi giá Phở gà").disabled).toBe(true)
    expect(toggle("Nước sấu đá").disabled).toBe(false)
    await advance(1_000)
    expect(toggle("Phở gà").getAttribute("aria-checked")).toBe("false")
    expect(row("Phở gà").getByText("Hết món")).toBeTruthy()
    expect(bodies(mock)).toEqual([{ available: false }])
  })

  it("ghi món không tải lại ảnh đã có", async () => {
    const { mock } = await renderMerchant(LIST, [on("PUT", "/31/availability", ok({ ...PHO, version: 3, available: false })), list(reply([PHO, REJECTED]))])
    const images = () => mock.calls.filter((call) => privateImageUrl().test(call.url)).length
    expect(images()).toBe(1)
    await click(toggle("Phở gà"))
    expect(mock.count("GET", DISHES_URL)).toBe(2)
    expect(images()).toBe(1)
  })

  it("lỗi: báo ở đầu trang kèm tên món, công tắc giữ nguyên, bấm lại được; đóng được câu báo", async () => {
    await renderMerchant(LIST, [on("PUT", "/31/availability", failure(409, "DISH_LOCKED")), list(reply([PHO]))])
    await click(toggle("Phở gà"))
    expect(screen.getByRole("alert").textContent).toBe("Phở gà: Món đang chờ duyệt nên chưa sửa được.")
    expect([toggle("Phở gà").disabled, toggle("Phở gà").getAttribute("aria-checked")]).toEqual([false, "true"])
    await click(button("Đóng thông báo"))
    expect(screen.queryByRole("alert")).toBeNull()
  })
})

describe("xóa món", () => {
  const open = (name = "Phở gà") => click(button(`Xóa ${name}`))
  const confirm = () => click(confirmation().getByRole("button", { name: "Xóa món" }))

  it("hỏi lại rồi xóa; món rời bảng, con trỏ về 'Thêm món'", async () => {
    const { mock } = await renderMerchant(LIST, [on("DELETE", "/31", { status: 204 }), list((_r, nth) => (nth === 1 ? reply([PHO, REJECTED]) : never()))])
    await open()
    expect(confirmation().getByText("Xóa Phở gà?")).toBeTruthy()
    expect(confirmation().getByText("Khách không còn thấy món này. Xóa rồi không khôi phục được.")).toBeTruthy()
    expect(mock.count("DELETE", "/31")).toBe(0)
    await confirm()
    expect(mock.count("DELETE", "/31")).toBe(1)
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.queryByText("Phở gà")).toBeNull()
    expect(row("Nước sấu đá")).toBeTruthy()
    await advance(20)
    expect(document.activeElement).toBe(screen.getByRole("link", { name: "Thêm món" }))
  })

  it("bấm đúp chỉ gửi một lần", async () => {
    const { mock } = await renderMerchant(LIST, [on("DELETE", "/31", never), list(reply([PHO]))])
    await open()
    const control = confirmation().getByRole("button", { name: "Xóa món" })
    act(() => {
      control.click()
      control.click()
    })
    await advance(20)
    expect(bodies(mock, "DELETE")).toHaveLength(1)
  })

  it("DISH_NOT_FOUND: coi như đã xóa, tải lại", async () => {
    const { mock } = await renderMerchant(LIST, [on("DELETE", "/31", failure(404, "DISH_NOT_FOUND")), list((_r, nth) => reply(nth === 1 ? [PHO, REJECTED] : [REJECTED]))])
    await open()
    await confirm()
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.queryByText("Phở gà")).toBeNull()
    expect(screen.queryByRole("alert")).toBeNull()
    expect(mock.count("GET", DISHES_URL)).toBe(2)
  })

  it("lỗi khác: giữ hộp thoại và báo trong đó", async () => {
    await renderMerchant(LIST, [on("DELETE", "/31", { timeout: true }), list(reply([PHO]))])
    await open()
    await confirm()
    expect(confirmation().getByRole("alert").textContent).toBe("Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả.")
  })

  it("xóa món cuối của trang cuối: về trang trước", async () => {
    let deleted = false
    const { router } = await renderMerchant(`${LIST}?trang=2`, [
      on("DELETE", "/31", () => {
        deleted = true
        return { status: 204 }
      }),
      list(() => (deleted ? reply([], { totalElements: 10, totalPages: 1 }) : reply([PHO], { totalElements: 11, totalPages: 2 }))),
    ])
    await open()
    await confirm()
    await advance(20)
    expect(router.state.location.search).toBe("")
  })
})

describe("hộp danh mục và hộp thoại của món mở trong cùng một lượt vào trang", () => {
  const menu: Scenario = { method: "GET", url: CATEGORIES_URL, respond: ok(categories("Món chính", "Đồ uống")) }
  const dialogs = () => [...document.querySelectorAll('[role="dialog"], [role="alertdialog"]')]
  /** React báo trùng `key` qua console rồi dựng thừa hộp thoại. */
  let consoleError: MockInstance<typeof console.error>
  const duplicateKeyWarnings = () => consoleError.mock.calls.filter(([message]) => String(message).includes("two children with the same key"))

  beforeEach(() => {
    consoleError = vi.spyOn(console, "error").mockImplementation(() => {})
  })
  afterEach(() => consoleError.mockRestore())

  async function openAndCloseCategories() {
    await click(button("Quản lý danh mục"))
    expect(dialogs()).toHaveLength(1)
    await click(dialog().getAllByRole("button", { name: "Đóng" })[0])
    expect(dialogs()).toHaveLength(0)
  }

  it("mở rồi đóng hộp danh mục, sau đó xóa món: không còn hộp thoại nào", async () => {
    const { mock } = await renderMerchant(LIST, [menu, on("DELETE", "/31", { status: 204 }), list((_r, nth) => (nth === 1 ? reply([PHO, REJECTED]) : never()))])
    await openAndCloseCategories()
    await click(button("Xóa Phở gà"))
    expect(dialogs()).toHaveLength(1)
    await click(confirmation().getByRole("button", { name: "Xóa món" }))
    expect(mock.count("DELETE", "/31")).toBe(1)
    expect(screen.queryByText("Phở gà")).toBeNull()
    expect(dialogs()).toHaveLength(0)
    expect(duplicateKeyWarnings()).toEqual([])
  })

  it.each([
    ["đổi giá", "Đổi giá Phở gà", "Giá món (đồng)", "50.000", "/31/price", { price: 50000 }],
    ["đổi danh mục", "Đổi danh mục Phở gà", "Danh mục", "2", "/31/category", { categoryId: 2, categoryName: "Đồ uống" }],
  ])("mở rồi đóng hộp danh mục, sau đó %s: không còn hộp thoại nào", async (_name, opener, label, value, path, change) => {
    const saved = { ...PHO, ...change, version: 3 }
    const { mock } = await renderMerchant(LIST, [menu, on("PUT", path, ok(saved)), list((_r, nth) => (nth === 1 ? reply([PHO]) : never()))])
    await openAndCloseCategories()
    await click(button(opener))
    expect(dialogs()).toHaveLength(1)
    type(dialog().getByLabelText(label), value)
    await click(dialog().getByRole("button", { name: "Lưu" }))
    expect(bodies(mock)).toHaveLength(1)
    expect(dialogs()).toHaveLength(0)
    expect(duplicateKeyWarnings()).toEqual([])
  })

  it("mở hộp thoại của món trước, rồi mở và đóng hộp danh mục: không còn hộp thoại nào", async () => {
    await renderMerchant(LIST, [menu, list(reply([PHO]))])
    await click(button("Đổi giá Phở gà"))
    expect(dialogs()).toHaveLength(1)
    await click(dialog().getByRole("button", { name: "Hủy" }))
    expect(dialogs()).toHaveLength(0)
    await openAndCloseCategories()
    expect(duplicateKeyWarnings()).toEqual([])
  })
})
