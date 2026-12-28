import { focusManager, onlineManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { dish, registration, session } from "@/features/merchant-flash-sale/testData"
import { restaurantView } from "@/features/merchant-restaurant/testData"
import {
  advance,
  click,
  DISHES_URL,
  failure,
  ok,
  OPEN_SESSIONS_URL,
  page,
  REGISTRATIONS_URL,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
  wait,
  type Harness,
} from "@/test/merchantHarness"
import type { Reply, Scenario } from "@/test/mockAdapter"

const FORM = "/nha-hang/flash-sale/dang-ky/7"
const get = (url: string) => (respond: Scenario["respond"]): Scenario => ({ method: "GET", url, respond })
const sessions = get(OPEN_SESSIONS_URL)
const items = get(REGISTRATIONS_URL)
const dishes = get(DISHES_URL)
const post = (respond: Scenario["respond"]): Scenario => ({ method: "POST", url: REGISTRATIONS_URL, respond })

const SESSION = sessions(page([session(7, { name: "Flash Sale tối 18h" })]))
const MENU = [dish(901, { name: "Cơm niêu cá kho tộ", price: 65000 }), dish(902, { name: "Canh chua cá lóc", price: 45000 }), dish(903, { name: "Đậu hũ sốt cà chua", price: 35000 })]
const CREATED = { status: 201, data: registration(50, { dishId: 901, dishName: "Cơm niêu cá kho tộ" }) }

const RECORDED = "Đăng ký đã được ghi nhận từ lần gửi trước. Kiểm tra lại giá và số suất trong danh sách."
const CLOSED = "Phiên này không còn nhận đăng ký."

const field = (label: string) => screen.getByLabelText<HTMLInputElement>(label)
const radio = (name: RegExp) => screen.getByRole<HTMLInputElement>("radio", { name })
const submit = () => screen.getByRole<HTMLButtonElement>("button", { name: "Gửi đăng ký" })
const dialog = () => screen.queryByRole("alertdialog")
const posts = (harness: Harness) => harness.mock.calls.filter((call) => call.method === "POST")

function type(label: string, value: string) {
  fireEvent.change(field(label), { target: { value } })
  fireEvent.blur(field(label))
}

async function fill({ dishName = /Cơm niêu cá kho tộ/, price = "39000", quantity = "100", max = "2" } = {}) {
  await click(radio(dishName))
  type("Giá sale (đồng)", price)
  type("Tổng số suất", quantity)
  type("Tối đa mỗi khách", max)
  await advance(20)
}

/** Bấm "Gửi đăng ký" ở biểu mẫu rồi trong hộp thoại. */
async function send() {
  await click(submit())
  await click(within(dialog() as HTMLElement).getByRole("button", { name: "Gửi đăng ký" }))
  await advance(300)
}

const open = (scenarios: Scenario[] = []) => renderMerchant(FORM, [...scenarios, SESSION, dishes(page(MENU))])

beforeEach(startMerchantSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  onlineManager.setOnline(true)
  stopMerchantSession()
})

describe("mở trang", () => {
  it("tên phiên, khung giờ, đường quay lại; ô giá và số suất trống, tối đa mỗi khách là 1", async () => {
    await open()
    expect(screen.getByRole("heading", { name: "Đăng ký món", level: 1 })).toBeTruthy()
    expect(screen.getByText("Flash Sale tối 18h · 18:00 – 19:00, 28/12/2026")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Quay lại Flash Sale" }).getAttribute("href")).toBe("/nha-hang/flash-sale")
    expect([field("Giá sale (đồng)").value, field("Tổng số suất").value, field("Tối đa mỗi khách").value]).toEqual(["", "", "1"])
    expect(screen.getByText("Chọn món để xem giá gốc")).toBeTruthy()
    expect(screen.getByText("Gửi rồi thì không sửa hoặc rút lại được.")).toBeTruthy()
  })

  it.each(["abc", "0", "-1", "1.5", "99999999999999999999"])("mã phiên '%s': không tìm thấy, không gọi API", async (id) => {
    const { mock } = await renderMerchant(`/nha-hang/flash-sale/dang-ky/${id}`)
    expect(screen.getByText("Không tìm thấy phiên này")).toBeTruthy()
    expect([OPEN_SESSIONS_URL, DISHES_URL, REGISTRATIONS_URL].map((url) => mock.count("GET", url))).toEqual([0, 0, 0])
  })

  it("phiên không nhận đăng ký: thẻ báo và nút về, không có biểu mẫu", async () => {
    await renderMerchant(FORM, [sessions(page([session(8)])), dishes(page(MENU))])
    expect(screen.getByText("Phiên này không còn nhận đăng ký")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Về trang Flash Sale" }).getAttribute("href")).toBe("/nha-hang/flash-sale")
    expect(screen.queryByRole("radio")).toBeNull()
  })

  it.each([
    ["phiên", OPEN_SESSIONS_URL],
    ["món", DISHES_URL],
    ["đăng ký", REGISTRATIONS_URL],
  ])("tải %s lỗi lần đầu: thẻ lỗi, không hiện biểu mẫu thiếu dữ liệu; 'Thử lại' thì hiện", async (_name, url) => {
    const reply: Record<string, Reply> = {
      [OPEN_SESSIONS_URL]: page([session(7)]),
      [DISHES_URL]: page(MENU),
      [REGISTRATIONS_URL]: page([]),
    }
    await renderMerchant(FORM, [get(url)((_request, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : (reply[url] as Reply))), ...Object.entries(reply).map(([other, value]) => get(other)(value))])
    expect(screen.getByText("Không tải được trang đăng ký")).toBeTruthy()
    expect(screen.queryByRole("radio")).toBeNull()
    await click(screen.getByRole("button", { name: "Thử lại" }))
    expect(screen.getAllByRole("radio")).toHaveLength(3)
  })

  it("danh sách phiên trong bộ nhớ đệm cũ hơn phiên này: chờ tải lại, không báo phiên đóng", async () => {
    const { router } = await renderMerchant("/nha-hang/flash-sale", [
      sessions(async (_request, nth) => {
        if (nth === 1) return page([])
        await wait(1_000)
        return page([session(7)])
      }),
      dishes(page(MENU)),
    ])
    await act(() => router.navigate(FORM))
    await advance(100)
    expect(screen.queryByText("Phiên này không còn nhận đăng ký")).toBeNull()
    expect(screen.getByRole("status", { name: "Đang tải biểu mẫu" })).toBeTruthy()
    await advance(1_000)
    expect(screen.getAllByRole("radio")).toHaveLength(3)
  })

  it("quán chưa duyệt mà API món trả lỗi trước: không nháy thẻ lỗi", async () => {
    await open([
      get(RESTAURANT_URL)(async () => {
        await wait(1_000)
        return ok(restaurantView({ approvalStatus: "PENDING" }))
      }),
      dishes(failure(409, "RESTAURANT_STATE_INVALID")),
    ])
    expect(screen.queryByText("Không tải được trang đăng ký")).toBeNull()
    await advance(1_000)
    expect(screen.getByText("Hồ sơ đang chờ duyệt")).toBeTruthy()
  })

  it("quán chưa duyệt: thẻ trạng thái, không có biểu mẫu", async () => {
    await open([get(RESTAURANT_URL)(ok(restaurantView({ approvalStatus: "PENDING" })))])
    expect(screen.getByText("Hồ sơ đang chờ duyệt")).toBeTruthy()
    expect(screen.queryByRole("radio")).toBeNull()
  })

  it("tải hồ sơ quán lỗi: vẫn có biểu mẫu", async () => {
    await open([get(RESTAURANT_URL)(failure(503, "DOWN"))])
    expect(screen.getAllByRole("radio")).toHaveLength(3)
  })
})

describe("chọn món", () => {
  it("chỉ món đã duyệt; món hết vẫn chọn được; món đã đăng ký bị khóa và xếp cuối", async () => {
    await renderMerchant(FORM, [
      SESSION,
      dishes(
        page([
          dish(901, { name: "Cơm cá" }),
          dish(902, { name: "Cơm gà" }),
          dish(903, { name: "Canh chua", available: false }),
          dish(904, { name: "Trà tắc" }),
          dish(905, { name: "Món chờ duyệt", approvalStatus: "PENDING" }),
        ])
      ),
      items(page([registration(1, { dishId: 901, status: "REJECTED" }), registration(2, { dishId: 902 })])),
    ])
    const rows = within(screen.getByRole("group", { name: "Chọn món" })).getAllByRole("listitem")
    expect(rows.map((item) => item.textContent)).toEqual([
      "Canh chuaHết món59.000₫",
      "Trà tắc59.000₫",
      "Cơm cáĐã bị từ chối59.000₫",
      "Cơm gàĐã đăng ký59.000₫",
    ])
    expect(screen.getAllByRole("radio")).toHaveLength(2)
    await click(radio(/Canh chua/))
    expect(radio(/Canh chua/).checked).toBe(true)
  })

  it("hỏi đăng ký theo đúng phiên, tải tới trang cuối của món và đăng ký", async () => {
    const menu = Array.from({ length: 250 }, (_, index) => dish(1000 + index))
    const { requests } = await renderMerchant(FORM, [
      SESSION,
      dishes((_request, nth) => page(menu.slice((nth - 1) * 100, nth * 100), { totalElements: 250, totalPages: 3 })),
      items((_request, nth) => page(nth === 1 ? [registration(1, { dishId: 1000 })] : [registration(2, { dishId: 1001 })], { totalElements: 101, totalPages: 2 })),
    ])
    expect(requests.filter((request) => request.url === DISHES_URL).map((request) => request.params)).toEqual([0, 1, 2].map((n) => ({ page: n, size: 100 })))
    expect(requests.filter((request) => request.url === REGISTRATIONS_URL).map((request) => request.params)).toEqual([0, 1].map((n) => ({ sessionId: 7, page: n, size: 100 })))
    expect(screen.getAllByRole("radio")).toHaveLength(248)
  })

  it("trang món thứ hai lỗi: thẻ lỗi, không hiện danh sách thiếu", async () => {
    await renderMerchant(FORM, [SESSION, dishes((_request, nth) => (nth === 2 ? failure(500, "INTERNAL_ERROR") : page(MENU, { totalPages: 2 })))])
    expect(screen.getByText("Không tải được trang đăng ký")).toBeTruthy()
    expect(screen.queryByRole("radio")).toBeNull()
  })

  it.each([
    ["chưa có món được duyệt", [dish(901, { approvalStatus: "PENDING" })], [], "Quán chưa có món nào được duyệt"],
    ["mọi món đã đăng ký", [dish(901)], [registration(1, { dishId: 901 })], "Mọi món đã được đăng ký trong phiên này"],
  ])("%s: không có biểu mẫu bên phải", async (_name, menu, registered, text) => {
    await renderMerchant(FORM, [SESSION, dishes(page(menu)), items(page(registered))])
    expect(screen.getByText(text)).toBeTruthy()
    expect(screen.queryByLabelText("Giá sale (đồng)")).toBeNull()
    expect(screen.queryByRole("button", { name: "Gửi đăng ký" })).toBeNull()
  })
})

describe("kiểm tại chỗ", () => {
  it("gửi khi còn trống: lỗi từng ô, không mở hộp thoại", async () => {
    await open()
    await click(submit())
    expect(screen.getByText("Chọn một món")).toBeTruthy()
    expect(screen.getByText("Nhập giá sale")).toBeTruthy()
    expect(screen.getByText("Nhập tổng số suất")).toBeTruthy()
    expect(dialog()).toBeNull()
  })

  it("chọn món thì gợi ý giá gốc; đổi món thì kiểm lại giá đã nhập", async () => {
    await open()
    await click(radio(/Cơm niêu cá kho tộ/))
    expect(screen.getByText("Phải thấp hơn giá gốc 65.000₫")).toBeTruthy()
    expect(screen.queryByText("Nhập giá sale")).toBeNull()
    type("Giá sale (đồng)", "39000")
    await advance(20)
    expect(field("Giá sale (đồng)").value).toBe("39.000")
    await click(radio(/Đậu hũ sốt cà chua/))
    expect(screen.getByText("Giá sale phải thấp hơn giá gốc 35.000₫")).toBeTruthy()
    await click(radio(/Canh chua cá lóc/))
    expect(screen.queryByText(/Giá sale phải thấp hơn/)).toBeNull()
  })

  it("đổi tổng số suất thì kiểm lại 'Tối đa mỗi khách' nếu đã chạm", async () => {
    await open()
    await fill({ quantity: "10", max: "5" })
    type("Tổng số suất", "3")
    await advance(20)
    expect(screen.getByText("Không được vượt tổng số suất")).toBeTruthy()
    type("Tổng số suất", "5")
    await advance(20)
    expect(screen.queryByText("Không được vượt tổng số suất")).toBeNull()
  })
})

describe("gửi đăng ký", () => {
  it("chưa xác nhận thì không có POST; hộp thoại nêu đủ giá và số suất; 'Quay lại' giữ nội dung", async () => {
    const harness = await open()
    await fill()
    await click(submit())
    const box = within(dialog() as HTMLElement)
    expect(box.getByRole("heading", { name: "Đăng ký Cơm niêu cá kho tộ?" })).toBeTruthy()
    expect(box.getByText("Giá sale 39.000₫, giá gốc 65.000₫. 100 suất, tối đa 2 suất mỗi khách. Gửi rồi thì không sửa hoặc rút lại được.")).toBeTruthy()
    await click(box.getByRole("button", { name: "Quay lại" }))
    await advance(300)
    expect(dialog()).toBeNull()
    expect(posts(harness)).toEqual([])
    expect(field("Giá sale (đồng)").value).toBe("39.000")
  })

  it("thân POST đúng kiểu số; bấm đúp chỉ một yêu cầu", async () => {
    const harness = await open([
      post(async () => {
        await wait(1_000)
        return CREATED
      }),
    ])
    await fill()
    await click(submit())
    const confirm = within(dialog() as HTMLElement).getByRole("button", { name: "Gửi đăng ký" })
    fireEvent.click(confirm)
    fireEvent.click(confirm)
    await advance(1_500)
    expect(posts(harness).map((call) => call.body)).toEqual([{ sessionId: 7, dishId: 901, salePrice: 39000, totalQuantity: 100, maxPerCustomer: 2 }])
  })

  it("số suất gõ có dấu chấm ngăn nghìn: gửi đúng số", async () => {
    const harness = await open([post(CREATED)])
    await fill({ quantity: "1.000" })
    expect(field("Tổng số suất").value).toBe("1.000")
    await send()
    expect(posts(harness).map((call) => call.body)).toEqual([{ sessionId: 7, dishId: 901, salePrice: 39000, totalQuantity: 1000, maxPerCustomer: 2 }])
  })

  it("thành công: ở lại trang, khóa món ngay, xóa ô, báo kèm liên kết", async () => {
    // Lượt tải lại đăng ký sau khi gửi không về: món vẫn phải khóa nhờ phản hồi của POST.
    const { router, mock } = await open([
      items((_request, nth) => (nth === 1 ? page([]) : new Promise<Reply>(() => {}))),
      post(CREATED),
    ])
    await fill()
    await send()
    expect(dialog()).toBeNull()
    expect(router.state.location.pathname).toBe(FORM)
    expect(screen.getByText("Đã gửi đăng ký Cơm niêu cá kho tộ. Chờ quản trị viên duyệt.")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem món đã đăng ký" }).getAttribute("href")).toBe("/nha-hang/flash-sale")
    expect(screen.queryByRole("radio", { name: /Cơm niêu cá kho tộ/ })).toBeNull()
    expect(screen.getByText("Đã đăng ký")).toBeTruthy()
    expect(screen.getAllByRole<HTMLInputElement>("radio").some((input) => input.checked)).toBe(false)
    expect([field("Giá sale (đồng)").value, field("Tổng số suất").value, field("Tối đa mỗi khách").value]).toEqual(["", "", "1"])
    expect(screen.queryByText("Nhập giá sale")).toBeNull()
    expect([mock.count("GET", REGISTRATIONS_URL), mock.count("GET", DISHES_URL)]).toEqual([2, 2])
  })

  it("đăng ký xong món cuối cùng: biểu mẫu mất, câu báo còn", async () => {
    await renderMerchant(FORM, [
      SESSION,
      dishes(page([MENU[0]])),
      items((_request, nth) => page(nth === 1 ? [] : [CREATED.data])),
      post(CREATED),
    ])
    await fill()
    await send()
    expect(screen.getByText("Mọi món đã được đăng ký trong phiên này")).toBeTruthy()
    expect(screen.getByText("Đã gửi đăng ký Cơm niêu cá kho tộ. Chờ quản trị viên duyệt.")).toBeTruthy()
  })
})

describe("lỗi khi gửi", () => {
  it("lỗi theo ô: đóng hộp thoại, gắn vào ô, con trỏ vào ô, giữ nội dung; tải lại món để thấy giá mới", async () => {
    await open([
      dishes((_request, nth) => page([dish(901, { name: "Cơm niêu cá kho tộ", price: nth === 1 ? 65000 : 38000 })])),
      post(failure(400, "VALIDATION_ERROR", { errors: [{ field: "salePrice", message: "Giá sale phải nhỏ hơn giá gốc hiện tại của món" }] })),
    ])
    await fill()
    await send()
    expect(dialog()).toBeNull()
    expect(screen.getByText("Giá sale phải nhỏ hơn giá gốc hiện tại của món")).toBeTruthy()
    expect(document.activeElement).toBe(field("Giá sale (đồng)"))
    expect([field("Giá sale (đồng)").value, field("Tổng số suất").value, field("Tối đa mỗi khách").value]).toEqual(["39.000", "100", "2"])
    expect(radio(/Cơm niêu cá kho tộ/).checked).toBe(true)
    expect(screen.getByRole("group", { name: "Chọn món" }).textContent).toContain("38.000₫")
  })

  it("409 ITEM_ALREADY_REGISTERED: báo, tải lại đăng ký, món bị khóa", async () => {
    await open([
      items((_request, nth) => page(nth === 1 ? [] : [registration(1, { dishId: 901 })])),
      post(failure(409, "ITEM_ALREADY_REGISTERED")),
    ])
    await fill()
    await send()
    expect(dialog()).toBeNull()
    expect(screen.getByText("Món này đã được đăng ký trong phiên.")).toBeTruthy()
    expect(screen.queryByRole("radio", { name: /Cơm niêu cá kho tộ/ })).toBeNull()
  })

  it.each([
    [{ timeout: true } as Reply],
    [{ networkError: true } as Reply],
    [failure(500, "INTERNAL_ERROR")],
  ])("kết quả không rõ rồi 409: đã ghi nhận từ lần gửi trước (%#)", async (unclear) => {
    const harness = await open([
      items((_request, nth) => page(nth <= 2 ? [] : [registration(1, { dishId: 901 })])),
      post((_request, nth) => (nth === 1 ? unclear : failure(409, "ITEM_ALREADY_REGISTERED"))),
    ])
    await fill()
    await send()
    const box = within(dialog() as HTMLElement)
    expect(box.getByRole("alert")).toBeTruthy()
    expect(posts(harness)).toHaveLength(1)
    await click(box.getByRole("button", { name: "Gửi đăng ký" }))
    await advance(300)
    expect(posts(harness)).toHaveLength(2)
    expect(screen.getByText(RECORDED)).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem món đã đăng ký" })).toBeTruthy()
  })

  it("không rõ ở món này rồi 409 ở món khác: chỉ báo món đã được đăng ký", async () => {
    await open([post((_request, nth) => (nth === 1 ? { timeout: true } : failure(409, "ITEM_ALREADY_REGISTERED")))])
    await fill()
    await send()
    await click(within(dialog() as HTMLElement).getByRole("button", { name: "Quay lại" }))
    await advance(300)
    await fill({ dishName: /Canh chua cá lóc/ })
    await send()
    expect(screen.queryByText(RECORDED)).toBeNull()
    expect(screen.getByText("Món này đã được đăng ký trong phiên.")).toBeTruthy()
  })

  it("hết giờ chờ rồi thấy món trong danh sách: báo ngay, không bắt bấm lại", async () => {
    const harness = await open([
      items((_request, nth) => page(nth === 1 ? [] : [registration(1, { dishId: 901 })])),
      post({ timeout: true }),
    ])
    await fill()
    await send()
    expect(dialog()).toBeNull()
    expect(posts(harness)).toHaveLength(1)
    expect(screen.getByText(RECORDED)).toBeTruthy()
    expect(field("Giá sale (đồng)").value).toBe("")
  })

  it("trình duyệt ngoại tuyến: báo ngay, 'Quay lại' bấm được, có mạng lại không tự gửi", async () => {
    const harness = await open([post(() => (onlineManager.isOnline() ? CREATED : { networkError: true }))])
    await fill()
    act(() => onlineManager.setOnline(false))
    await send()
    const box = within(dialog() as HTMLElement)
    expect(box.getByText("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")).toBeTruthy()
    await click(box.getByRole("button", { name: "Quay lại" }))
    await advance(300)
    expect(dialog()).toBeNull()
    act(() => onlineManager.setOnline(true))
    await advance(20_000)
    expect(posts(harness)).toHaveLength(1)
    expect(field("Giá sale (đồng)").value).toBe("39.000")
  })

  it("DISH_NOT_FOUND: báo và tải lại món", async () => {
    await open([dishes((_request, nth) => page(nth === 1 ? MENU : MENU.slice(1))), post(failure(404, "DISH_NOT_FOUND"))])
    await fill()
    await send()
    expect(dialog()).toBeNull()
    expect(screen.getByText("Không đăng ký được món này. Món có thể vừa bị gỡ hoặc đang chờ duyệt lại.")).toBeTruthy()
    expect(screen.queryByText("Cơm niêu cá kho tộ")).toBeNull()
    expect(screen.getByText("Chọn món để xem giá gốc")).toBeTruthy()
    expect(field("Giá sale (đồng)").value).toBe("39.000")
  })

  it("503 RESTAURANT_SERVICE_UNAVAILABLE: lỗi nằm trong hộp thoại để bấm lại", async () => {
    await open([post(failure(503, "RESTAURANT_SERVICE_UNAVAILABLE"))])
    await fill()
    await send()
    expect(within(dialog() as HTMLElement).getByText("Chưa kiểm tra được món. Thử lại sau ít phút.")).toBeTruthy()
  })

  it.each([[404, "SESSION_NOT_FOUND"], [409, "SESSION_NOT_SCHEDULED"]])("%i %s: khóa nút, giữ nội dung", async (status, code) => {
    await open([post(failure(status, code))])
    await fill()
    await send()
    expect(dialog()).toBeNull()
    expect(screen.getByText(CLOSED)).toBeTruthy()
    expect(submit().disabled).toBe(true)
    expect(field("Giá sale (đồng)").value).toBe("39.000")
  })
})

describe("phiên đóng khi đang nhập", () => {
  const closing = sessions((_request, nth) => page(nth === 1 ? [session(7, { name: "Flash Sale tối 18h" })] : []))

  it("giữ tên phiên và nội dung đã nhập, báo, khóa nút", async () => {
    await open([closing])
    await fill()
    await advance(15_500)
    expect(screen.getByText(CLOSED)).toBeTruthy()
    expect(screen.getByText("Flash Sale tối 18h · 18:00 – 19:00, 28/12/2026")).toBeTruthy()
    expect([field("Giá sale (đồng)").value, field("Tổng số suất").value, field("Tối đa mỗi khách").value]).toEqual(["39.000", "100", "2"])
    expect(radio(/Cơm niêu cá kho tộ/).checked).toBe(true)
    expect(submit().disabled).toBe(true)
  })

  it("đang mở hộp thoại: hộp thoại đóng, không gửi được", async () => {
    const harness = await open([closing])
    await fill()
    await click(submit())
    await advance(15_500)
    expect(dialog()).toBeNull()
    expect(screen.getByText(CLOSED)).toBeTruthy()
    expect(posts(harness)).toEqual([])
  })

  it("hỏi phiên lỗi: giữ biểu mẫu, không báo phiên đóng; món và đăng ký không hỏi định kỳ", async () => {
    const { mock } = await open([sessions((_request, nth) => (nth === 1 ? page([session(7)]) : failure(500, "INTERNAL_ERROR")))])
    await fill()
    await advance(31_000)
    expect(mock.count("GET", OPEN_SESSIONS_URL)).toBe(3)
    expect([mock.count("GET", DISHES_URL), mock.count("GET", REGISTRATIONS_URL)]).toEqual([1, 1])
    expect(screen.queryByText(CLOSED)).toBeNull()
    expect(submit().disabled).toBe(false)
    expect(field("Giá sale (đồng)").value).toBe("39.000")
  })
})
