import { focusManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import { documentView, restaurantView } from "@/features/merchant-restaurant/testData"
import {
  advance,
  click,
  CUISINES_URL,
  deferred,
  failure,
  liveObjectUrls,
  ok,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
  wait,
} from "@/test/merchantHarness"
import type { MockAdapter, Reply, Scenario } from "@/test/mockAdapter"

const PROFILE = "/nha-hang/ho-so"
const CERTIFICATE = "FOOD_SAFETY_CERTIFICATE" as const
const LICENSE_URL = `${RESTAURANT_URL}/documents/BUSINESS_LICENSE`
const cuisine = (id: number, name: string, position: number) => ({ id, name, slug: `loai-${id}`, icon: "x", position })
const view = (overrides: Partial<RestaurantView> = {}) =>
  restaurantView({
    cuisines: [cuisine(3, "Đồ uống", 2), cuisine(1, "Cơm", 1)],
    documents: [documentView(1), documentView(2, { docType: CERTIFICATE, fileName: "attp.pdf" })],
    description: "Cơm niêu nóng.\nMở từ 9 giờ.",
    hasLogo: true,
    hasCover: true,
    ...overrides,
  })
const REJECTED = view({
  approvalStatus: "REJECTED",
  operatingStatus: "PAUSED",
  reviewNote: "Giấy phép mờ",
  documents: [documentView(1, { status: "REJECTED", reviewNote: "Ảnh mờ" }), documentView(2, { docType: CERTIFICATE })],
})
const READY = view({ ...REJECTED, documents: [documentView(3, { status: "PENDING" }), documentView(2, { docType: CERTIFICATE })] })
const PENDING = view({ approvalStatus: "PENDING", operatingStatus: "PAUSED" })

const on = (method: string, path: string, respond: Scenario["respond"]): Scenario => ({ method, url: RESTAURANT_URL + path, respond })
const get = (respond: Scenario["respond"]) => on("GET", "", respond)
/** Lần đầu trả `first`, các lần sau trả `then`. */
const once = (first: Reply, then: Reply) => get((_request, nth) => (nth === 1 ? first : then))
const open = (restaurant: RestaurantView, ...scenarios: Scenario[]) => renderMerchant(PROFILE, [...scenarios, get(ok(restaurant))])

const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const region = (name: string) => within(screen.getByRole("region", { name }))
const field = (label: string) => screen.getByLabelText<HTMLInputElement>(label)
const type = (label: string, value: string) => fireEvent.change(field(label), { target: { value } })
const dialogs = () => screen.queryAllByRole("alertdialog")
const dialog = () => within(screen.getByRole("alertdialog"))
const writes = (mock: MockAdapter) => mock.calls.filter((call) => call.method !== "GET")
const bodies = (mock: MockAdapter) => writes(mock).map((call) => call.body)
const editInfo = () => click(region("Thông tin quán").getByRole("button", { name: "Sửa" }))
const editDescription = () => click(region("Mô tả").getByRole("button", { name: "Sửa" }))
const licenses = () => within(screen.getByRole("group", { name: "Giấy phép kinh doanh" }))
const certificates = () => within(screen.getByRole("group", { name: "Giấy chứng nhận an toàn thực phẩm" }))
const STALE = "Hồ sơ vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."

/** Chọn tệp bằng nút đó. */
async function choose(opener: HTMLElement, file: File) {
  const input = opener.parentElement?.querySelector('input[type="file"]')
  const near = opener.previousElementSibling
  fireEvent.change((near instanceof HTMLInputElement ? near : input) as HTMLInputElement, { target: { files: [file] } })
  await advance(20)
}
const image = (name = "moi.png") => new File(["ảnh mới"], name, { type: "image/png" })
const pdf = (name = "giay-moi.pdf") => new File(["giấy mới"], name, { type: "application/pdf" })

beforeEach(startMerchantSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  vi.restoreAllMocks()
  stopMerchantSession()
})

describe("tải trang", () => {
  it("đang tải: khung xương", async () => {
    await open(view(), get(async () => (await wait(500), ok(view()))))
    expect(screen.getByRole("status", { name: "Đang tải hồ sơ quán" })).toBeTruthy()
    await advance(500)
    expect(screen.getByText("0900000000")).toBeTruthy()
  })

  it("tải lỗi: thẻ lỗi, 'Thử lại' tải được", async () => {
    await open(view(), once(failure(503, "DOWN"), ok(view())))
    expect(screen.getByRole("heading", { level: 1, name: "Hồ sơ quán" })).toBeTruthy()
    expect(screen.getByText("Không tải được hồ sơ quán")).toBeTruthy()
    await click(button("Thử lại"))
    expect(screen.getByText("0900000000")).toBeTruthy()
  })

  it("đang xem mà lượt tải sau lỗi: giữ nội dung", async () => {
    const { client } = await open(view(), once(ok(view()), failure(503, "DOWN")))
    await act(() => client.invalidateQueries({ queryKey: ["merchant-restaurant"] }))
    await advance(20)
    expect(screen.getByText("0900000000")).toBeTruthy()
  })
})

describe("ba trạng thái", () => {
  it("đã duyệt: đủ thông tin, loại chính trước, mô tả giữ xuống dòng", async () => {
    await open(view())
    expect(screen.getByRole("heading", { level: 1, name: "Hồ sơ quán" })).toBeTruthy()
    const info = region("Thông tin quán")
    expect(info.getAllByRole("definition").map((item) => item.textContent)).toEqual([
      "0900000000",
      "12 Nguyễn Trãi, Phường Bến Thành, TP. Hồ Chí Minh",
      "15.000₫",
      "Cơm · Đồ uống",
    ])
    expect(info.getByText("Thay đổi có hiệu lực ngay.")).toBeTruthy()
    const text = region("Mô tả").getByText(/Cơm niêu nóng/)
    expect(text.textContent).toBe("Cơm niêu nóng.\nMở từ 9 giờ.")
    expect(text.className).toContain("whitespace-pre-line")
    expect(screen.queryByRole("button", { name: "Gửi duyệt lại" })).toBeNull()
  })

  it("mô tả có thẻ HTML: hiện nguyên chữ", async () => {
    await open(view({ description: "<b>Ngon</b>" }))
    expect(screen.getByText("<b>Ngon</b>")).toBeTruthy()
  })

  it("chưa có ảnh, mô tả: nói rõ, nút 'Thêm …', không gọi ảnh, không có 'Xóa'", async () => {
    const { mock } = await open(view({ hasLogo: false, hasCover: false, description: null }))
    expect(screen.getByText("Chưa có ảnh bìa")).toBeTruthy()
    expect(screen.getByText("Chưa có mô tả")).toBeTruthy()
    expect(button("Thêm ảnh bìa")).toBeTruthy()
    expect(button("Thêm logo")).toBeTruthy()
    expect(screen.queryByRole("button", { name: /^Xóa/ })).toBeNull()
    expect(mock.count("GET", "/logo") + mock.count("GET", "/cover")).toBe(0)
  })

  it("chờ duyệt: chỉ xem, vẫn tải được giấy", async () => {
    await open(PENDING)
    expect(screen.getByText("Hồ sơ đang chờ duyệt. Trong lúc chờ, bạn chưa sửa được.")).toBeTruthy()
    const names = within(screen.getByRole("main")).getAllByRole("button").map((item) => item.getAttribute("aria-label") ?? item.textContent)
    expect(names).toEqual(["Tải xuống giay-1.pdf", "Tải xuống attp.pdf"])
    expect(screen.queryByText("Thay đổi có hiệu lực ngay.")).toBeNull()
  })

  it("bị từ chối: lý do, sửa được, không hứa có hiệu lực ngay", async () => {
    await open(REJECTED)
    expect(screen.getByText("Hồ sơ bị từ chối. Lý do: Giấy phép mờ")).toBeTruthy()
    expect(region("Thông tin quán").getByRole("button", { name: "Sửa" })).toBeTruthy()
    expect(button("Đổi logo")).toBeTruthy()
    expect(licenses().getByText("Lý do: Ảnh mờ")).toBeTruthy()
    expect(screen.queryByText("Thay đổi có hiệu lực ngay.")).toBeNull()
  })
})

describe("sửa thông tin", () => {
  it("nạp sẵn nội dung, chưa đổi gì thì khóa 'Lưu'; 'Hủy' trở lại chỉ xem", async () => {
    const { mock } = await open(view())
    await editInfo()
    expect(field("Tên quán").value).toBe("Cơm Niêu Hương Sen")
    expect(field("Phí giao (đồng)").value).toBe("15.000")
    expect(button("Cơm, loại chính")).toBeTruthy()
    expect(button("Lưu").disabled).toBe(true)
    type("Tên quán", "Tên khác")
    expect(button("Lưu").disabled).toBe(false)
    await click(button("Hủy"))
    expect(screen.queryByLabelText("Tên quán")).toBeNull()
    expect(writes(mock)).toHaveLength(0)
    expect(document.activeElement).toBe(region("Thông tin quán").getByRole("button", { name: "Sửa" }))
  })

  it("lưu: thay toàn bộ, hiện bản mới, không tải lại hồ sơ", async () => {
    const saved = view({ name: "Cơm Niêu Mới", deliveryFee: 0, version: 4 })
    const { mock } = await open(view(), on("PUT", "", ok(saved)))
    await editInfo()
    type("Tên quán", "Cơm Niêu Mới ")
    type("Phí giao (đồng)", "0")
    await click(button("Lưu"))
    expect(bodies(mock)).toEqual([
      {
        version: 3,
        name: "Cơm Niêu Mới",
        phone: "0900000000",
        street: "12 Nguyễn Trãi",
        ward: "Phường Bến Thành",
        province: "TP. Hồ Chí Minh",
        deliveryFee: 0,
        cuisineIds: [1, 3],
      },
    ])
    expect(screen.getByText("Cơm Niêu Mới")).toBeTruthy()
    expect(screen.queryByLabelText("Tên quán")).toBeNull()
    expect(mock.count("GET", RESTAURANT_URL)).toBe(1)
  })

  it("lỗi theo ô gắn đúng ô; bấm đúp một yêu cầu", async () => {
    const { mock } = await open(view(), on("PUT", "", async () => (await wait(300), failure(400, "VALIDATION_ERROR", { errors: [{ field: "phone", message: "Số sai" }] }))))
    await editInfo()
    type("Tên quán", "Tên khác")
    const save = button("Lưu")
    fireEvent.click(save)
    fireEvent.click(save)
    await advance(20)
    expect(field("Tên quán").matches(":disabled")).toBe(true)
    await advance(300)
    expect(writes(mock)).toHaveLength(1)
    expect(document.activeElement).toBe(field("Số điện thoại"))
    expect(screen.getByRole("alert").textContent).toBe("Số sai")
    expect(field("Tên quán").value).toBe("Tên khác")
  })

  it("loại hình của quán không còn trong danh sách: vẫn hiện để bỏ được", async () => {
    await open(view({ cuisines: [cuisine(9, "Món cũ", 1)] }))
    await editInfo()
    await click(button("Món cũ, loại chính"))
    expect(button("Món cũ").getAttribute("aria-pressed")).toBe("false")
  })

  it("danh sách loại hình tải lỗi: vẫn sửa và lưu được phần khác", async () => {
    const { mock } = await open(view(), { method: "GET", url: CUISINES_URL, respond: failure(503, "DOWN") }, on("PUT", "", ok(view({ version: 4 }))))
    await editInfo()
    expect(screen.getByText("Không tải được danh sách loại hình.")).toBeTruthy()
    type("Số điện thoại", "0911111111")
    await click(button("Lưu"))
    expect(bodies(mock)).toEqual([expect.objectContaining({ phone: "0911111111", cuisineIds: [1, 3] })])
  })

  it("mỗi lúc một biểu mẫu: đang sửa thông tin thì khóa 'Sửa' của mô tả", async () => {
    await open(view())
    await editInfo()
    expect(region("Mô tả").getByRole<HTMLButtonElement>("button", { name: "Sửa" }).disabled).toBe(true)
    await click(button("Hủy"))
    await editDescription()
    expect(region("Thông tin quán").getByRole<HTMLButtonElement>("button", { name: "Sửa" }).disabled).toBe(true)
  })
})

describe("bẫy 3.1: một version cho tất cả", () => {
  it("mở biểu mẫu, gạt công tắc, rồi lưu: một PUT với version mới, thành công", async () => {
    const { mock } = await open(
      view(),
      on("PUT", "/operating-status", ok(view({ operatingStatus: "PAUSED", version: 4 }))),
      on("PUT", "", (request) => ((request.body as { version: number }).version === 4 ? ok(view({ name: "Tên mới", operatingStatus: "PAUSED", version: 5 })) : failure(409, "STALE_VERSION")))
    )
    await editInfo()
    type("Tên quán", "Tên mới")
    await click(screen.getByRole("switch", { name: "Nhận đơn" }))
    expect(field("Tên quán").value).toBe("Tên mới")
    await click(button("Lưu"))
    expect(writes(mock).map((call) => call.url.replace(RESTAURANT_URL, ""))).toEqual(["/operating-status", ""])
    expect(screen.queryByText(STALE)).toBeNull()
    expect(screen.getByText("Tên mới")).toBeTruthy()
  })

  it("công tắc đang gửi mà bấm lưu: chờ công tắc xong mới gửi, với version mới", async () => {
    const { mock } = await open(
      view(),
      on("PUT", "/operating-status", async () => (await wait(500), ok(view({ operatingStatus: "PAUSED", version: 4 })))),
      on("PUT", "", ok(view({ name: "Tên mới", version: 5 })))
    )
    await editInfo()
    type("Tên quán", "Tên mới")
    await click(screen.getByRole("switch", { name: "Nhận đơn" }))
    await click(button("Lưu"))
    expect(writes(mock)).toHaveLength(1)
    await advance(500)
    expect(writes(mock)).toHaveLength(2)
    expect(bodies(mock)[1]).toMatchObject({ version: 4, name: "Tên mới" })
  })

  it("đang lưu mà gạt công tắc: công tắc chờ lưu xong", async () => {
    const { mock } = await open(
      view(),
      on("PUT", "", async () => (await wait(500), ok(view({ name: "Tên mới", version: 4 })))),
      on("PUT", "/operating-status", ok(view({ name: "Tên mới", operatingStatus: "PAUSED", version: 5 })))
    )
    await editInfo()
    type("Tên quán", "Tên mới")
    await click(button("Lưu"))
    await click(screen.getByRole("switch", { name: "Nhận đơn" }))
    expect(writes(mock)).toHaveLength(1)
    await advance(500)
    expect(writes(mock)).toHaveLength(2)
    expect(screen.getByText("Tạm ngưng nhận đơn")).toBeTruthy()
  })

  it("đổi logo trong lúc đang sửa thông tin: giữ nội dung, lưu với version mới", async () => {
    const { mock } = await open(view(), on("PUT", "/logo", ok(view({ version: 4 }))), on("PUT", "", ok(view({ version: 5 }))))
    await editInfo()
    type("Tên quán", "Tên mới")
    await choose(button("Đổi logo"), image())
    expect(field("Tên quán").value).toBe("Tên mới")
    await click(button("Lưu"))
    expect(bodies(mock)[1]).toMatchObject({ version: 4, name: "Tên mới" })
  })

  it("thông tin đổi thật ở nơi khác: gửi version lúc mở, nhận STALE, giữ nội dung; lần sau dùng bản vừa tải", async () => {
    const elsewhere = view({ phone: "0922222222", version: 7 })
    const { mock, client } = await open(
      view(),
      once(ok(view()), ok(elsewhere)),
      on("PUT", "", (request) => ((request.body as { version: number }).version === 7 ? ok(view({ name: "Tên mới", version: 8 })) : failure(409, "STALE_VERSION")))
    )
    await editInfo()
    type("Tên quán", "Tên mới")
    await act(() => client.invalidateQueries({ queryKey: ["merchant-restaurant"] }))
    await advance(20)
    await click(button("Lưu"))
    expect(bodies(mock)).toEqual([expect.objectContaining({ version: 3 })])
    expect(screen.getByRole("alert").textContent).toBe(STALE)
    expect(document.activeElement).toBe(screen.getByRole("alert"))
    expect(field("Tên quán").value).toBe("Tên mới")
    expect(field("Số điện thoại").value).toBe("0900000000")
    await click(button("Lưu"))
    expect(bodies(mock)[1]).toMatchObject({ version: 7, name: "Tên mới" })
    expect(screen.queryByLabelText("Tên quán")).toBeNull()
  })

  it("lần lưu trước mất phản hồi nhưng máy chủ đã lưu: bấm lại không tự báo lệch", async () => {
    const saved = view({ name: "Tên mới", version: 4 })
    const { mock } = await open(view(), once(ok(view()), ok(saved)), on("PUT", "", (_request, nth) => (nth === 1 ? { timeout: true } : failure(409, "STALE_VERSION"))))
    await editInfo()
    type("Tên quán", "Tên mới")
    await click(button("Lưu"))
    expect(screen.getByRole("alert").textContent).toBe("Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả.")
    await click(button("Lưu"))
    expect(writes(mock)).toHaveLength(1)
    expect(screen.queryByLabelText("Tên quán")).toBeNull()
    expect(screen.queryByText(STALE)).toBeNull()
  })

  it("lượt đọc đang chạy về muộn không ghi đè bản vừa lưu", async () => {
    const slow = deferred<Reply>()
    const { client } = await open(view(), get((_request, nth) => (nth === 1 ? ok(view()) : slow.promise)), on("PUT", "", ok(view({ name: "Tên mới", version: 4 }))))
    await editInfo()
    type("Tên quán", "Tên mới")
    act(() => void client.invalidateQueries({ queryKey: ["merchant-restaurant"] }))
    await click(button("Lưu"))
    slow.resolve(ok(view()))
    await advance(20)
    expect(screen.getByText("Tên mới")).toBeTruthy()
  })

  it("lượt đọc bắt đầu trong lúc đang lưu, về sau khi lưu xong: không ghi đè bản vừa lưu", async () => {
    const slow = deferred<Reply>()
    const { client, mock } = await open(
      view(),
      get((_request, nth) => (nth === 1 ? ok(view()) : slow.promise)),
      on("PUT", "", async () => (await wait(300), ok(view({ name: "Tên mới", version: 4 }))))
    )
    await editInfo()
    type("Tên quán", "Tên mới")
    await click(button("Lưu"))
    act(() => void client.invalidateQueries({ queryKey: ["merchant-restaurant"] }))
    await advance(20)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(2)
    await advance(300)
    slow.resolve(ok(view()))
    await advance(20)
    expect(screen.getByText("Tên mới")).toBeTruthy()
  })
})

describe("mô tả", () => {
  it("đếm điểm mã, xuống dòng một ký tự; lưu gửi JSON", async () => {
    const { mock } = await open(view(), on("PUT", "/description", ok(view({ description: "Mới\n🍜", version: 4 }))))
    await editDescription()
    expect(field("Mô tả quán").value).toBe("Cơm niêu nóng.\nMở từ 9 giờ.")
    expect(button("Lưu").disabled).toBe(true)
    type("Mô tả quán", "Mới\n🍜")
    expect(screen.getByText("5/500")).toBeTruthy()
    await click(button("Lưu"))
    expect(bodies(mock)).toEqual([{ version: 3, description: "Mới\n🍜" }])
    expect(region("Mô tả").getByText(/Mới/).textContent).toBe("Mới\n🍜")
  })

  it("xóa hết chữ: gửi chuỗi rỗng, hiện 'Chưa có mô tả'", async () => {
    const { mock } = await open(view(), on("PUT", "/description", ok(view({ description: null, version: 4 }))))
    await editDescription()
    type("Mô tả quán", "  ")
    await click(button("Lưu"))
    expect(bodies(mock)).toEqual([{ version: 3, description: "" }])
    expect(screen.getByText("Chưa có mô tả")).toBeTruthy()
  })

  it.each([
    ["a\tb", "Mô tả không được có ký tự tab."],
    ["a".repeat(501), "Mô tả tối đa 500 ký tự"],
  ])("lỗi tại chỗ (%#), không gửi", async (text, message) => {
    const { mock } = await open(view())
    await editDescription()
    type("Mô tả quán", text)
    await click(button("Lưu"))
    expect(screen.getByRole("alert").textContent).toBe(message)
    expect(writes(mock)).toHaveLength(0)
  })

  it("STALE_VERSION: giữ chữ đang nhập", async () => {
    await open(view(), once(ok(view()), ok(view({ description: "Nơi khác", version: 9 }))), on("PUT", "/description", failure(409, "STALE_VERSION")))
    await editDescription()
    type("Mô tả quán", "Của tôi")
    await click(button("Lưu"))
    expect(screen.getByRole("alert").textContent).toBe(STALE)
    expect(field("Mô tả quán").value).toBe("Của tôi")
  })
})

describe("logo, ảnh bìa", () => {
  it.each([
    ["Đổi logo", "/logo", "Logo của quán"],
    ["Đổi ảnh bìa", "/cover", "Ảnh bìa của quán"],
  ])("%s: chọn là gửi, đang gửi thì khóa; xong hiện ảnh vừa chọn mà không tải lại", async (opener, path, alt) => {
    const { mock } = await open(view(), on("PUT", path, async () => (await wait(300), ok(view({ version: 4 })))))
    const before = screen.getByRole("img", { name: alt }).getAttribute("src")
    const chosen = image()
    await choose(button(opener), chosen)
    expect(button("Đang xử lý…").disabled).toBe(true)
    expect(screen.getAllByRole<HTMLButtonElement>("button", { name: "Sửa" }).every((item) => item.disabled)).toBe(true)
    await advance(300)
    expect(writes(mock)).toHaveLength(1)
    expect([...(bodies(mock)[0] as FormData).entries()]).toEqual([
      ["version", "3"],
      ["image", chosen],
    ])
    expect(screen.getByRole("img", { name: alt }).getAttribute("src")).not.toBe(before)
    expect(mock.count("GET", path)).toBe(1)
    expect(button(opener).disabled).toBe(false)
  })

  it("lần đầu thêm logo: hiện ảnh vừa chọn, không gọi GET", async () => {
    const { mock } = await open(view({ hasLogo: false }), on("PUT", "/logo", ok(view({ version: 4 }))))
    await choose(button("Thêm logo"), image())
    expect(screen.getByRole("img", { name: "Logo của quán" }).getAttribute("src")).toMatch(/^blob:/)
    expect(mock.count("GET", "/logo")).toBe(0)
  })

  it("gạt công tắc: không tải lại ảnh; vào lại trang thì tải lại một lần", async () => {
    const { mock, router } = await open(view(), on("PUT", "/operating-status", ok(view({ operatingStatus: "PAUSED", version: 4 }))))
    await click(screen.getByRole("switch", { name: "Nhận đơn" }))
    expect(mock.count("GET", "/logo")).toBe(1)
    await act(() => router.navigate("/nha-hang/don-hang"))
    await act(() => router.navigate(PROFILE))
    await advance(20)
    expect([mock.count("GET", "/logo"), mock.count("GET", "/cover")]).toEqual([2, 2])
  })

  it("tệp sai: báo tại chỗ, không gửi", async () => {
    const { mock } = await open(view())
    await choose(button("Đổi ảnh bìa"), pdf())
    expect(screen.getByRole("alert").textContent).toBe("Chỉ nhận ảnh JPEG hoặc PNG.")
    expect(writes(mock)).toHaveLength(0)
  })

  it.each([
    [failure(413, "PAYLOAD_TOO_LARGE"), "Ảnh quá lớn. Chọn ảnh tối đa 5 MB."],
    [failure(400, "VALIDATION_ERROR", { errors: [{ field: "image", message: "Ảnh hỏng" }] }), "Ảnh hỏng"],
    [{ networkError: true } as const, "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."],
  ])("gửi lỗi (%#): báo, ảnh cũ còn nguyên", async (reply, message) => {
    await open(view(), on("PUT", "/logo", reply))
    const before = screen.getByRole("img", { name: "Logo của quán" }).getAttribute("src")
    await choose(button("Đổi logo"), image())
    expect(screen.getByRole("alert").textContent).toContain(message)
    expect(screen.getByRole("img", { name: "Logo của quán" }).getAttribute("src")).toBe(before)
  })

  it("xóa ảnh bìa: hỏi lại, gửi version mới nhất, bỏ ảnh; thêm lại thì hiện ảnh mới", async () => {
    const { mock, requests } = await open(view(), on("DELETE", "/cover", ok(view({ hasCover: false, version: 4 }))), on("PUT", "/cover", ok(view({ version: 5 }))))
    await click(button("Xóa ảnh bìa"))
    expect(writes(mock)).toHaveLength(0)
    await click(dialog().getByRole("button", { name: "Xóa ảnh bìa" }))
    expect(requests.filter((item) => item.url.endsWith("/cover") && item.params.version !== undefined).map((item) => item.params)).toEqual([{ version: 3 }])
    expect(dialogs()).toHaveLength(0)
    expect(screen.getByText("Chưa có ảnh bìa")).toBeTruthy()
    expect(liveObjectUrls()).toHaveLength(1)
    await choose(button("Thêm ảnh bìa"), image())
    expect(screen.getByRole("img", { name: "Ảnh bìa của quán" })).toBeTruthy()
    expect(mock.count("GET", "/cover")).toBe(1)
  })

  it("xóa ảnh bìa rồi nơi khác thêm ảnh khác: tải ảnh mới, không hiện lại ảnh đã xóa", async () => {
    const waiting = view({ documents: [documentView(1), documentView(5, { status: "PENDING" })] })
    const { mock } = await open(
      waiting,
      once(ok(waiting), ok(view({ ...waiting, version: 5 }))),
      on("DELETE", "/cover", ok(view({ ...waiting, hasCover: false, version: 4 })))
    )
    await click(button("Xóa ảnh bìa"))
    await click(dialog().getByRole("button", { name: "Xóa ảnh bìa" }))
    expect(screen.getByText("Chưa có ảnh bìa")).toBeTruthy()
    expect(mock.count("GET", "/cover")).toBe(1)
    await advance(15_100)
    expect(screen.getByRole("img", { name: "Ảnh bìa của quán" })).toBeTruthy()
    expect(mock.count("GET", "/cover")).toBe(2)
  })
})

describe("giấy tờ", () => {
  const two = view({
    documents: [
      documentView(5, { status: "PENDING", fileName: "moi.pdf", uploadedAt: "2026-12-27T02:00:00Z" }),
      documentView(1),
      documentView(2, { docType: CERTIFICATE }),
      documentView(6, { docType: CERTIFICATE, status: "REJECTED", reviewNote: "Hết hạn", uploadedAt: "2026-12-26T02:00:00Z" }),
    ],
  })

  it("mỗi loại có thể có hai giấy: đang có hiệu lực trước, giấy mới sau", async () => {
    await open(two)
    expect(licenses().getAllByRole("listitem").map((item) => item.textContent)).toEqual([
      expect.stringMatching(/giay-1\.pdf.*Đã duyệt.*21\/11\/2026/),
      expect.stringMatching(/moi\.pdf.*Chờ duyệt.*27\/12\/2026/),
    ])
    const [, rejected] = certificates().getAllByRole("listitem")
    expect(rejected.textContent).toContain("Bị từ chối")
    expect(rejected.textContent).toContain("Lý do: Hết hạn")
  })

  it("nộp giấy mới: hỏi lại có tên tệp, báo sẽ thay giấy đang chờ; xong tải lại hồ sơ, không ghi DocumentView vào bản đệm", async () => {
    const after = view({ documents: [documentView(1), documentView(9, { status: "PENDING", fileName: "giay-moi.pdf" }), documentView(2, { docType: CERTIFICATE })] })
    const { mock, client } = await open(two, once(ok(two), ok(after)), on("POST", "/documents/BUSINESS_LICENSE", { status: 201, data: documentView(9, { status: "PENDING" }) }))
    await choose(licenses().getByRole("button", { name: /^Nộp giấy mới/ }), pdf())
    expect(writes(mock)).toHaveLength(0)
    expect(dialog().getByText(/giay-moi\.pdf/).textContent).toContain("Giấy đang chờ duyệt sẽ bị thay.")
    await click(dialog().getByRole("button", { name: "Nộp giấy mới" }))
    expect(mock.count("POST", LICENSE_URL)).toBe(1)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(2)
    expect(dialogs()).toHaveLength(0)
    expect(licenses().getByText("giay-moi.pdf")).toBeTruthy()
    expect(client.getQueryData<RestaurantView>(["merchant-restaurant", 42])).toEqual(after)
  })

  it("không có giấy chờ duyệt: hộp thoại không nói về việc thay; 'Hủy' thì không gửi", async () => {
    const { mock } = await open(view())
    await choose(licenses().getByRole("button", { name: /^Nộp giấy mới/ }), pdf())
    expect(screen.getByRole("alertdialog").textContent).not.toContain("sẽ bị thay")
    await click(dialog().getByRole("button", { name: "Hủy" }))
    expect(dialogs()).toHaveLength(0)
    expect(writes(mock)).toHaveLength(0)
  })

  it("hồ sơ bị từ chối: 'Thay giấy'; giấy đã duyệt thì khóa kèm câu giải thích", async () => {
    await open(REJECTED)
    expect(licenses().getByRole<HTMLButtonElement>("button", { name: /^Thay giấy/ }).disabled).toBe(false)
    expect(certificates().getByRole<HTMLButtonElement>("button", { name: /^Thay giấy/ }).disabled).toBe(true)
    expect(certificates().getByText("Giấy đã duyệt, không cần nộp lại.")).toBeTruthy()
  })

  it("tệp sai: báo ở đúng loại giấy, không mở hộp thoại", async () => {
    await open(view())
    await choose(certificates().getByRole("button", { name: /^Nộp giấy mới/ }), new File(["x"], "a.txt", { type: "text/plain" }))
    expect(certificates().getByRole("alert").textContent).toBe("Chỉ nhận tệp PDF, JPEG hoặc PNG.")
    expect(licenses().queryByRole("alert")).toBeNull()
    expect(dialogs()).toHaveLength(0)
  })

  it.each([
    [failure(413, "PAYLOAD_TOO_LARGE"), "Tệp quá lớn. Chọn tệp tối đa 10 MB."],
    [failure(400, "VALIDATION_ERROR", { errors: [{ field: "file", message: "Nội dung tệp không đúng loại" }] }), "Nội dung tệp không đúng loại"],
    [failure(409, "DOCUMENT_LOCKED"), "Giấy này đã được duyệt, không cần nộp lại."],
  ])("máy chủ từ chối tệp (%#): đóng hộp thoại, báo ở loại giấy đó", async (reply, message) => {
    await open(view(), on("POST", "/documents/BUSINESS_LICENSE", reply))
    await choose(licenses().getByRole("button", { name: /^Nộp giấy mới/ }), pdf())
    await click(dialog().getByRole("button", { name: "Nộp giấy mới" }))
    expect(dialogs()).toHaveLength(0)
    expect(licenses().getByRole("alert").textContent).toBe(message)
  })

  it("mất mạng khi nộp: hộp thoại còn đó để bấm lại, không tự gửi lại", async () => {
    const { mock } = await open(view(), on("POST", "/documents/BUSINESS_LICENSE", { networkError: true }))
    await choose(licenses().getByRole("button", { name: /^Nộp giấy mới/ }), pdf())
    await click(dialog().getByRole("button", { name: "Nộp giấy mới" }))
    await advance(10_000)
    expect(dialog().getByRole("alert").textContent).toContain("Không kết nối được tới hệ thống")
    expect(writes(mock)).toHaveLength(1)
  })

  it("tải xuống: đang tải thì khóa nút đó; lưu đúng tên, thu hồi địa chỉ", async () => {
    const { mock } = await open(view({ hasLogo: false, hasCover: false }), on("GET", "/documents/2/file", async () => (await wait(300), ok(new Blob(["giấy"])))))
    const saved: string[] = []
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (this: HTMLAnchorElement) {
      saved.push(this.download)
      expect(liveObjectUrls()).toEqual([this.href])
    })
    const download = button("Tải xuống attp.pdf")
    await click(download)
    fireEvent.click(download)
    expect(download.disabled).toBe(true)
    expect(button("Tải xuống giay-1.pdf").disabled).toBe(false)
    await advance(400)
    expect(saved).toEqual(["attp.pdf"])
    expect(mock.count("GET", "/documents/2/file")).toBe(1)
    expect(liveObjectUrls()).toEqual([])
    expect(download.disabled).toBe(false)
  })

  it("tải xuống lỗi DOCUMENT_FILE_MISSING (thân lỗi là blob): báo ở giấy đó, bấm lại được", async () => {
    const body = new Blob([JSON.stringify({ code: "DOCUMENT_FILE_MISSING", message: "x" })])
    await open(view(), on("GET", "/documents/1/file", { status: 500, data: body }))
    await click(button("Tải xuống giay-1.pdf"))
    await advance(50)
    expect(licenses().getByRole("alert").textContent).toBe("Không đọc được tệp này.")
    expect(button("Tải xuống giay-1.pdf").disabled).toBe(false)
  })
})

describe("gửi duyệt lại", () => {
  const resubmit = () => button("Gửi duyệt lại")

  it("còn giấy bị từ chối: khóa kèm lý do", async () => {
    await open(REJECTED)
    expect(resubmit().disabled).toBe(true)
    expect(screen.getByText("Thay giấy bị từ chối rồi mới gửi lại được.")).toBeTruthy()
  })

  it("đang mở biểu mẫu sửa: khóa kèm lý do; hủy thì mở lại", async () => {
    await open(READY)
    expect(resubmit().disabled).toBe(false)
    await editInfo()
    expect(resubmit().disabled).toBe(true)
    expect(screen.getByText("Lưu hoặc hủy phần đang sửa trước.")).toBeTruthy()
    await click(button("Hủy"))
    expect(resubmit().disabled).toBe(false)
  })

  it("đang có thao tác ghi khác: khóa", async () => {
    await open(READY, on("PUT", "/logo", async () => (await wait(300), ok(READY))))
    await choose(button("Đổi logo"), image())
    expect(resubmit().disabled).toBe(true)
    await advance(300)
    expect(resubmit().disabled).toBe(false)
  })

  it("hỏi lại rồi gửi với version mới nhất; thành hồ sơ chờ duyệt", async () => {
    const { mock } = await open(READY, on("POST", "/resubmit", ok(view({ ...PENDING, version: 4 }))))
    await click(resubmit())
    expect(dialog().getByText("Trong lúc chờ duyệt bạn không sửa được hồ sơ.")).toBeTruthy()
    await click(dialog().getByRole("button", { name: "Gửi duyệt lại" }))
    expect(bodies(mock)).toEqual([{ version: 3 }])
    expect(dialogs()).toHaveLength(0)
    expect(screen.getByText("Hồ sơ đang chờ duyệt. Trong lúc chờ, bạn chưa sửa được.")).toBeTruthy()
    expect(screen.getByText("Đã gửi duyệt lại hồ sơ.")).toBeTruthy()
    expect(screen.queryByText(/ở nơi khác/)).toBeNull()
  })

  it.each([
    ["DOCUMENTS_REJECTED", REJECTED, "Còn giấy bị từ chối. Thay giấy rồi gửi lại."],
    ["STALE_VERSION", view({ ...READY, version: 9 }), STALE],
    ["RESTAURANT_STATE_INVALID", view(), "Hồ sơ vừa đổi trạng thái."],
  ])("%s: đóng hộp thoại, tải lại hồ sơ và báo", async (code, latest, message) => {
    const { mock } = await open(READY, once(ok(READY), ok(latest)), on("POST", "/resubmit", failure(409, code)))
    await click(resubmit())
    await click(dialog().getByRole("button", { name: "Gửi duyệt lại" }))
    expect(dialogs()).toHaveLength(0)
    expect(screen.getByRole("alert").textContent).toContain(message)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(2)
    if (code === "DOCUMENTS_REJECTED") expect(resubmit().disabled).toBe(true)
  })
})

describe("hỏi lại mỗi 15 giây khi đang chờ quản trị viên", () => {
  const waitingDocument = view({ documents: [documentView(1), documentView(5, { status: "PENDING" })] })

  it.each([
    ["hồ sơ chờ duyệt", PENDING, 3],
    ["có giấy chờ duyệt", waitingDocument, 3],
    ["đã duyệt, không chờ gì", view(), 1],
    ["bị từ chối, chưa thay giấy", REJECTED, 1],
  ])("%s", async (_name, restaurant, expected) => {
    const { mock } = await open(restaurant)
    await advance(30_100)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(expected)
  })

  it("tab ẩn, hoặc sang trang khác: ngừng", async () => {
    const { mock, router } = await open(PENDING)
    act(() => focusManager.setFocused(false))
    await advance(45_000)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(1)
    act(() => focusManager.setFocused(true))
    await advance(20)
    await act(() => router.navigate("/nha-hang/don-hang"))
    const before = mock.count("GET", RESTAURANT_URL)
    await advance(45_000)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(before)
  })

  it("vừa được duyệt: sửa được, công tắc nhận đơn hiện ra, ngừng hỏi", async () => {
    const { mock } = await open(PENDING, once(ok(PENDING), ok(view({ operatingStatus: "PAUSED", version: 5 }))))
    expect(screen.queryByRole("switch")).toBeNull()
    await advance(15_100)
    expect(screen.getByRole("switch", { name: "Nhận đơn" })).toBeTruthy()
    expect(region("Thông tin quán").getByRole("button", { name: "Sửa" })).toBeTruthy()
    await advance(30_000)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(2)
  })

  it("không ghi đè nội dung đang nhập", async () => {
    await open(waitingDocument, once(ok(waitingDocument), ok(view({ ...waitingDocument, name: "Tên nơi khác", version: 8 }))))
    await editInfo()
    type("Tên quán", "Tên của tôi")
    await advance(15_100)
    expect(field("Tên quán").value).toBe("Tên của tôi")
  })
})

describe("câu báo thành công khi quản trị viên trả lời", () => {
  const SENT = "Đã nộp giấy mới. Chờ quản trị viên duyệt."
  const withDocument = (id: number, status: "PENDING" | "APPROVED" | "REJECTED") => view({ documents: [documentView(1), documentView(id, { status })] })
  /** Máy chủ trả hồ sơ hiện tại; đổi bằng `server.now`. */
  async function openLive(first: RestaurantView, ...scenarios: Scenario[]) {
    const server = { now: first }
    const harness = await open(first, get(() => ok(server.now)), ...scenarios)
    return { ...harness, server }
  }
  async function submitLicense() {
    await choose(licenses().getByRole("button", { name: /^Nộp giấy mới/ }), pdf())
    await click(dialog().getByRole("button", { name: "Nộp giấy mới" }))
  }

  it("gửi duyệt lại rồi hồ sơ được duyệt: câu báo mất", async () => {
    const { server } = await openLive(READY, on("POST", "/resubmit", ok(PENDING)))
    await click(button("Gửi duyệt lại"))
    await click(dialog().getByRole("button", { name: "Gửi duyệt lại" }))
    expect(screen.getByText("Đã gửi duyệt lại hồ sơ.")).toBeTruthy()
    server.now = view({ version: 5 })
    await advance(15_100)
    expect(screen.getByRole("switch", { name: "Nhận đơn" })).toBeTruthy()
    expect(screen.queryByText("Đã gửi duyệt lại hồ sơ.")).toBeNull()
  })

  it.each([
    ["REJECTED", "Bị từ chối"],
    ["APPROVED", "Đã duyệt"],
  ] as const)("nộp giấy mới rồi giấy thành %s: câu báo mất cùng lúc", async (status, label) => {
    const { server } = await openLive(view(), on("POST", "/documents/BUSINESS_LICENSE", () => ((server.now = withDocument(9, "PENDING")), { status: 201, data: documentView(9) })))
    await submitLicense()
    expect(screen.getByText(SENT)).toBeTruthy()
    server.now = withDocument(9, status)
    await advance(15_100)
    expect(licenses().queryByText("Chờ duyệt")).toBeNull()
    expect(licenses().getAllByText(label).length).toBeGreaterThan(0)
    expect(screen.queryByText(SENT)).toBeNull()
  })

  it("nộp giấy thay giấy đang chờ: câu báo còn sau khi hồ sơ tải lại", async () => {
    const { server, mock } = await openLive(
      withDocument(5, "PENDING"),
      on("POST", "/documents/BUSINESS_LICENSE", () => ((server.now = withDocument(9, "PENDING")), { status: 201, data: documentView(9) }))
    )
    await submitLicense()
    expect(licenses().getByText("giay-9.pdf")).toBeTruthy()
    expect(licenses().queryByText("giay-5.pdf")).toBeNull()
    expect(mock.count("GET", RESTAURANT_URL)).toBe(2)
    expect(screen.getByText(SENT)).toBeTruthy()
  })

  it("nộp giấy thay giấy đang chờ, lần tải lại đầu hỏng: câu báo còn khi hồ sơ mới về sau", async () => {
    const before = withDocument(5, "PENDING")
    await open(
      before,
      get((_request, nth) => (nth === 1 ? ok(before) : nth <= 3 ? { networkError: true } : ok(withDocument(9, "PENDING")))),
      on("POST", "/documents/BUSINESS_LICENSE", { status: 201, data: documentView(9) })
    )
    await submitLicense()
    expect(licenses().getByText("giay-5.pdf")).toBeTruthy()
    expect(screen.getByText(SENT)).toBeTruthy()
    await advance(15_100)
    expect(licenses().getByText("giay-9.pdf")).toBeTruthy()
    expect(licenses().queryByText("giay-5.pdf")).toBeNull()
    expect(screen.getByText(SENT)).toBeTruthy()
  })

  it("chủ quán gạt công tắc nhận đơn: câu báo còn", async () => {
    await openLive(view(), on("PUT", "/logo", ok(view({ version: 4 }))), on("PUT", "/operating-status", ok(view({ operatingStatus: "PAUSED", version: 5 }))))
    await choose(button("Đổi logo"), image())
    await click(screen.getByRole("switch", { name: "Nhận đơn" }))
    expect(screen.getByRole("switch", { name: "Nhận đơn" }).getAttribute("aria-checked")).toBe("false")
    expect(screen.getByText("Đã lưu logo.")).toBeTruthy()
  })

  it("lượt hỏi định kỳ không có gì đổi: câu báo còn", async () => {
    const { mock } = await openLive(withDocument(5, "PENDING"), on("PUT", "/logo", ok(withDocument(5, "PENDING"))))
    await choose(button("Đổi logo"), image())
    await advance(30_100)
    expect(mock.count("GET", RESTAURANT_URL)).toBe(3)
    expect(screen.getByText("Đã lưu logo.")).toBeTruthy()
  })

  it("câu lỗi đang hiện: không gỡ", async () => {
    const { server } = await openLive(withDocument(5, "PENDING"), on("PUT", "/logo", failure(500, "INTERNAL_ERROR")))
    await choose(button("Đổi logo"), image())
    const text = screen.getByRole("alert").textContent
    server.now = withDocument(5, "REJECTED")
    await advance(15_100)
    expect(licenses().getByText("Bị từ chối")).toBeTruthy()
    expect(screen.getByRole("alert").textContent).toBe(text)
  })
})

describe("chuyển sang chờ duyệt ở nơi khác", () => {
  const MOVED = "Hồ sơ vừa chuyển sang chờ duyệt ở nơi khác nên phần đang làm đã đóng."

  it("đang sửa: đóng biểu mẫu và báo", async () => {
    await open(READY, once(ok(READY), ok(PENDING)))
    await editInfo()
    type("Tên quán", "Tên mới")
    await advance(15_100)
    expect(screen.queryByLabelText("Tên quán")).toBeNull()
    expect(screen.getByText(MOVED)).toBeTruthy()
  })

  it("đang mở hộp thoại: đóng và báo", async () => {
    await open(READY, once(ok(READY), ok(PENDING)))
    await click(button("Gửi duyệt lại"))
    await advance(15_100)
    expect(dialogs()).toHaveLength(0)
    expect(screen.getByText(MOVED)).toBeTruthy()
  })

  it("lưu nhận RESTAURANT_LOCKED: tải lại, đóng biểu mẫu và báo", async () => {
    await open(READY, once(ok(READY), ok(PENDING)), on("PUT", "", failure(409, "RESTAURANT_LOCKED")))
    await editInfo()
    type("Tên quán", "Tên mới")
    await click(button("Lưu"))
    expect(screen.queryByLabelText("Tên quán")).toBeNull()
    expect(screen.getByText(MOVED)).toBeTruthy()
  })
})

describe("bẫy 3.6: mở lần lượt hai hộp thoại khác nhau", () => {
  it("xóa logo, xóa ảnh bìa, nộp giấy, gửi lại: không còn hộp nào, không trùng key", async () => {
    const errors = vi.spyOn(console, "error").mockImplementation(() => {})
    await open(READY)
    const openers = [
      () => click(button("Xóa logo")),
      () => click(button("Xóa ảnh bìa")),
      () => choose(licenses().getByRole("button", { name: /^Thay giấy/ }), pdf()),
      () => click(button("Gửi duyệt lại")),
    ]
    for (const opener of openers) {
      await opener()
      expect(dialogs()).toHaveLength(1)
      await click(dialog().getByRole("button", { name: "Hủy" }))
      expect(dialogs()).toHaveLength(0)
    }
    expect(errors.mock.calls.filter(([text]) => String(text).includes("same key"))).toEqual([])
  })
})

describe("thẻ trạng thái ở các trang khác", () => {
  it.each([PENDING, REJECTED])("hồ sơ chưa dùng được (%#): có nút tới Hồ sơ quán", async (restaurant) => {
    await renderMerchant("/nha-hang/mon-an", [get(ok(restaurant))])
    expect(screen.getByRole("link", { name: "Tới Hồ sơ quán" }).getAttribute("href")).toBe(PROFILE)
  })
})
