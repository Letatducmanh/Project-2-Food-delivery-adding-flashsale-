import { focusManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { AdminDishView } from "@/features/admin-dishes/api/types"
import { adminDish } from "@/test/adminData"
import {
  BY_RESTAURANT,
  DISHES,
  DISHES_URL,
  dishUrl,
  headerCount,
  newProfile,
  openRestaurant,
  PICKER_URL,
  renderAdmin,
  restaurantDishesUrl,
  restaurantUrl,
  startAdminSession,
  stopAdminSession,
  tabCount,
} from "@/test/adminHarness"
import { OTHER_ADMIN_ID } from "@/test/adminServer"
import { advance, click, failure, wait } from "@/test/merchantHarness"
import type { RecordedRequest, Reply, Scenario } from "@/test/mockAdapter"

beforeEach(startAdminSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const MOVED = "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."
const NETWORK = "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."
const OF_SEVEN = `${BY_RESTAURANT}&quan=7`

type Scenarios = (serve: (request: RecordedRequest) => Reply) => Scenario[]
const open = (entry: string, dishes: AdminDishView[], scenarios?: Scenarios) => renderAdmin(entry, [openRestaurant(7), openRestaurant(8)], scenarios, dishes)

/** Câu báo ở đầu trang. */
const alerts = () => [...document.querySelectorAll("main [data-slot=alert]")].map((alert) => alert.textContent)
const rows = () => screen.queryAllByRole("row").slice(1)
const cells = (row: HTMLElement) => within(row).getAllByRole("cell").map((cell) => cell.textContent)
const rowOf = (name: string) => rows().find((row) => within(row).queryByText(name, { selector: "[title]" }))
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const dialog = () => screen.queryByRole("alertdialog")
const inDialog = () => within(screen.getByRole("alertdialog"))
const reasonBox = () => screen.getByRole<HTMLTextAreaElement>("textbox", { name: /^Lý do gỡ/ })
const many = (count: number, make: (id: number) => AdminDishView) => Array.from({ length: count }, (_, index) => make(index + 1))
const approved = (id: number, overrides: Partial<AdminDishView> = {}) => adminDish(id, { approvalStatus: "APPROVED", reviewedBy: 5, ...overrides })
const address = (router: { state: { location: { pathname: string; search: string } } }) => router.state.location.pathname + router.state.location.search

async function remove(name: string, reason = "Sai nguồn gốc") {
  await click(button(`Gỡ món ${name}`))
  fireEvent.change(reasonBox(), { target: { value: reason } })
  await click(inDialog().getByRole("button", { name: "Gỡ món" }))
}

describe("khung và thẻ", () => {
  it("mục 'Món ăn' đứng sau 'Nhà hàng', có số món chờ; hai nút thẻ, chỉ 'Chờ duyệt' có số", async () => {
    await open(DISHES, [adminDish(1), adminDish(2), approved(3)])
    const links = within(screen.getByRole("navigation", { name: "Khu quản trị" })).getAllByRole("link")
    expect(links.map((link) => link.textContent)).toEqual(["Nhà hàng", "Món ăn2, 2 việc chờ", "Flash Sale", "Hoàn tiền"])
    expect(links[1].getAttribute("aria-current")).toBe("page")
    const tabs = within(screen.getByRole("list", { name: "Nhóm việc" })).getAllByRole("button")
    expect(tabs.map((tab) => tab.textContent)).toEqual(["Chờ duyệt (2)", "Món theo quán"])
    expect(tabs.map((tab) => tab.getAttribute("aria-pressed"))).toEqual(["true", "false"])
  })

  it("số món chờ có ở trang nhà hàng, chỉ hỏi tổng số", async () => {
    const { requests } = await renderAdmin("/quan-tri/nha-hang", [newProfile(1)], undefined, [adminDish(1)])
    expect(headerCount("Món ăn")).toBe(1)
    expect(headerCount("Nhà hàng")).toBe(1)
    expect(requests.filter(({ url }) => url === DISHES_URL).map(({ params }) => params)).toEqual([{ page: 0, size: 1 }])
  })
})

describe("chờ duyệt", () => {
  it("gửi trước nằm trên, đủ cột, tên quán là chữ thường, nút mang theo trang", async () => {
    await open(DISHES, [
      adminDish(1, { name: "Bún bò", submittedAt: "2026-12-28T02:00:00Z", requestType: "RESUBMISSION" }),
      adminDish(2, { name: "Phở gà", price: 55_000 }),
    ])
    expect(screen.getByText("Món gửi trước nằm trên cùng. Khách chỉ thấy món đã duyệt.")).toBeTruthy()
    expect(screen.getAllByRole("columnheader").map((cell) => cell.textContent)).toEqual(["Món", "Quán", "Giá", "Yêu cầu", "Gửi lúc", "Thao tác"])
    expect(rows().map(cells)).toEqual([
      ["Phở gà", "Quán 7", "55.000₫", "Món mới", "28/12/2026 08:12", "Xem món Phở gà"],
      ["Bún bò", "Quán 7", "69.000₫", "Gửi lại", "28/12/2026 09:00", "Xem món Bún bò"],
    ])
    expect(within(rows()[0]).getAllByRole("link").map((link) => link.getAttribute("href"))).toEqual([`${DISHES}/2`])
  })

  it("trống", async () => {
    await open(DISHES, [approved(1)])
    expect(screen.getByText("Không có món nào chờ duyệt")).toBeTruthy()
    expect(tabCount("Chờ duyệt")).toBe(0)
    expect(headerCount("Món ăn")).toBeNull()
  })

  it("đang tải, lỗi, 'Thử lại'", async () => {
    await open(DISHES, [adminDish(1)], (serve) => [
      {
        method: "GET",
        url: DISHES_URL,
        respond: async (request, nth) => {
          await wait(300)
          return nth === 1 ? failure(503, "DOWN") : serve(request)
        },
      },
    ])
    expect(screen.getByRole("status", { name: "Đang tải danh sách" })).toBeTruthy()
    await advance(300)
    expect(screen.getByText("Không tải được danh sách")).toBeTruthy()
    await click(button("Thử lại"))
    await advance(300)
    expect(rows()).toHaveLength(1)
  })

  it("phân trang; địa chỉ và liên kết mang theo trang", async () => {
    const { router, requests } = await open(DISHES, many(21, (id) => adminDish(id)))
    expect(rows()).toHaveLength(20)
    await click(button(/sau/i))
    await advance(20)
    expect(address(router)).toBe(`${DISHES}?trang=2`)
    expect(requests.at(-1)).toEqual({ url: DISHES_URL, params: { page: 1, size: 20 } })
    expect(within(rows()[0]).getByRole("link").getAttribute("href")).toBe(`${DISHES}/21?trang=2`)
  })

  it("trang vượt quá thì về trang cuối", async () => {
    const { router } = await open(`${DISHES}?trang=9`, many(21, (id) => adminDish(id)))
    await advance(20)
    expect(address(router)).toBe(`${DISHES}?trang=2`)
    expect(rows()).toHaveLength(1)
  })

  it("hỏi lại mỗi 15 giây; số ở thanh trên, nút thẻ và danh sách cùng đổi; tab ẩn thì ngừng", async () => {
    const { server, mock } = await open(DISHES, [adminDish(1)])
    server.dishes.push(adminDish(2))
    await advance(15_100)
    expect([headerCount("Món ăn"), tabCount("Chờ duyệt"), rows().length]).toEqual([2, 2, 2])
    act(() => focusManager.setFocused(false))
    const before = mock.count("GET", DISHES_URL)
    await advance(60_000)
    expect(mock.count("GET", DISHES_URL)).toBe(before)
  })

  it("lần hỏi lại lỗi: giữ danh sách và báo sẽ tự thử lại", async () => {
    await open(DISHES, [adminDish(1)], (serve) => [
      { method: "GET", url: DISHES_URL, respond: (request, nth) => (nth === 2 ? { networkError: true } : serve(request)) },
    ])
    await advance(15_100)
    expect(rows()).toHaveLength(1)
    expect(screen.getByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeTruthy()
    await advance(15_100)
    expect(screen.queryByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeNull()
  })
})

describe("chọn quán", () => {
  const search = () => screen.getByRole<HTMLInputElement>("searchbox", { name: "Tìm theo tên quán" })
  const submit = async (text: string) => {
    fireEvent.change(search(), { target: { value: text } })
    fireEvent.submit(screen.getByRole("search"))
    await advance(20)
  }

  it("để trống là mọi quán đã duyệt, kèm loại hình và nút 'Xem món'", async () => {
    const cuisines = [
      { id: 1, name: "Cơm", slug: "com", icon: "", position: 1 },
      { id: 2, name: "Đồ uống", slug: "nuoc", icon: "", position: 2 },
    ]
    const { requests } = await renderAdmin(BY_RESTAURANT, [{ ...openRestaurant(7), cuisines }, newProfile(9)])
    expect(screen.getByText("Tìm quán để xem món và gỡ món vi phạm.")).toBeTruthy()
    expect(rows().map(cells)).toEqual([["Quán 7", "Cơm, Đồ uống", "Xem món của Quán 7"]])
    expect(requests.filter(({ url }) => url === PICKER_URL).map(({ params }) => params)).toEqual([{ page: 0, size: 20 }])
    // Ở thẻ này hàng chờ chỉ cần tổng số.
    expect(requests.find(({ url }) => url === DISHES_URL)?.params).toEqual({ page: 0, size: 1 })
  })

  it("tìm theo tên: bỏ khoảng trắng thừa, lên địa chỉ, về trang 1", async () => {
    const { router, requests } = await open(`${BY_RESTAURANT}&trang=1`, [])
    await submit("  quán   8 ")
    expect(address(router)).toBe(`${BY_RESTAURANT}&q=qu%C3%A1n+8`)
    expect(requests.at(-1)).toEqual({ url: PICKER_URL, params: { q: "quán 8", page: 0, size: 20 } })
    expect(rows().map((row) => cells(row)[0])).toEqual(["Quán 8"])
    expect(search().value).toBe("quán 8")
    await submit("")
    expect(address(router)).toBe(BY_RESTAURANT)
    expect(rows()).toHaveLength(2)
  })

  it.each([
    ["b", "Nhập ít nhất 2 ký tự"],
    ["b".repeat(151), "Từ khóa tối đa 150 ký tự"],
  ])("từ khóa sai độ dài: báo tại ô, không gọi API", async (text, message) => {
    const { mock } = await open(BY_RESTAURANT, [])
    await submit(text)
    expect(screen.getByRole("alert").textContent).toBe(message)
    expect(search().getAttribute("aria-invalid")).toBe("true")
    expect(mock.count("GET", PICKER_URL)).toBe(1)
    fireEvent.change(search(), { target: { value: "bún" } })
    expect(screen.queryByRole("alert")).toBeNull()
  })

  it("không thấy quán", async () => {
    await open(`${BY_RESTAURANT}&q=khong-co`, [])
    expect(screen.getByText("Không tìm thấy quán nào")).toBeTruthy()
  })

  it("đổi từ khóa: không để kết quả cũ dưới từ khóa mới trong lúc tải", async () => {
    await open(BY_RESTAURANT, [], (serve) => [
      {
        method: "GET",
        url: PICKER_URL,
        respond: async (request, nth) => {
          if (nth > 1) await wait(500)
          return serve(request)
        },
      },
    ])
    expect(rows()).toHaveLength(2)
    await submit("quán 8")
    expect(rows()).toEqual([])
    expect(screen.getByRole("status", { name: "Đang tải danh sách" })).toBeTruthy()
    await advance(500)
    expect(rows()).toHaveLength(1)
  })

  it("chọn quán rồi 'Chọn quán khác': về đúng từ khóa, bỏ bộ lọc và trang của quán cũ", async () => {
    const { router } = await open(`${BY_RESTAURANT}&q=qu%C3%A1n`, many(21, (id) => approved(id)))
    await click(screen.getByRole("link", { name: "Xem món của Quán 7" }))
    await advance(20)
    expect(address(router)).toBe(`${OF_SEVEN}&q=qu%C3%A1n`)
    await click(button("Đã duyệt"))
    await advance(20)
    await click(button(/sau/i))
    await advance(20)
    expect(address(router)).toBe(`${OF_SEVEN}&trang-thai=da-duyet&q=qu%C3%A1n&trang=2`)
    await click(button("Chọn quán khác"))
    await advance(20)
    expect(address(router)).toBe(`${BY_RESTAURANT}&q=qu%C3%A1n`)
    expect(search().value).toBe("quán")
    await click(screen.getByRole("link", { name: "Xem món của Quán 8" }))
    await advance(20)
    expect(address(router)).toBe(`${BY_RESTAURANT}&quan=8&q=qu%C3%A1n`)
    expect(screen.getByText("Quán này chưa có món nào")).toBeTruthy()
  })
})

describe("món của một quán", () => {
  const four = () => [
    adminDish(1, { name: "Phở gà" }),
    approved(2, { name: "Bún bò", available: false }),
    adminDish(3, { name: "Chè", approvalStatus: "REJECTED" }),
    adminDish(4, { name: "Gỏi", approvalStatus: "REMOVED" }),
  ]

  it("đủ bốn trạng thái; chỉ món đã duyệt có nút gỡ, không có biểu tượng trong bảng", async () => {
    await open(OF_SEVEN, four())
    expect(screen.getByRole("heading", { level: 2, name: "Quán 7" })).toBeTruthy()
    expect(rows().map(cells)).toEqual([
      ["Phở gà", "69.000₫", "Chờ duyệt", "Còn món", "28/12/2026 08:12", "Xem Phở gà"],
      ["Bún bò", "69.000₫", "Đã duyệt", "Hết món", "28/12/2026 08:12", "Xem Bún bòGỡ món Bún bò"],
      ["Chè", "69.000₫", "Bị từ chối", "Còn món", "28/12/2026 08:12", "Xem Chè"],
      ["Gỏi", "69.000₫", "Đã bị gỡ", "Còn món", "28/12/2026 08:12", "Xem Gỏi"],
    ])
    expect(button("Gỡ món Bún bò").querySelector("svg")).toBeNull()
  })

  it.each([
    ["Tất cả", undefined, 4, ""],
    ["Chờ duyệt", "PENDING", 1, "&trang-thai=cho-duyet"],
    ["Đã duyệt", "APPROVED", 1, "&trang-thai=da-duyet"],
    ["Bị từ chối", "REJECTED", 1, "&trang-thai=bi-tu-choi"],
    ["Đã bị gỡ", "REMOVED", 1, "&trang-thai=da-go"],
  ])("lọc '%s'", async (label, status, count, query) => {
    const { router, requests } = await open(`${OF_SEVEN}&trang-thai=${status === undefined ? "da-go" : "x"}`, four())
    const filters = within(screen.getByRole("list", { name: "Lọc theo trạng thái" }))
    await click(filters.getByRole("button", { name: label }))
    await advance(20)
    expect(address(router)).toBe(OF_SEVEN + query)
    expect(rows()).toHaveLength(count)
    expect(requests.findLast(({ url }) => url === restaurantDishesUrl(7))?.params).toEqual({ ...(status && { status }), page: 0, size: 20 })
    expect(filters.getAllByRole("button").filter((control) => control.getAttribute("aria-pressed") === "true").map((control) => control.textContent)).toEqual([label])
  })

  it("đổi bộ lọc: không để món của bộ lọc cũ trong lúc tải; đổi trang thì giữ trang cũ", async () => {
    await open(OF_SEVEN, [...many(21, (id) => approved(id)), adminDish(30)], (serve) => [
      {
        method: "GET",
        url: restaurantDishesUrl(7),
        respond: async (request, nth) => {
          if (nth > 1) await wait(500)
          return serve(request)
        },
      },
    ])
    await click(button(/sau/i))
    await advance(20)
    expect(rows()).toHaveLength(20)
    expect(screen.getByRole("table").getAttribute("aria-busy")).toBe("true")
    await advance(500)
    expect(rows()).toHaveLength(2)
    await click(button("Đã bị gỡ"))
    await advance(20)
    expect(rows()).toEqual([])
    expect(screen.getByRole("status", { name: "Đang tải danh sách" })).toBeTruthy()
  })

  it("lọc không có món", async () => {
    await open(`${OF_SEVEN}&trang-thai=da-go`, [approved(1)])
    expect(screen.getByText("Không có món nào ở trạng thái này")).toBeTruthy()
  })

  it.each(["abc", "99"])("mã quán %s: không tìm thấy, có nút chọn quán khác", async (id) => {
    const { router, mock } = await open(`${BY_RESTAURANT}&quan=${id}`, [])
    expect(screen.getByText("Không tìm thấy quán này")).toBeTruthy()
    if (id === "abc") expect(mock.calls.filter((call) => /restaurants\/[^/]*(\/dishes)?$/.test(call.url) && !call.url.includes("pending"))).toEqual([])
    await click(button("Chọn quán khác"))
    await advance(20)
    expect(address(router)).toBe(BY_RESTAURANT)
    expect(rows()).toHaveLength(2)
  })

  it("chưa tải được tên quán thì vẫn xem được món", async () => {
    await open(OF_SEVEN, four(), () => [{ method: "GET", url: restaurantUrl(7), respond: failure(503, "DOWN") }])
    expect(screen.getByText("Chưa tải được tên quán.")).toBeTruthy()
    expect(rows()).toHaveLength(4)
  })

  it("không hỏi lại định kỳ; tab hiện lại thì tải lại", async () => {
    const { mock, server } = await open(OF_SEVEN, four())
    await advance(60_000)
    expect(mock.count("GET", restaurantDishesUrl(7))).toBe(1)
    server.dishes.push(approved(5, { name: "Cơm tấm" }))
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(rows()).toHaveLength(5)
  })

  it("tải lại lỗi: giữ danh sách, có nút 'Tải lại'", async () => {
    await open(OF_SEVEN, four(), (serve) => [
      { method: "GET", url: restaurantDishesUrl(7), respond: (request, nth) => (nth === 2 ? { networkError: true } : serve(request)) },
    ])
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(rows()).toHaveLength(4)
    expect(screen.getByText(/Chưa cập nhật được danh sách\./)).toBeTruthy()
    await click(button("Tải lại"))
    expect(screen.queryByText(/Chưa cập nhật được danh sách/)).toBeNull()
  })

  it("nút 'Xem' mang theo đủ chỗ đang đứng", async () => {
    await open(`${OF_SEVEN}&trang-thai=da-duyet&q=qu%C3%A1n`, four())
    expect(screen.getByRole("link", { name: "Xem Bún bò" }).getAttribute("href")).toBe(
      `${DISHES}/2?the=theo-quan&quan=7&trang-thai=da-duyet&q=qu%C3%A1n`
    )
  })
})

describe("gỡ món từ danh sách", () => {
  it("hỏi lại, bắt buộc lý do, gửi lý do đã cắt khoảng trắng; dòng đổi trạng thái ngay", async () => {
    const { writes, mock } = await open(OF_SEVEN, [approved(1), approved(2)], (serve) => [
      {
        method: "GET",
        url: restaurantDishesUrl(7),
        respond: async (request, nth) => {
          if (nth > 1) await wait(1_000)
          return serve(request)
        },
      },
    ])
    await click(button("Gỡ món Món 2"))
    expect(inDialog().getByRole("heading").textContent).toBe("Gỡ món Món 2?")
    expect(
      inDialog().getByText(
        "Khách không thấy món này nữa. Chủ quán không sửa hay gửi lại được, phải tạo món mới. Đăng ký Flash Sale của món không tự hủy. Không thể hoàn tác."
      )
    ).toBeTruthy()
    expect(inDialog().getByRole("button", { name: "Gỡ món" }).querySelector("svg")?.getAttribute("class")).toContain("lucide-circle-x")
    await click(inDialog().getByRole("button", { name: "Gỡ món" }))
    expect(writes()).toEqual([])
    fireEvent.change(reasonBox(), { target: { value: "  Sai nguồn gốc " } })
    await click(inDialog().getByRole("button", { name: "Gỡ món" }))
    expect(writes()).toEqual([[`${dishUrl(2)}/remove`, { reason: "Sai nguồn gốc" }]])
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual(["Đã gỡ món Món 2."])
    // Con trỏ chuyển ở lượt sau khi hộp thoại đã gỡ khỏi trang.
    await advance(20)
    expect(document.activeElement?.textContent).toBe("Đã gỡ món Món 2.")
    // Lượt tải lại còn đang chạy mà dòng đã đổi.
    expect(cells(rowOf("Món 2")!)[2]).toBe("Đã bị gỡ")
    expect(cells(rowOf("Món 2")!)[4]).toBe("28/12/2026 11:05")
    expect(screen.queryByRole("button", { name: "Gỡ món Món 2" })).toBeNull()
    expect(mock.count("GET", restaurantDishesUrl(7))).toBe(2)
  })

  it("đang lọc 'Đã duyệt': dòng rời danh sách ngay", async () => {
    await open(`${OF_SEVEN}&trang-thai=da-duyet`, [approved(1), approved(2)], (serve) => [
      {
        method: "GET",
        url: restaurantDishesUrl(7),
        respond: async (request, nth) => {
          if (nth > 1) await wait(1_000)
          return serve(request)
        },
      },
    ])
    await remove("Món 2")
    expect(rows().map((row) => cells(row)[0])).toEqual(["Món 1"])
  })

  it("gỡ món cuối của trang cuối: về trang trước", async () => {
    const { router } = await open(`${OF_SEVEN}&trang-thai=da-duyet&trang=2`, many(21, (id) => approved(id)))
    await remove("Món 21")
    await advance(50)
    expect(address(router)).toBe(`${OF_SEVEN}&trang-thai=da-duyet`)
    expect(rows()).toHaveLength(20)
    expect(alerts()).toEqual(["Đã gỡ món Món 21."])
  })

  it("đang gửi: bấm đúp không gửi thêm, khóa mọi nút gỡ", async () => {
    const { writes } = await open(OF_SEVEN, [approved(1), approved(2)], (serve) => [
      {
        method: "POST",
        url: /remove$/,
        respond: async (request) => {
          await wait(500)
          return serve(request)
        },
      },
    ])
    await click(button("Gỡ món Món 1"))
    fireEvent.change(reasonBox(), { target: { value: "Sai" } })
    const send = inDialog().getByRole("button", { name: "Gỡ món" })
    act(() => {
      send.click()
      send.click()
    })
    await advance(50)
    expect(screen.getByRole<HTMLButtonElement>("button", { name: "Gỡ món Món 2", hidden: true }).disabled).toBe(true)
    await advance(600)
    expect(writes()).toHaveLength(1)
  })

  it.each<[string, (dish: AdminDishView) => void, string]>([
    ["admin khác gỡ trước (ALREADY_PROCESSED)", (dish) => Object.assign(dish, { approvalStatus: "REMOVED", reviewedBy: OTHER_ADMIN_ID }), `Món 1: ${MOVED}`],
    [
      "chủ quán vừa sửa món (DISH_STATE_INVALID)",
      (dish) => Object.assign(dish, { approvalStatus: "PENDING", submittedAt: "2026-12-28T03:00:00Z" }),
      "Món 1: Chỉ gỡ được món đã duyệt.",
    ],
  ])("%s: đóng hộp, tải lại, báo kèm tên món", async (_name, change, text) => {
    const { server, writes } = await open(OF_SEVEN, [approved(1), approved(2)])
    await click(button("Gỡ món Món 1"))
    fireEvent.change(reasonBox(), { target: { value: "Sai" } })
    change(server.dishes[0])
    await click(inDialog().getByRole("button", { name: "Gỡ món" }))
    expect(writes()).toHaveLength(1)
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([text])
    expect(screen.queryByRole("button", { name: "Gỡ món Món 1" })).toBeNull()
  })

  it("chủ quán vừa xóa món (404): đóng hộp, dòng biến mất, báo", async () => {
    const { server } = await open(OF_SEVEN, [approved(1), approved(2)])
    await click(button("Gỡ món Món 1"))
    fireEvent.change(reasonBox(), { target: { value: "Sai" } })
    server.dishes.shift()
    await click(inDialog().getByRole("button", { name: "Gỡ món" }))
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual(["Món 1: Không tìm thấy món này. Món có thể đã bị chủ quán xóa."])
    expect(rows()).toHaveLength(1)
  })

  it("mất mạng: giữ hộp và lý do, không tự gửi lại; bấm lại thì xong", async () => {
    const { writes } = await open(OF_SEVEN, [approved(1)], (serve) => [
      { method: "POST", url: /remove$/, respond: (request, nth) => (nth === 1 ? { networkError: true } : serve(request)) },
    ])
    await remove("Món 1")
    await advance(20_000)
    expect(inDialog().getByRole("alert").textContent).toBe(NETWORK)
    expect(reasonBox().value).toBe("Sai nguồn gốc")
    expect(writes()).toHaveLength(1)
    await click(inDialog().getByRole("button", { name: "Gỡ món" }))
    expect(alerts()).toEqual(["Đã gỡ món Món 1."])
  })

  it("mất phản hồi mà máy chủ đã nhận: tự đóng hộp, báo xong, dòng đổi trạng thái", async () => {
    const { writes } = await open(OF_SEVEN, [approved(1)], (serve) => [
      {
        method: "POST",
        url: /remove$/,
        respond: (request) => {
          serve(request)
          return { timeout: true }
        },
      },
    ])
    await remove("Món 1")
    await advance(100)
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual(["Đã gỡ món Món 1."])
    expect(cells(rows()[0])[2]).toBe("Đã bị gỡ")
    expect(writes()).toHaveLength(1)
  })
})
