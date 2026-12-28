import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { MenuCategory } from "@/features/merchant-menu-categories/api/types"
import { categories } from "@/features/merchant-menu-categories/testData"
import { advance, CATEGORIES_URL, click, DISHES_URL, failure, ok, renderMerchant, startMerchantSession, stopMerchantSession, wait } from "@/test/merchantHarness"
import type { Reply, Scenario } from "@/test/mockAdapter"

const MENU = categories("Cơm niêu", "Món thêm", "Đồ uống")
const get = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: CATEGORIES_URL, respond })
const on = (method: string, path: string, respond: Scenario["respond"]): Scenario => ({ method, url: CATEGORIES_URL + path, respond })
const never = () => new Promise<Reply>(() => {})

const dialog = () => within(screen.getByRole("dialog"))
const button = (name: string) => dialog().getByRole<HTMLButtonElement>("button", { name })
const names = () => dialog().getAllByRole("listitem").map((item) => item.getAttribute("aria-label"))
const newName = () => dialog().getByLabelText<HTMLInputElement>("Tên danh mục mới")
const editBox = () => dialog().getByLabelText<HTMLInputElement>("Tên mới của Món thêm")
const type = (element: HTMLElement, value: string) => fireEvent.change(element, { target: { value } })
const alerts = () => screen.queryAllByRole("alert", { hidden: true }).map((alert) => alert.textContent)
const escape = async () => {
  fireEvent.keyDown(document.activeElement ?? document.body, { key: "Escape" })
  await advance(20)
}
const confirmation = () => within(screen.getByRole("alertdialog"))
const dishReads = (mock: { count: (method: string, url: string) => number }) => mock.count("GET", DISHES_URL)

async function open(scenarios: Scenario[] = [get(ok(MENU))]) {
  const harness = await renderMerchant("/nha-hang/mon-an", scenarios)
  const opener = screen.getByRole("button", { name: "Quản lý danh mục" })
  opener.focus()
  await click(opener)
  return harness
}

beforeEach(startMerchantSession)
afterEach(stopMerchantSession)

describe("mở và đóng", () => {
  it("tiêu đề, danh sách theo thứ tự, dòng nhắc; đóng thì con trỏ về nút 'Quản lý danh mục'", async () => {
    await open()
    expect(screen.getByRole("dialog", { name: "Danh mục món" })).toBeTruthy()
    expect(dialog().getByText("Khách thấy thực đơn theo đúng thứ tự này.")).toBeTruthy()
    expect(names()).toEqual(["Cơm niêu", "Món thêm", "Đồ uống"])
    expect(dialog().getByText("Xóa danh mục không xóa món. Món sẽ chuyển sang chưa có danh mục.")).toBeTruthy()
    await escape()
    expect(screen.queryByRole("dialog")).toBeNull()
    await advance(20)
    expect(document.activeElement).toBe(screen.getByRole("button", { name: "Quản lý danh mục" }))
  })

  it("trống, đang tải, lỗi kèm 'Thử lại'", async () => {
    await open([get((_r, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : ok([])))])
    expect(dialog().getByText("Chưa tải được danh mục.")).toBeTruthy()
    await click(button("Thử lại"))
    expect(dialog().getByText("Chưa có danh mục nào")).toBeTruthy()
    expect(newName()).toBeTruthy()
  })

  it("đang tải: khung xương", async () => {
    await open([get(never)])
    expect(dialog().getByRole("status", { name: "Đang tải danh mục" })).toBeTruthy()
  })
})

describe("sắp xếp", () => {
  const order = (respond: Scenario["respond"]) => on("PUT", "/order", respond)
  const sorted = (ids: number[]): MenuCategory[] => ids.map((id, displayOrder) => ({ ...MENU[id - 1], displayOrder }))

  it("mép trên không lên được, mép dưới không xuống được", async () => {
    await open()
    expect([button("Chuyển Cơm niêu lên").disabled, button("Chuyển Cơm niêu xuống").disabled]).toEqual([true, false])
    expect([button("Chuyển Đồ uống lên").disabled, button("Chuyển Đồ uống xuống").disabled]).toEqual([false, true])
  })

  it("gửi đủ mã theo thứ tự mới, khóa mọi nút sắp xếp trong lúc gửi, không đổi lạc quan; con trỏ vẫn ở nút của danh mục vừa chuyển", async () => {
    let current = MENU
    const { mock } = await open([
      order(async ({ body }) => {
        await wait(500)
        current = sorted((body as { categoryIds: number[] }).categoryIds)
        return ok(current)
      }),
      get(() => ok(current)),
    ])
    const up = button("Chuyển Đồ uống lên")
    act(() => {
      up.focus()
      up.click()
      up.click()
    })
    await advance(20)
    const moves = () => dialog().getAllByRole<HTMLButtonElement>("button", { name: /^Chuyển/ })
    expect(moves().every((item) => item.disabled)).toBe(true)
    expect(names()).toEqual(["Cơm niêu", "Món thêm", "Đồ uống"])
    await advance(600)
    expect(mock.calls.filter((call) => call.method === "PUT").map((call) => call.body)).toEqual([{ categoryIds: [1, 3, 2] }])
    expect(names()).toEqual(["Cơm niêu", "Đồ uống", "Món thêm"])
    expect(document.activeElement).toBe(button("Chuyển Đồ uống lên"))

    // Lên tới mép: nút lên bị khóa nên con trỏ sang nút xuống.
    await click(button("Chuyển Đồ uống lên"))
    await advance(600)
    expect(names()).toEqual(["Đồ uống", "Cơm niêu", "Món thêm"])
    expect(document.activeElement).toBe(button("Chuyển Đồ uống xuống"))
  })

  it("CATEGORY_LIST_CHANGED: báo và hiện danh sách mới", async () => {
    await open([order(failure(409, "CATEGORY_LIST_CHANGED")), get((_r, nth) => ok(nth === 1 ? MENU : MENU.slice(0, 2)))])
    await click(button("Chuyển Đồ uống lên"))
    expect(alerts()).toEqual(["Danh mục vừa thay đổi ở nơi khác. Đã tải lại, hãy sắp xếp lại."])
    expect(names()).toEqual(["Cơm niêu", "Món thêm"])
  })
})

describe("thêm danh mục", () => {
  const add = () => click(button("Thêm"))

  it("gửi tên đã bỏ khoảng trắng, danh mục mới ở cuối, ô trống lại và giữ con trỏ", async () => {
    let current = MENU
    const { mock } = await open([
      on("POST", "", () => {
        current = [...MENU, { id: 9, name: "Tráng miệng", displayOrder: 3 }]
        return { status: 201, data: current[3] }
      }),
      get(() => ok(current)),
    ])
    type(newName(), "  Tráng miệng ")
    await add()
    await advance(20)
    expect(mock.calls.find((call) => call.method === "POST")?.body).toEqual({ name: "Tráng miệng" })
    expect(names()).toEqual(["Cơm niêu", "Món thêm", "Đồ uống", "Tráng miệng"])
    expect(newName().value).toBe("")
    expect(document.activeElement).toBe(newName())
  })

  it("bấm đúp chỉ gửi một lần; đang gửi thì khóa nút và không đóng được", async () => {
    const { mock } = await open([on("POST", "", never), get(ok(MENU))])
    type(newName(), "Tráng miệng")
    const control = button("Thêm")
    act(() => {
      control.click()
      control.click()
    })
    await advance(20)
    expect(mock.calls.filter((call) => call.method === "POST")).toHaveLength(1)
    expect(button("Chuyển Món thêm lên").disabled).toBe(true)
    await escape()
    expect(screen.getByRole("dialog")).toBeTruthy()
  })

  it.each([
    ["  ", "Nhập tên danh mục"],
    ["a".repeat(101), "Tên danh mục tối đa 100 ký tự"],
  ])("tên sai: lỗi dưới ô, không gửi (%#)", async (name, message) => {
    const { mock } = await open()
    type(newName(), name)
    await add()
    expect(alerts()).toEqual([message])
    expect(newName().getAttribute("aria-invalid")).toBe("true")
    expect(mock.calls.filter((call) => call.method === "POST")).toEqual([])
  })

  it("trùng tên: lỗi dưới ô thêm, giữ chữ đang nhập", async () => {
    await open([on("POST", "", failure(409, "CATEGORY_NAME_TAKEN", { errors: [{ field: "name", message: "x" }] })), get(ok(MENU))])
    type(newName(), "đồ uống")
    await add()
    await advance(20)
    expect(alerts()).toEqual(["Đã có danh mục tên này."])
    expect(newName().getAttribute("aria-invalid")).toBe("true")
    expect([newName().value, document.activeElement]).toEqual(["đồ uống", newName()])
  })

  it("mất mạng: báo trong hộp thoại, giữ chữ đang nhập", async () => {
    await open([on("POST", "", { networkError: true }), get(ok(MENU))])
    type(newName(), "Tráng miệng")
    await add()
    expect(alerts()).toEqual(["Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."])
    expect(newName().value).toBe("Tráng miệng")
  })
})

describe("đổi tên", () => {
  const start = () => click(button("Đổi tên Món thêm"))
  const rename = (respond: Scenario["respond"]) => on("PUT", "/2", respond)

  it("sửa tại chỗ, Enter lưu, tải lại món, con trỏ về nút đổi tên", async () => {
    let current = MENU
    const { mock } = await open([
      rename(({ body }) => {
        current = MENU.map((item) => (item.id === 2 ? { ...item, name: (body as { name: string }).name } : item))
        return ok(current[1])
      }),
      get(() => ok(current)),
    ])
    const before = dishReads(mock)
    await start()
    expect(document.activeElement).toBe(editBox())
    expect(editBox().value).toBe("Món thêm")
    type(editBox(), " Món gọi thêm ")
    fireEvent.submit(editBox().closest("form") as HTMLFormElement)
    await advance(20)
    expect(mock.calls.find((call) => call.method === "PUT")?.body).toEqual({ name: "Món gọi thêm" })
    expect(names()).toEqual(["Cơm niêu", "Món gọi thêm", "Đồ uống"])
    expect(dialog().queryByRole("button", { name: "Lưu" })).toBeNull()
    expect(document.activeElement).toBe(button("Đổi tên Món gọi thêm"))
    expect(dishReads(mock)).toBe(before + 1)
  })

  it("mỗi lúc một dòng", async () => {
    await open()
    await start()
    await click(button("Đổi tên Đồ uống"))
    expect(dialog().getAllByRole("textbox")).toHaveLength(2)
    expect(dialog().getByLabelText<HTMLInputElement>("Tên mới của Đồ uống").value).toBe("Đồ uống")
  })

  it("Esc hủy đổi tên mà không đóng hộp thoại; Esc lần nữa mới đóng", async () => {
    const { mock } = await open()
    await start()
    type(editBox(), "Khác")
    await escape()
    expect(screen.getByRole("dialog")).toBeTruthy()
    expect(names()).toEqual(["Cơm niêu", "Món thêm", "Đồ uống"])
    expect(dialog().queryByRole("button", { name: "Lưu" })).toBeNull()
    expect(document.activeElement).toBe(button("Đổi tên Món thêm"))
    expect(mock.calls.filter((call) => call.method === "PUT")).toEqual([])
    await escape()
    expect(screen.queryByRole("dialog")).toBeNull()
  })

  it("không đổi gì mà lưu: đóng ô, không gửi", async () => {
    const { mock } = await open()
    await start()
    await click(button("Lưu"))
    expect(dialog().queryByRole("button", { name: "Lưu" })).toBeNull()
    expect(mock.calls.filter((call) => call.method === "PUT")).toEqual([])
  })

  it("trùng tên: lỗi dưới ô đang đổi, giữ chữ", async () => {
    await open([rename(failure(409, "CATEGORY_NAME_TAKEN")), get(ok(MENU))])
    await start()
    type(editBox(), "Đồ uống")
    await click(button("Lưu"))
    await advance(20)
    expect(alerts()).toEqual(["Đã có danh mục tên này."])
    expect(editBox().getAttribute("aria-invalid")).toBe("true")
    expect(newName().getAttribute("aria-invalid")).toBeNull()
    expect([editBox().value, document.activeElement]).toEqual(["Đồ uống", editBox()])
  })

  it("danh mục không còn: báo, tải lại", async () => {
    await open([rename(failure(404, "CATEGORY_NOT_FOUND")), get((_r, nth) => ok(nth === 1 ? MENU : [MENU[0], MENU[2]]))])
    await start()
    type(editBox(), "Khác")
    await click(button("Lưu"))
    expect(alerts()).toEqual(["Danh mục này không còn nữa."])
    expect(names()).toEqual(["Cơm niêu", "Đồ uống"])
  })
})

describe("xóa", () => {
  const start = () => click(button("Xóa Món thêm"))
  const confirm = () => click(confirmation().getByRole("button", { name: "Xóa danh mục" }))

  it.each<[string, Reply]>([
    ["xóa được", { status: 204 }],
    ["đã bị xóa từ trước (CATEGORY_NOT_FOUND)", failure(404, "CATEGORY_NOT_FOUND")],
  ])("%s: hỏi lại, danh mục rời danh sách, tải lại món, hộp thoại danh mục còn mở", async (_name, reply) => {
    const { mock } = await open([on("DELETE", "/2", reply), get((_r, nth) => ok(nth === 1 ? MENU : [MENU[0], MENU[2]]))])
    const before = dishReads(mock)
    await start()
    expect(confirmation().getByText("Xóa danh mục Món thêm?")).toBeTruthy()
    expect(mock.count("DELETE", "/2")).toBe(0)
    await confirm()
    await advance(20)
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(names()).toEqual(["Cơm niêu", "Đồ uống"])
    expect(alerts()).toEqual([])
    expect(dishReads(mock)).toBe(before + 1)
    expect(document.activeElement).toBe(newName())
  })

  it("bấm đúp chỉ gửi một lần", async () => {
    const { mock } = await open([on("DELETE", "/2", never), get(ok(MENU))])
    await start()
    const control = confirmation().getByRole("button", { name: "Xóa danh mục" })
    act(() => {
      control.click()
      control.click()
    })
    await advance(20)
    expect(mock.calls.filter((call) => call.method === "DELETE")).toHaveLength(1)
  })

  it("lỗi: giữ hộp xác nhận và báo trong đó; Hủy thì con trỏ về nút xóa", async () => {
    await open([on("DELETE", "/2", { networkError: true }), get(ok(MENU))])
    await start()
    await confirm()
    expect(confirmation().getByRole("alert").textContent).toBe("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")
    await click(confirmation().getByRole("button", { name: "Hủy" }))
    await advance(20)
    expect(names()).toEqual(["Cơm niêu", "Món thêm", "Đồ uống"])
    expect(document.activeElement).toBe(button("Xóa Món thêm"))
  })
})
