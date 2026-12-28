import { act, fireEvent, screen } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { dish } from "@/features/merchant-flash-sale/testData"
import { categories } from "@/features/merchant-menu-categories/testData"
import {
  advance,
  CATEGORIES_URL,
  click,
  DISHES_URL,
  failure,
  liveObjectUrls,
  ok,
  page,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
  wait,
} from "@/test/merchantHarness"
import type { Reply, Scenario } from "@/test/mockAdapter"

const ADD = "/nha-hang/mon-an/them"
const list = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: DISHES_URL, respond })
const post = (respond: Scenario["respond"]): Scenario => ({ method: "POST", url: DISHES_URL, respond })
const menu = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: CATEGORIES_URL, respond })

const CREATED = dish(77, { name: "Phở gà", price: 45000, approvalStatus: "PENDING" })
const created: Reply = { status: 201, data: CREATED }

const picture = (name = "pho.jpg", type = "image/jpeg", content = "anh") => new File([content], name, { type })
const fileInput = () => document.querySelector<HTMLInputElement>('input[type="file"]') as HTMLInputElement
const box = (label: string) => screen.getByLabelText<HTMLInputElement>(label)
const button = (name: string) => screen.getByRole<HTMLButtonElement>("button", { name })
const submit = () => button("Gửi duyệt")
const type = (label: string, value: string) => fireEvent.change(box(label), { target: { value } })
const errors = () => screen.queryAllByRole("alert").map((alert) => alert.textContent)

async function choose(file: File | null) {
  fireEvent.change(fileInput(), { target: { files: file ? [file] : [] } })
  await advance(20)
}

async function fill(overrides: { name?: string; price?: string; file?: File } = {}) {
  await choose(overrides.file ?? picture())
  type("Tên món", overrides.name ?? "Phở gà")
  type("Mô tả (không bắt buộc)", "Nước trong")
  type("Giá (đồng)", overrides.price ?? "45.000")
}

const posts = (mock: { calls: Array<{ method: string; body: unknown }> }) =>
  mock.calls.filter((call) => call.method === "POST").map((call) => Object.fromEntries((call.body as FormData).entries()))

beforeEach(startMerchantSession)
afterEach(stopMerchantSession)

describe("biểu mẫu thêm món", () => {
  it("đủ ô, khối nhắc, nút; ô chọn tệp chỉ nhận JPEG và PNG", async () => {
    await renderMerchant(ADD, [menu(ok(categories("Món chính", "Đồ uống")))])
    expect(screen.getByRole("heading", { name: "Thêm món", level: 1 })).toBeTruthy()
    expect(screen.getByText("Món sẽ ở trạng thái chờ duyệt. Trong lúc chờ, bạn chưa sửa được món.")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Quay lại Món ăn" }).getAttribute("href")).toBe("/nha-hang/mon-an")
    expect(screen.getByRole("link", { name: "Hủy" }).getAttribute("href")).toBe("/nha-hang/mon-an")
    expect([...box("Danh mục (không bắt buộc)").querySelectorAll("option")].map((option) => option.textContent)).toEqual(["Chưa có danh mục", "Món chính", "Đồ uống"])
    expect(fileInput().accept).toBe("image/jpeg,image/png")
    expect(button("Chọn ảnh").type).toBe("button")
  })

  it("bấm nút thì mở cửa sổ chọn tệp", async () => {
    await renderMerchant(ADD)
    let opened = 0
    fileInput().click = () => void opened++
    await click(button("Chọn ảnh"))
    expect(opened).toBe(1)
  })

  it("mô tả có bộ đếm, xuống dòng tính hai", async () => {
    await renderMerchant(ADD)
    expect(screen.getByText("0/1000")).toBeTruthy()
    type("Mô tả (không bắt buộc)", "a\nb ")
    expect(screen.getByText("4/1000")).toBeTruthy()
  })

  it("gửi khi trống: lỗi dưới từng ô, con trỏ vào ô lỗi đầu tiên, không gửi", async () => {
    const { mock } = await renderMerchant(ADD)
    await click(submit())
    expect(errors()).toEqual(["Chọn ảnh món", "Nhập tên món", "Nhập giá món"])
    await advance(20)
    expect(document.activeElement).toBe(button("Chọn ảnh"))
    expect(posts(mock)).toEqual([])
  })

  it.each([
    ["Tên món", "a".repeat(151), "Tên món tối đa 150 ký tự"],
    ["Mô tả (không bắt buộc)", `${"a".repeat(999)}\nb`, "Mô tả tối đa 1000 ký tự"],
    ["Giá (đồng)", "39.5", "Nhập số nguyên, ví dụ 39.000"],
    ["Giá (đồng)", "10.000.001", "Giá món phải từ 1₫ đến 10.000.000₫"],
  ])("%s sai: con trỏ vào đúng ô", async (label, value, message) => {
    await renderMerchant(ADD)
    await fill()
    type(label, value)
    await click(submit())
    expect(errors()).toEqual([message])
    await advance(20)
    expect(document.activeElement).toBe(box(label))
  })
})

describe("chọn ảnh", () => {
  const preview = () => screen.queryByRole("img", { name: "Ảnh món đã chọn" })?.getAttribute("src")

  it("xem trước; chọn ảnh khác thì thu hồi ảnh cũ; bấm Hủy ở cửa sổ chọn tệp không mất ảnh", async () => {
    await renderMerchant(ADD)
    await choose(picture("a.jpg"))
    const first = preview()
    expect(liveObjectUrls()).toEqual([first])
    await choose(picture("b.png", "image/png"))
    expect(preview()).not.toBe(first)
    expect(liveObjectUrls()).toEqual([preview()])
    const second = preview()
    await choose(null)
    expect(preview()).toBe(second)
    expect(button("Chọn ảnh khác")).toBeTruthy()
  })

  it.each([
    [picture("a.webp", "image/webp"), "Chỉ nhận ảnh JPEG hoặc PNG."],
    [picture("a.jpg", "image/jpeg", ""), "Tệp ảnh trống. Chọn ảnh khác."],
    [new File([new Uint8Array(5 * 1024 * 1024 + 1)], "a.jpg", { type: "image/jpeg" }), "Ảnh quá lớn. Chọn ảnh tối đa 5 MB."],
  ])("ảnh sai (%#): báo lỗi ngay, giữ ảnh đã chọn trước đó và gửi đúng ảnh đó", async (bad, message) => {
    const { mock } = await renderMerchant(ADD, [post(created)])
    const good = picture("tot.jpg")
    await fill({ file: good })
    const before = preview()
    await choose(bad)
    expect(errors()).toEqual([message])
    expect(preview()).toBe(before)
    await click(submit())
    expect(posts(mock)[0].image).toBe(good)
  })

  it("chọn lại ảnh đúng thì hết lỗi", async () => {
    await renderMerchant(ADD)
    await choose(picture("a.webp", "image/webp"))
    expect(errors()).toHaveLength(1)
    await choose(picture())
    expect(errors()).toEqual([])
  })
})

describe("gửi", () => {
  it("thành công: đủ phần, xóa biểu mẫu, câu báo kèm liên kết tới trang cuối", async () => {
    const existing = Array.from({ length: 10 }, (_, index) => dish(index + 1))
    const { mock } = await renderMerchant(ADD, [menu(ok(categories("Món chính", "Đồ uống"))), post(created), list((_r, nth) => page(nth === 1 ? existing : [...existing, CREATED]))])
    await fill({ name: " Phở gà " })
    type("Danh mục (không bắt buộc)", "2")
    await click(submit())
    expect(posts(mock)).toEqual([{ name: "Phở gà", description: "Nước trong", price: "45000", categoryId: "2", image: expect.any(File) }])
    expect(screen.getByRole("status").textContent).toContain("Đã gửi Phở gà. Chờ quản trị viên duyệt.")
    expect(screen.getByRole("link", { name: "Xem trong danh sách" }).getAttribute("href")).toBe("/nha-hang/mon-an?trang=2")
    expect([box("Tên món").value, box("Mô tả (không bắt buộc)").value, box("Giá (đồng)").value, box("Danh mục (không bắt buộc)").value]).toEqual(["", "", "", ""])
    expect(button("Chọn ảnh")).toBeTruthy()
    expect(liveObjectUrls()).toEqual([])
    expect(errors()).toEqual([])
  })

  it("bấm đúp chỉ một yêu cầu; đang gửi thì khóa biểu mẫu", async () => {
    const { mock } = await renderMerchant(ADD, [
      post(async () => {
        await wait(1_000)
        return created
      }),
    ])
    await fill()
    const send = submit()
    act(() => {
      send.click()
      send.click()
    })
    await advance(20)
    expect(posts(mock)).toHaveLength(1)
    expect(box("Tên món").matches(":disabled")).toBe(true)
    expect(button("Chọn ảnh khác").matches(":disabled")).toBe(true)
    expect(button("Hủy").matches(":disabled")).toBe(true)
    await advance(1_000)
    expect(box("Tên món").matches(":disabled")).toBe(false)
  })

  it.each([
    ["400 image", failure(400, "VALIDATION_ERROR", { errors: [{ field: "image", message: "Chỉ nhận ảnh JPEG, PNG" }] }), "Chỉ nhận ảnh JPEG, PNG", () => button("Chọn ảnh khác")],
    ["400 name", failure(400, "VALIDATION_ERROR", { errors: [{ field: "name", message: "Tên món tối đa 150 ký tự" }] }), "Tên món tối đa 150 ký tự", () => box("Tên món")],
    ["400 description", failure(400, "VALIDATION_ERROR", { errors: [{ field: "description", message: "Mô tả tối đa 1000 ký tự" }] }), "Mô tả tối đa 1000 ký tự", () => box("Mô tả (không bắt buộc)")],
    ["400 price", failure(400, "VALIDATION_ERROR", { errors: [{ field: "price", message: "Giá sai" }] }), "Giá sai", () => box("Giá (đồng)")],
    ["400 categoryId", failure(400, "VALIDATION_ERROR", { errors: [{ field: "categoryId", message: "Danh mục không tồn tại" }] }), "Danh mục không tồn tại", () => box("Danh mục (không bắt buộc)")],
    ["413 có lỗi theo ô", failure(413, "PAYLOAD_TOO_LARGE", { errors: [{ field: "image", message: "Ảnh vượt quá 5 MiB" }] }), "Ảnh quá lớn. Chọn ảnh tối đa 5 MB.", () => button("Chọn ảnh khác")],
    ["413 không có lỗi theo ô", failure(413, "PAYLOAD_TOO_LARGE"), "Ảnh quá lớn. Chọn ảnh tối đa 5 MB.", () => button("Chọn ảnh khác")],
  ])("%s: lỗi đúng ô, con trỏ vào ô đó, giữ nội dung và ảnh", async (_name, reply, message, focused) => {
    await renderMerchant(ADD, [menu(ok(categories("Món chính"))), post(reply)])
    await fill()
    await click(submit())
    expect(errors()).toEqual([message])
    await advance(20)
    expect(document.activeElement).toBe(focused())
    expect([box("Tên món").value, box("Giá (đồng)").value]).toEqual(["Phở gà", "45.000"])
    expect(screen.getByRole("img", { name: "Ảnh món đã chọn" })).toBeTruthy()
  })

  it("nhiều ô lỗi: con trỏ vào ô đầu tiên theo thứ tự trên trang", async () => {
    await renderMerchant(ADD, [
      post(failure(400, "VALIDATION_ERROR", { errors: [{ field: "price", message: "Giá sai" }, { field: "name", message: "Tên sai" }] })),
    ])
    await fill()
    await click(submit())
    expect(errors()).toEqual(["Tên sai", "Giá sai"])
    await advance(20)
    expect(document.activeElement).toBe(box("Tên món"))
  })

  it("lỗi khác: báo ở đầu trang, giữ nội dung", async () => {
    await renderMerchant(ADD, [post(failure(429, "TOO_MANY_REQUESTS"))])
    await fill()
    await click(submit())
    expect(errors()).toEqual(["Bạn thao tác quá nhanh, vui lòng thử lại sau ít phút"])
    expect(box("Tên món").value).toBe("Phở gà")
  })
})

describe("kết quả không rõ", () => {
  const TWIN = dish(50, { name: "Phở gà", price: 45000, approvalStatus: "PENDING" })
  const UNKNOWN = "Chưa rõ món đã được lưu hay chưa. Xem danh sách món trước khi gửi lại để khỏi trùng."

  it.each<[string, Reply]>([
    ["mất mạng", { networkError: true }],
    ["hết giờ chờ", { timeout: true }],
    ["5xx", failure(502, "BAD_GATEWAY")],
  ])("%s mà món đã được lưu: báo thành công, không gửi lại", async (_name, reply) => {
    const { mock } = await renderMerchant(ADD, [post(reply), list((_r, nth) => page(nth === 1 ? [TWIN] : [TWIN, CREATED]))])
    await fill()
    await click(submit())
    expect(screen.getByRole("status").textContent).toContain("Đã gửi Phở gà. Chờ quản trị viên duyệt.")
    expect(box("Tên món").value).toBe("")
    expect(posts(mock)).toHaveLength(1)
  })

  it.each([
    ["món trùng tên có từ trước", [TWIN]],
    ["món mới khác giá", [TWIN, dish(77, { name: "Phở gà", price: 46000, approvalStatus: "PENDING" })]],
    ["món mới khác tên", [TWIN, dish(77, { name: "Phở bò", price: 45000, approvalStatus: "PENDING" })]],
    ["món mới đã duyệt", [TWIN, dish(77, { name: "Phở gà", price: 45000 })]],
  ])("không thấy món vừa gửi (%s): báo lỗi, giữ nội dung, gửi lại được", async (_name, after) => {
    const { mock } = await renderMerchant(ADD, [post((_r, nth) => (nth === 1 ? { networkError: true } : created)), list((_r, nth) => page(nth === 1 ? [TWIN] : after))])
    await fill()
    await click(submit())
    expect(errors()).toEqual(["Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."])
    expect(box("Tên món").value).toBe("Phở gà")
    await click(submit())
    expect(posts(mock)).toHaveLength(2)
    expect(screen.getByRole("status").textContent).toContain("Đã gửi Phở gà.")
  })

  it("không tải lại được danh sách: nói rõ là chưa biết, kèm liên kết danh sách", async () => {
    await renderMerchant(ADD, [post({ timeout: true }), list((_r, nth) => (nth === 1 ? page([]) : { networkError: true }))])
    await fill()
    await click(submit())
    expect(screen.getByRole("alert").textContent).toContain(UNKNOWN)
    // Mở thẻ mới để nội dung đang nhập không mất.
    expect(screen.getByRole("link", { name: /^Xem danh sách món/ }).getAttribute("target")).toBe("_blank")
    expect(box("Tên món").value).toBe("Phở gà")
  })

  it("chưa tải được danh sách trước lúc gửi mà có món giống hệt: không đoán", async () => {
    await renderMerchant(ADD, [post({ networkError: true }), list((_r, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : page([TWIN])))])
    await fill()
    await click(submit())
    expect(screen.getByRole("alert").textContent).toContain(UNKNOWN)
  })

  it("danh sách còn trong bộ nhớ đệm từ trang trước không dùng làm mốc: món thêm ở tab khác không bị nhận nhầm", async () => {
    let offline = false
    const { client, router } = await renderMerchant("/nha-hang/mon-an", [
      post(() => {
        offline = true
        return { networkError: true }
      }),
      list(() => (offline ? page([TWIN]) : new Promise<Reply>(() => {}))),
    ])
    client.setQueryData(["merchant-dishes", 42, "all"], [])
    await act(() => router.navigate(ADD))
    await advance(20)
    await fill()
    await click(submit())
    expect(screen.getByRole("alert").textContent).toContain(UNKNOWN)
  })

  it("lần trước không rõ rồi mới thấy món đã lưu: gửi lại không tạo món thứ hai", async () => {
    let online = false
    const { mock } = await renderMerchant(ADD, [post({ timeout: true }), list((_r, nth) => (nth === 1 ? page([]) : online ? page([CREATED]) : { networkError: true }))])
    await fill()
    await click(submit())
    expect(screen.getByRole("alert").textContent).toContain(UNKNOWN)
    online = true
    await click(submit())
    expect(posts(mock)).toHaveLength(1)
    expect(screen.getByRole("status").textContent).toContain("Đã gửi Phở gà.")
  })
})

describe("danh mục và quán", () => {
  it("danh mục tải lỗi: ô báo lỗi kèm 'Thử lại', vẫn thêm món được", async () => {
    const { mock } = await renderMerchant(ADD, [menu(failure(500, "INTERNAL_ERROR")), post(created)])
    expect(errors()).toEqual(["Chưa tải được danh mục."])
    expect(button("Thử lại")).toBeTruthy()
    await fill()
    await click(submit())
    expect(posts(mock)[0].categoryId).toBeUndefined()
    expect(screen.getByRole("status").textContent).toContain("Đã gửi Phở gà.")
  })

  it("danh mục đã chọn vừa bị xóa ở nơi khác: tải lại danh mục", async () => {
    const { mock } = await renderMerchant(ADD, [
      menu(ok(categories("Món chính"))),
      post(failure(400, "VALIDATION_ERROR", { errors: [{ field: "categoryId", message: "Danh mục không tồn tại" }] })),
    ])
    await fill()
    expect(mock.count("GET", CATEGORIES_URL)).toBe(1)
    await click(submit())
    expect(mock.count("GET", CATEGORIES_URL)).toBe(2)
  })

  it("quán chưa duyệt: thẻ trạng thái quán thay biểu mẫu", async () => {
    await renderMerchant(ADD, [{ method: "GET", url: RESTAURANT_URL, respond: failure(404, "RESTAURANT_NOT_FOUND") }])
    expect(screen.queryByLabelText("Tên món")).toBeNull()
    expect(screen.getByRole("heading", { name: "Thêm món", level: 1 })).toBeTruthy()
  })
})
