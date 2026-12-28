import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { dish } from "@/features/merchant-flash-sale/testData"
import { advance, click, DISHES_URL, failure, ok, renderMerchant, startMerchantSession, stopMerchantSession } from "@/test/merchantHarness"
import type { Reply, Scenario } from "@/test/mockAdapter"

const EDIT = "/nha-hang/mon-an/31/sua?trang=3"
const LIST = "/nha-hang/mon-an?trang=3"
const URL_31 = `${DISHES_URL}/31`
const get = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: URL_31, respond })
const put = (respond: Scenario["respond"]): Scenario => ({ method: "PUT", url: URL_31, respond })
const never = () => new Promise<Reply>(() => {})

const APPROVED = dish(31, { name: "Phở gà", description: "Dòng một\r\nDòng hai", version: 4 })
const REJECTED: MerchantDish = { ...APPROVED, approvalStatus: "REJECTED", reviewNote: "Ảnh món không rõ" }
const resubmitted = (name = "Phở gà ta") => ok({ ...APPROVED, name, version: 5, approvalStatus: "PENDING", reviewNote: null })

const box = (label: string) => screen.getByLabelText<HTMLInputElement>(label)
const button = (name: string) => screen.getByRole<HTMLButtonElement>("button", { name })
const save = () => button("Lưu và gửi duyệt")
const type = (label: string, value: string) => fireEvent.change(box(label), { target: { value } })
const confirmation = () => within(screen.getByRole("alertdialog"))
const confirm = () => click(confirmation().getByRole("button", { name: "Gửi duyệt lại" }))
const puts = (mock: { calls: Array<{ method: string; body: unknown }> }) =>
  mock.calls.filter((call) => call.method === "PUT").map((call) => Object.fromEntries((call.body as FormData).entries()))

async function choose(file: File) {
  fireEvent.change(document.querySelector('input[type="file"]') as HTMLInputElement, { target: { files: [file] } })
  await advance(20)
}

beforeEach(startMerchantSession)
afterEach(stopMerchantSession)

describe("mở trang sửa", () => {
  it("nạp tên, mô tả, ảnh đang có; không có ô giá và danh mục", async () => {
    await renderMerchant(EDIT, [get(ok(APPROVED))])
    expect(screen.getByRole("heading", { name: "Sửa món", level: 1 })).toBeTruthy()
    expect([box("Tên món").value, box("Mô tả (không bắt buộc)").value]).toEqual(["Phở gà", "Dòng một\nDòng hai"])
    expect(screen.getByRole("img", { name: "Phở gà" }).getAttribute("src")).toMatch(/\/dishes\/31\/image$/)
    expect(screen.queryByLabelText(/^Giá/)).toBeNull()
    expect(screen.queryByLabelText(/^Danh mục/)).toBeNull()
    expect(screen.getByText("Đổi giá và danh mục ngay trong danh sách món.")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Quay lại Món ăn" }).getAttribute("href")).toBe(LIST)
    expect(screen.getByRole("link", { name: "Hủy" }).getAttribute("href")).toBe(LIST)
  })

  it.each(["abc", "0", "-1", "1.5", "99999999999999999999"])("mã %s: không tìm thấy, không gọi API", async (id) => {
    const { mock } = await renderMerchant(`/nha-hang/mon-an/${id}/sua`)
    expect(screen.getByText("Không tìm thấy món này")).toBeTruthy()
    expect(mock.calls.filter((call) => call.url.includes("/dishes"))).toEqual([])
  })

  it("món không còn (404)", async () => {
    await renderMerchant(EDIT, [get(failure(404, "DISH_NOT_FOUND"))])
    expect(screen.getByText("Không tìm thấy món này")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Về danh sách món" }).getAttribute("href")).toBe(LIST)
  })

  it("tải lỗi: 'Thử lại' tải lại", async () => {
    await renderMerchant(EDIT, [get((_r, nth) => (nth === 1 ? failure(500, "INTERNAL_ERROR") : ok(APPROVED)))])
    await click(button("Thử lại"))
    expect(box("Tên món").value).toBe("Phở gà")
  })

  it.each([
    ["PENDING", null, "Món đang chờ duyệt nên chưa sửa được."],
    ["REMOVED", "Vi phạm quy định", "Món đã bị gỡ nên không sửa được. Hãy tạo món mới."],
  ] as const)("món %s: không có biểu mẫu, nói vì sao, nút về danh sách", async (approvalStatus, reviewNote, text) => {
    await renderMerchant(EDIT, [get(ok({ ...APPROVED, approvalStatus, reviewNote }))])
    expect(screen.getByText(text)).toBeTruthy()
    expect(screen.queryByText(/^Lý do:/)?.textContent ?? null).toBe(reviewNote && `Lý do: ${reviewNote}`)
    expect(screen.queryByLabelText("Tên món")).toBeNull()
    expect(screen.getByRole("link", { name: "Về danh sách món" }).getAttribute("href")).toBe(LIST)
  })

  it.each([
    ["Ảnh món không rõ", "Món bị từ chối. Lý do: Ảnh món không rõ"],
    [null, "Món bị từ chối."],
    ["", "Món bị từ chối."],
  ])("món bị từ chối, lý do %j: dải báo nói rõ món bị từ chối", async (reviewNote, text) => {
    await renderMerchant(EDIT, [get(ok({ ...REJECTED, reviewNote }))])
    expect(screen.getByText(text).closest('[role="note"]')).not.toBeNull()
    expect(box("Tên món").value).toBe("Phở gà")
  })

  it("bản đệm cũ không vào biểu mẫu: chờ lượt tải của trang", async () => {
    const { client, router } = await renderMerchant("/nha-hang/mon-an", [get(ok(APPROVED))])
    client.setQueryData(["merchant-dishes", 42, "dish", 31], { ...APPROVED, version: 1, name: "Tên cũ" })
    await act(() => router.navigate(EDIT))
    await advance(20)
    expect(box("Tên món").value).toBe("Phở gà")
  })
})

describe("có gì để lưu", () => {
  it("chưa đổi thì khóa nút; đổi rồi trả lại như cũ cũng khóa", async () => {
    await renderMerchant(EDIT, [get(ok(APPROVED))])
    expect(save().disabled).toBe(true)
    type("Tên món", "Phở gà ta")
    expect(save().disabled).toBe(false)
    type("Tên món", "Phở gà ")
    expect(save().disabled).toBe(true)
    type("Mô tả (không bắt buộc)", "Dòng một")
    expect(save().disabled).toBe(false)
    type("Mô tả (không bắt buộc)", "Dòng một\nDòng hai")
    expect(save().disabled).toBe(true)
    await choose(new File(["x"], "a.png", { type: "image/png" }))
    expect(save().disabled).toBe(false)
  })
})

describe("gửi duyệt lại", () => {
  it("món đã duyệt: hỏi lại trước; thân có version, không có image; xong thì báo kèm nút về đúng trang", async () => {
    const { mock } = await renderMerchant(EDIT, [get(ok(APPROVED)), put(resubmitted())])
    type("Tên món", "Phở gà ta")
    await click(save())
    expect(confirmation().getByText("Gửi duyệt lại Phở gà?")).toBeTruthy()
    expect(confirmation().getByText("Món sẽ tạm ẩn với khách cho tới khi được duyệt lại.")).toBeTruthy()
    expect(puts(mock)).toEqual([])
    await confirm()
    expect(puts(mock)).toEqual([{ version: "4", name: "Phở gà ta", description: "Dòng một\nDòng hai" }])
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.getByText("Đã gửi duyệt lại Phở gà ta.")).toBeTruthy()
    expect(screen.queryByLabelText("Tên món")).toBeNull()
    expect(screen.getByRole("link", { name: "Về danh sách món" }).getAttribute("href")).toBe(LIST)
  })

  it("đã bấm 'Hủy' thì nút xác nhận đang mờ dần không gửi nữa", async () => {
    // jsdom không chạy hiệu ứng: đặt tên hiệu ứng theo trạng thái để Radix giữ hộp thoại lại như trình duyệt thật.
    const realStyle = window.getComputedStyle.bind(window)
    const spy = vi.spyOn(window, "getComputedStyle").mockImplementation((element, pseudo) =>
      Object.defineProperty(realStyle(element, pseudo), "animationName", { get: () => `hieu-ung-${element.getAttribute("data-state")}` })
    )
    const { mock } = await renderMerchant(EDIT, [get(ok(APPROVED)), put(resubmitted())])
    type("Tên món", "Phở gà ta")
    await click(save())
    const send = confirmation().getByRole("button", { name: "Gửi duyệt lại" })
    await click(confirmation().getByRole("button", { name: "Hủy" }))
    expect(send.isConnected).toBe(true)
    await click(send)
    expect(puts(mock)).toEqual([])
    spy.mockRestore()
  })

  it("món bị từ chối: gửi luôn, bấm đúp một yêu cầu, ảnh mới có trong thân", async () => {
    const { mock } = await renderMerchant(EDIT, [get(ok(REJECTED)), put(resubmitted("Phở gà"))])
    const image = new File(["x"], "a.png", { type: "image/png" })
    await choose(image)
    const control = save()
    act(() => {
      control.click()
      control.click()
    })
    await advance(20)
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(puts(mock)).toHaveLength(1)
    expect(puts(mock)[0].image).toBe(image)
    expect(screen.getByText("Đã gửi duyệt lại Phở gà.")).toBeTruthy()
  })

  it("lỗi theo ô: đóng hộp thoại, con trỏ vào ô, giữ nội dung", async () => {
    await renderMerchant(EDIT, [get(ok(APPROVED)), put(failure(400, "VALIDATION_ERROR", { errors: [{ field: "name", message: "Tên sai" }] }))])
    type("Tên món", "Phở gà ta")
    await click(save())
    await confirm()
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.getByRole("alert").textContent).toBe("Tên sai")
    await advance(20)
    expect(document.activeElement).toBe(box("Tên món"))
    expect(box("Tên món").value).toBe("Phở gà ta")
  })

  it("ảnh quá lớn (413): lỗi ở ô ảnh, giữ ảnh đã chọn", async () => {
    await renderMerchant(EDIT, [get(ok(REJECTED)), put(failure(413, "PAYLOAD_TOO_LARGE"))])
    await choose(new File(["x"], "a.png", { type: "image/png" }))
    await click(save())
    expect(screen.getAllByRole("alert").at(-1)?.textContent).toBe("Ảnh quá lớn. Chọn ảnh tối đa 5 MB.")
    expect(screen.getByRole("img", { name: "Ảnh món đã chọn" })).toBeTruthy()
  })

  it("mất mạng: giữ hộp thoại để bấm lại", async () => {
    const { mock } = await renderMerchant(EDIT, [get(ok(APPROVED)), put((_r, nth) => (nth === 1 ? { networkError: true } : resubmitted()))])
    type("Tên món", "Phở gà ta")
    await click(save())
    await confirm()
    expect(confirmation().getByRole("alert").textContent).toBe("Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại.")
    await confirm()
    expect(puts(mock)).toHaveLength(2)
    expect(screen.getByText("Đã gửi duyệt lại Phở gà ta.")).toBeTruthy()
  })
})

describe("món đổi ở nơi khác", () => {
  it("STALE_VERSION: giữ nội dung, báo kèm nút; 'Tải lại món' nạp bản mới, lần sau gửi version mới", async () => {
    const fresh = { ...APPROVED, version: 9, name: "Phở gà đặc biệt", description: null }
    const { mock } = await renderMerchant(EDIT, [
      get((_r, nth) => ok(nth === 1 ? APPROVED : fresh)),
      put((_r, nth) => (nth === 1 ? failure(409, "STALE_VERSION") : resubmitted())),
    ])
    type("Tên món", "Phở gà ta")
    await click(save())
    await confirm()
    expect(screen.queryByRole("alertdialog")).toBeNull()
    expect(screen.getByRole("alert").textContent).toContain("Món vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa.")
    expect(box("Tên món").value).toBe("Phở gà ta")

    await click(button("Tải lại món"))
    expect([box("Tên món").value, box("Mô tả (không bắt buộc)").value]).toEqual(["Phở gà đặc biệt", ""])
    expect(screen.queryByRole("alert")).toBeNull()
    type("Tên món", "Phở gà ta")
    await click(save())
    await confirm()
    expect(puts(mock).map((body) => body.version)).toEqual(["4", "9"])
  })

  it("tải lại thấy món đã về chờ duyệt: thay biểu mẫu bằng thẻ khóa", async () => {
    await renderMerchant(EDIT, [get((_r, nth) => ok(nth === 1 ? REJECTED : { ...APPROVED, approvalStatus: "PENDING" })), put(failure(409, "STALE_VERSION"))])
    type("Tên món", "Phở gà ta")
    await click(save())
    await click(button("Tải lại món"))
    expect(screen.getByText("Món đang chờ duyệt nên chưa sửa được.")).toBeTruthy()
    expect(screen.queryByLabelText("Tên món")).toBeNull()
  })

  it("nội dung đang nhập không bị ghi đè: không hỏi định kỳ, có dữ liệu mới cũng giữ", async () => {
    const { mock, client } = await renderMerchant(EDIT, [get((_r, nth) => (nth === 1 ? ok(APPROVED) : ok({ ...APPROVED, name: "Tên từ nơi khác", version: 8 })))])
    type("Tên món", "Phở gà ta")
    await advance(60_000)
    expect(mock.count("GET", "/dishes/31")).toBe(1)
    await act(() => client.invalidateQueries({ queryKey: ["merchant-dishes"] }))
    await advance(20)
    expect(mock.count("GET", "/dishes/31")).toBe(2)
    expect(box("Tên món").value).toBe("Phở gà ta")
  })

  it("đang tải: khung xương", async () => {
    await renderMerchant(EDIT, [get(never)])
    expect(screen.getByRole("status", { name: "Đang tải món" })).toBeTruthy()
  })
})
