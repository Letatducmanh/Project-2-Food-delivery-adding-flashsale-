import { focusManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { AdminDishView } from "@/features/admin-dishes/api/types"
import { adminDish } from "@/test/adminData"
import {
  DISHES,
  DISHES_URL,
  dishUrl,
  headerCount,
  LIST,
  newProfile,
  openRestaurant,
  renderAdmin,
  startAdminSession,
  stopAdminSession,
  tabCount,
} from "@/test/adminHarness"
import { OTHER_ADMIN_ID, REVIEWED_AT } from "@/test/adminServer"
import { advance, click, failure, liveObjectUrls, wait } from "@/test/merchantHarness"
import type { RecordedRequest, Reply, Scenario } from "@/test/mockAdapter"

beforeEach(startAdminSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const PAGE = `${DISHES}/31`
const IMAGE = `${dishUrl(31)}/image`
const MOVED = "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."
const NETWORK = "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."

type Scenarios = (serve: (request: RecordedRequest) => Reply) => Scenario[]
const dish = (overrides: Partial<AdminDishView> = {}) => adminDish(31, { name: "Bún bò Huế", ...overrides })
const decided = (approvalStatus: AdminDishView["approvalStatus"], overrides: Partial<AdminDishView> = {}) =>
  dish({ approvalStatus, reviewedBy: 5, reviewedAt: REVIEWED_AT, ...overrides })
const open = (dishes: AdminDishView[], scenarios?: Scenarios, entry = PAGE) => renderAdmin(entry, [openRestaurant(7)], scenarios, dishes)

/** Câu báo ở đầu trang. */
const alerts = () => [...document.querySelectorAll("main [data-slot=alert]")].map((alert) => alert.textContent)
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const decision = () => within(screen.getByRole("region", { name: "Quyết định món", hidden: true }))
const decisions = () => decision().queryAllByRole("button", { hidden: true }).map((control) => control.textContent)
const dialog = () => screen.queryByRole("alertdialog")
const inDialog = () => within(screen.getByRole("alertdialog"))
const reasonBox = () => screen.getByRole<HTMLTextAreaElement>("textbox", { name: /^Lý do/ })
const image = () => screen.queryByRole("img", { name: "Ảnh món Bún bò Huế" })

async function openDialog(name: string, reason: string) {
  await click(button(name))
  fireEvent.change(reasonBox(), { target: { value: reason } })
}
const confirm = (name: string) => click(inDialog().getByRole("button", { name }))

describe("nội dung", () => {
  it("đầu trang, thông tin món, quán; mô tả là chữ thuần giữ xuống dòng", async () => {
    await open([dish({ requestType: "RESUBMISSION", categoryName: "Món nước", description: "Nước hầm 8 giờ.\n<b>Cay</b>" })])
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Bún bò Huế")
    expect(screen.getByText("Gửi lại")).toBeTruthy()
    expect(screen.getByText("Gửi lúc 28/12/2026 08:12")).toBeTruthy()
    const values = (name: string) => within(screen.getByRole("region", { name })).getAllByRole("definition").map((cell) => cell.textContent)
    expect(values("Thông tin món")).toEqual(["69.000₫", "Món nước", "Nước hầm 8 giờ.\n<b>Cay</b>"])
    expect(screen.getByText(/Nước hầm/).className).toContain("whitespace-pre-line")
    expect(values("Quán")).toEqual(["0900000000", "12 Nguyễn Trãi, Phường Bến Thành, TP. Hồ Chí Minh"])
    expect(screen.getByRole("link", { name: "Xem các món của quán" }).getAttribute("href")).toBe(`${DISHES}?the=theo-quan&quan=7`)
  })

  it("chưa có danh mục, chưa có mô tả, món mới", async () => {
    await open([dish()])
    expect(screen.getByText("Chưa có danh mục")).toBeTruthy()
    expect(screen.getByText("Chưa có mô tả")).toBeTruthy()
    expect(screen.getByText("Món mới")).toBeTruthy()
  })

  it.each(["", "?trang=2", "?the=theo-quan&quan=7&trang-thai=da-duyet&q=ph%E1%BB%9F&trang=3"])("'Quay lại Món ăn' về đúng chỗ: '%s'", async (query) => {
    await open([dish()], undefined, PAGE + query)
    expect(screen.getByRole("link", { name: "Quay lại Món ăn" }).getAttribute("href")).toBe(DISHES + query)
  })

  it.each(["abc", "0", "999"])("mã %s: không tìm thấy món", async (id) => {
    const { mock } = await open([dish()], undefined, `${DISHES}/${id}`)
    expect(screen.getByText("Không tìm thấy món này")).toBeTruthy()
    expect(screen.getByText("Món có thể đã bị chủ quán xóa.")).toBeTruthy()
    if (id !== "999") expect(mock.calls.filter((call) => call.url === dishUrl(Number(id)))).toEqual([])
  })

  it("đang tải, lỗi, 'Thử lại'", async () => {
    await open([dish()], (serve) => [
      {
        method: "GET",
        url: dishUrl(31),
        respond: async (request, nth) => {
          await wait(300)
          return nth === 1 ? failure(503, "DOWN") : serve(request)
        },
      },
    ])
    expect(screen.getByRole("status", { name: "Đang tải món" })).toBeTruthy()
    await advance(300)
    expect(screen.getByText("Không tải được món")).toBeTruthy()
    await click(button("Thử lại"))
    await advance(300)
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Bún bò Huế")
  })
})

describe("thẻ quyết định", () => {
  it.each<[AdminDishView["approvalStatus"], string, string[], string[]]>([
    ["PENDING", "Chờ duyệt", ["Duyệt xong khách nhìn thấy món ngay."], ["Từ chối món", "Duyệt món"]],
    ["APPROVED", "Đã duyệt", ["Đã duyệt lúc 28/12/2026 11:05."], ["Gỡ món"]],
    ["REJECTED", "Bị từ chối", ["Đã từ chối lúc 28/12/2026 11:05.", "Lý do: Ảnh mờ", "Chờ chủ quán sửa và gửi lại."], []],
    ["REMOVED", "Đã bị gỡ", ["Đã gỡ lúc 28/12/2026 11:05.", "Lý do: Ảnh mờ"], []],
  ])("%s", async (status, label, lines, buttons) => {
    await open([decided(status, { reviewNote: "Ảnh mờ" })])
    expect(screen.getByText(label)).toBeTruthy()
    const card = screen.getByRole("region", { name: "Quyết định món" })
    expect([...card.querySelectorAll("p")].map((line) => line.textContent)).toEqual(lines)
    expect(decisions()).toEqual(buttons)
  })
})

describe("duyệt món", () => {
  it("bấm một lần là xong, không hỏi lại; số chờ, trạng thái và thẻ quyết định đổi theo", async () => {
    const { writes } = await open([dish(), adminDish(32)])
    expect(headerCount("Món ăn")).toBe(2)
    await click(button("Duyệt món"))
    expect(dialog()).toBeNull()
    expect(writes()).toEqual([[`${dishUrl(31)}/approve`, undefined]])
    expect(alerts()).toEqual(["Đã duyệt món Bún bò Huế."])
    expect(document.activeElement?.textContent).toBe("Đã duyệt món Bún bò Huế.")
    expect(decision().getByText("Đã duyệt lúc 28/12/2026 11:05.")).toBeTruthy()
    expect(decisions()).toEqual(["Gỡ món"])
    expect(headerCount("Món ăn")).toBe(1)
  })

  it("món không đứng đầu hàng chờ: tải lại hàng chờ nên số vẫn giảm", async () => {
    const { mock } = await open([dish(), adminDish(32, { submittedAt: "2026-12-27T01:00:00Z" })])
    await click(button("Duyệt món"))
    await advance(20)
    expect(mock.count("GET", DISHES_URL)).toBe(2)
    expect(headerCount("Món ăn")).toBe(1)
  })

  it("đang gửi: bấm đúp không gửi thêm, khóa cả hai nút", async () => {
    const { writes } = await open([dish()], (serve) => [
      {
        method: "POST",
        url: /approve$/,
        respond: async (request) => {
          await wait(500)
          return serve(request)
        },
      },
    ])
    const approve = button("Duyệt món")
    const reject = button("Từ chối món")
    act(() => {
      approve.click()
      approve.click()
      reject.click()
    })
    await advance(50)
    expect(dialog()).toBeNull()
    expect(decision().getAllByRole<HTMLButtonElement>("button").map((control) => control.disabled)).toEqual([true, true])
    await advance(600)
    expect(writes()).toHaveLength(1)
  })

  it("món cuối: về danh sách thấy trống, số đếm khớp nhau", async () => {
    const { router } = await open([dish()], undefined, DISHES)
    expect(tabCount("Chờ duyệt")).toBe(1)
    await act(() => router.navigate(PAGE))
    await advance(50)
    await click(button("Duyệt món"))
    await act(() => router.navigate(DISHES))
    expect(tabCount("Chờ duyệt")).toBe(0)
    await advance(50)
    expect(screen.getByText("Không có món nào chờ duyệt")).toBeTruthy()
    expect(headerCount("Món ăn")).toBeNull()
  })

  it("admin khác xử lý trước (ALREADY_PROCESSED): tải lại, báo, hiện trạng thái mới", async () => {
    const { server } = await open([dish()])
    server.handle("POST", `${dishUrl(31)}/reject`, {}, { reason: "Ảnh mờ" }, OTHER_ADMIN_ID)
    await click(button("Duyệt món"))
    expect(alerts()).toEqual([MOVED])
    expect(decision().getByText("Lý do: Ảnh mờ")).toBeTruthy()
  })

  it("chủ quán vừa xóa món (404): trang thành 'Không tìm thấy món này', số chờ giảm", async () => {
    const { server } = await open([dish()])
    server.dishes.length = 0
    await click(button("Duyệt món"))
    expect(screen.getByText("Không tìm thấy món này")).toBeTruthy()
    expect(headerCount("Món ăn")).toBeNull()
  })

  it("mất phản hồi mà máy chủ đã nhận: báo lỗi trước, tải lại thấy xong thì đổi thành câu xong việc", async () => {
    const { writes } = await open([dish()], (serve) => [
      {
        method: "POST",
        url: /approve$/,
        respond: (request) => {
          serve(request)
          return { timeout: true }
        },
      },
      {
        method: "GET",
        url: dishUrl(31),
        respond: async (request, nth) => {
          if (nth > 1) await wait(500)
          return serve(request)
        },
      },
    ])
    await click(button("Duyệt món"))
    expect(alerts()).toEqual(["Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả."])
    await advance(600)
    expect(alerts()).toEqual(["Đã duyệt món Bún bò Huế."])
    expect(writes()).toHaveLength(1)
  })

  it("mất mạng, máy chủ chưa nhận: báo lỗi, không tự gửi lại, bấm lại thì xong", async () => {
    const { writes } = await open([dish()], (serve) => [
      { method: "POST", url: /approve$/, respond: (request, nth) => (nth === 1 ? { networkError: true } : serve(request)) },
    ])
    await click(button("Duyệt món"))
    await advance(20_000)
    expect(alerts()).toEqual([NETWORK])
    expect(writes()).toHaveLength(1)
    await click(button("Duyệt món"))
    expect(alerts()).toEqual(["Đã duyệt món Bún bò Huế."])
  })

  it("lượt đọc bắt đầu trước khi máy chủ lưu mà về muộn không ghi đè trạng thái mới", async () => {
    await open([dish()], (serve) => [
      {
        method: "GET",
        url: dishUrl(31),
        respond: async (request, nth) => {
          const reply = serve(request)
          if (nth === 2) await wait(2_000)
          return reply
        },
      },
    ])
    await advance(15_000)
    await click(button("Duyệt món"))
    await advance(3_000)
    expect(decisions()).toEqual(["Gỡ món"])
  })
})

describe("từ chối và gỡ", () => {
  it("từ chối: hộp thoại, bắt buộc lý do, gửi lý do, hiện lý do", async () => {
    const { writes } = await open([dish()])
    await click(button("Từ chối món"))
    expect(inDialog().getByRole("heading").textContent).toBe("Từ chối món Bún bò Huế?")
    expect(inDialog().getByText("Chủ quán thấy lý do này, sửa món rồi gửi duyệt lại.")).toBeTruthy()
    await confirm("Từ chối món")
    expect(writes()).toEqual([])
    fireEvent.change(reasonBox(), { target: { value: " Ảnh mờ " } })
    await confirm("Từ chối món")
    expect(writes()).toEqual([[`${dishUrl(31)}/reject`, { reason: "Ảnh mờ" }]])
    expect(alerts()).toEqual(["Đã từ chối món Bún bò Huế."])
    expect(decision().getByText("Lý do: Ảnh mờ")).toBeTruthy()
  })

  it("gỡ món đã duyệt: nói rõ hậu quả, xong thì hết nút", async () => {
    const { writes } = await open([decided("APPROVED")])
    await openDialog("Gỡ món", "Sai nguồn gốc")
    expect(inDialog().getByText(/phải tạo món mới\. Đăng ký Flash Sale của món không tự hủy\. Không thể hoàn tác\.$/)).toBeTruthy()
    await confirm("Gỡ món")
    expect(writes()).toEqual([[`${dishUrl(31)}/remove`, { reason: "Sai nguồn gốc" }]])
    expect(alerts()).toEqual(["Đã gỡ món Bún bò Huế."])
    expect(decision().getByText("Đã gỡ lúc 28/12/2026 11:05.")).toBeTruthy()
    expect(decisions()).toEqual([])
  })

  it("gỡ món chủ quán vừa sửa (DISH_STATE_INVALID): đóng hộp, tải lại, báo", async () => {
    const { server } = await open([decided("APPROVED")])
    await openDialog("Gỡ món", "Sai")
    Object.assign(server.dishes[0], { approvalStatus: "PENDING", submittedAt: "2026-12-28T05:00:00Z", requestType: "RESUBMISSION" })
    await confirm("Gỡ món")
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual(["Chỉ gỡ được món đã duyệt."])
    expect(decisions()).toEqual(["Từ chối món", "Duyệt món"])
  })

  it("máy chủ chê lý do (400): câu của máy chủ trong hộp, giữ lý do", async () => {
    await open([dish()], () => [
      { method: "POST", url: /reject$/, respond: failure(400, "VALIDATION_ERROR", { errors: [{ field: "reason", message: "Lý do quá dài" }] }) },
    ])
    await openDialog("Từ chối món", "Ảnh mờ")
    await confirm("Từ chối món")
    expect(inDialog().getByRole("alert").textContent).toBe("Lý do quá dài")
    expect(reasonBox().value).toBe("Ảnh mờ")
  })

  it("món đổi ở nơi khác lúc hộp đang mở: lần hỏi lại đóng hộp và báo", async () => {
    const { server, writes } = await open([dish()])
    await openDialog("Từ chối món", "Đang gõ dở")
    server.handle("POST", `${dishUrl(31)}/approve`, {}, undefined, OTHER_ADMIN_ID)
    await advance(15_100)
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([MOVED])
    expect(writes()).toEqual([])
  })

  it("bấm lại trước khi tải lại xong, máy chủ trả ALREADY_PROCESSED do chính lần đầu: báo xong việc", async () => {
    const { writes } = await open([dish()], (serve) => [
      {
        method: "POST",
        url: /reject$/,
        respond: (request, nth) => {
          const reply = serve(request)
          return nth === 1 ? { networkError: true } : reply
        },
      },
      {
        method: "GET",
        url: dishUrl(31),
        respond: async (request, nth) => {
          if (nth > 1) await wait(1_000)
          return serve(request)
        },
      },
    ])
    await openDialog("Từ chối món", "Ảnh mờ")
    await confirm("Từ chối món")
    expect(inDialog().getByRole("alert").textContent).toBe(NETWORK)
    await confirm("Từ chối món")
    await advance(1_100)
    expect(writes()).toHaveLength(2)
    expect(alerts()).toEqual(["Đã từ chối món Bún bò Huế."])
  })
})

describe("hỏi lại định kỳ", () => {
  it.each([
    ["đang chờ", dish(), 2],
    ["đã duyệt", decided("APPROVED"), 1],
    ["bị từ chối", decided("REJECTED"), 1],
  ])("món %s", async (_name, current, calls) => {
    const { mock } = await open([current])
    await advance(15_100)
    expect(mock.count("GET", dishUrl(31))).toBe(calls)
    act(() => focusManager.setFocused(false))
    await advance(60_000)
    expect(mock.count("GET", dishUrl(31))).toBe(calls)
  })

  it("món đã xử lý mà lần tải lại bị lỗi: tự thử lại như đã hứa", async () => {
    await open([decided("APPROVED")], (serve) => [
      { method: "GET", url: dishUrl(31), respond: (request, nth) => (nth === 2 ? { networkError: true } : serve(request)) },
    ])
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(screen.getByText("Chưa cập nhật được món, sẽ tự thử lại.")).toBeTruthy()
    await advance(15_100)
    expect(screen.queryByText("Chưa cập nhật được món, sẽ tự thử lại.")).toBeNull()
  })

  it("lần hỏi lại lỗi: giữ món, báo, tự thử lại", async () => {
    await open([dish()], (serve) => [
      { method: "GET", url: dishUrl(31), respond: (request, nth) => (nth === 2 ? { networkError: true } : serve(request)) },
    ])
    await advance(15_100)
    expect(screen.getByText("Chưa cập nhật được món, sẽ tự thử lại.")).toBeTruthy()
    await advance(15_100)
    expect(screen.queryByText("Chưa cập nhật được món, sẽ tự thử lại.")).toBeNull()
  })
})

describe("ảnh món", () => {
  it.each([dish(), decided("APPROVED")])("lấy bằng đường quản trị có token, hiện trọn vẹn (%#)", async (current) => {
    const { mock } = await open([current])
    const calls = mock.calls.filter((call) => call.url.includes("image"))
    expect(calls.map(({ url, authorization }) => [url, authorization])).toEqual([[IMAGE, "Bearer AT"]])
    expect(image()?.getAttribute("src")).toBe(liveObjectUrls()[0])
    expect(image()?.className).toContain("object-contain")
    expect(image()?.closest("a, button")).toBeNull()
  })

  it("hỏi lại món thì không tải lại ảnh; rời trang thì thu hồi địa chỉ, quay lại thì tải mới", async () => {
    const { mock, router, client } = await open([dish()])
    await advance(31_000)
    expect(mock.count("GET", IMAGE)).toBe(1)
    expect(liveObjectUrls()).toHaveLength(1)
    await act(() => router.navigate(LIST))
    await advance(50)
    expect(liveObjectUrls()).toEqual([])
    expect(client.getQueryCache().findAll({ queryKey: ["admin-dish-image"] })).toEqual([])
    await act(() => router.navigate(PAGE))
    await advance(50)
    expect(mock.count("GET", IMAGE)).toBe(2)
  })

  it("chủ quán sửa rồi gửi lại lúc đang xem: tải ảnh mới, bỏ ảnh cũ", async () => {
    const { server, mock } = await open([decided("REJECTED")])
    const before = image()?.getAttribute("src")
    Object.assign(server.dishes[0], { approvalStatus: "PENDING", submittedAt: "2026-12-28T05:00:00Z" })
    act(() => focusManager.setFocused(false))
    act(() => focusManager.setFocused(true))
    await advance(50)
    expect(mock.count("GET", IMAGE)).toBe(2)
    expect(image()?.getAttribute("src")).not.toBe(before)
    expect(liveObjectUrls()).toHaveLength(1)
  })

  it("tải lỗi: báo và 'Thử lại', vẫn quyết định được", async () => {
    await open([dish()], (serve) => [{ method: "GET", url: IMAGE, respond: (request, nth) => (nth === 1 ? { networkError: true } : serve(request)) }])
    expect(screen.getByRole("alert").textContent).toBe(`${NETWORK}Thử lại`)
    expect(button("Duyệt món").disabled).toBe(false)
    await click(button("Thử lại"))
    expect(image()).toBeTruthy()
  })

  it("máy chủ mất tệp ảnh (thân lỗi là Blob): báo, không có 'Thử lại'", async () => {
    const body = new Blob([JSON.stringify({ code: "IMAGE_FILE_MISSING", message: "x" })])
    await open([dish()], () => [{ method: "GET", url: IMAGE, respond: { status: 500, data: body } }])
    await advance(50)
    expect(screen.getByRole("alert").textContent).toBe("Không đọc được ảnh món này.")
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
  })

  it("tệp không phải ảnh: báo không hiện được", async () => {
    await open([dish()])
    fireEvent.error(image()!)
    expect(screen.getByText("Không hiện được ảnh này.")).toBeTruthy()
  })
})

describe("liên kết từ trang nhà hàng", () => {
  it.each([
    ["đã duyệt", openRestaurant(7), 1],
    ["chờ duyệt", newProfile(7), 0],
  ])("quán %s", async (_name, restaurant, count) => {
    await renderAdmin(`${LIST}/7`, [restaurant])
    const links = within(screen.getByRole("region", { name: "Thông tin quán" })).queryAllByRole("link")
    expect(links.map((link) => link.getAttribute("href"))).toEqual(Array(count).fill(`${DISHES}?the=theo-quan&quan=7`))
  })
})

it("ở trang chi tiết hàng chờ chỉ hỏi tổng số", async () => {
  const { requests } = await open([dish()])
  expect(requests.filter(({ url }) => url === DISHES_URL).map(({ params }) => params)).toEqual([{ page: 0, size: 1 }])
})
