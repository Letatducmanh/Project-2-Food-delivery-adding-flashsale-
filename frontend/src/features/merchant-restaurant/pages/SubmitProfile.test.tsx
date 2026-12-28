import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import { documentView, restaurantView } from "@/features/merchant-restaurant/testData"
import {
  advance,
  click,
  CUISINE_TYPES,
  CUISINES_URL,
  failure,
  ok,
  renderMerchant,
  RESTAURANT_URL,
  startMerchantSession,
  stopMerchantSession,
  wait,
} from "@/test/merchantHarness"
import type { MockAdapter, Reply, Scenario } from "@/test/mockAdapter"

const PROFILE = "/nha-hang/ho-so"
const NOT_FOUND = failure(404, "RESTAURANT_NOT_FOUND")
const SUBMITTED = restaurantView({
  version: 0,
  approvalStatus: "PENDING",
  operatingStatus: "PAUSED",
  documents: [documentView(1, { status: "PENDING" }), documentView(2, { status: "PENDING", docType: "FOOD_SAFETY_CERTIFICATE" })],
})
const get = (respond: Scenario["respond"]): Scenario => ({ method: "GET", url: RESTAURANT_URL, respond })
const post = (respond: Scenario["respond"]): Scenario => ({ method: "POST", url: RESTAURANT_URL, respond })
const none = get(NOT_FOUND)

const LICENSE = new File(["giấy 1"], "giay-phep.pdf", { type: "application/pdf" })
const CERTIFICATE = new File(["giấy 2"], "attp.png", { type: "image/png" })
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const field = (label: string) => screen.getByLabelText<HTMLInputElement>(label)
const type = (label: string, value: string) => {
  fireEvent.change(field(label), { target: { value } })
  fireEvent.blur(field(label))
}
const licenseBox = () => screen.getByRole("group", { name: "Giấy phép kinh doanh" })
const certificateBox = () => screen.getByRole("group", { name: "Giấy chứng nhận an toàn thực phẩm" })
const choose = (box: HTMLElement, file: File) =>
  fireEvent.change(box.querySelector('input[type="file"]') as HTMLInputElement, { target: { files: [file] } })
/** Con trỏ tới ô lỗi ở lượt sau khi biểu mẫu mở khóa. */
async function send() {
  await click(button("Gửi hồ sơ"))
  await advance(20)
}
const posts = (mock: MockAdapter) => mock.calls.filter((call) => call.method === "POST")
const sent = (mock: MockAdapter) => [...(posts(mock)[0].body as FormData).entries()]

async function fillAll() {
  type("Tên quán", " Cơm Niêu Hương Sen ")
  type("Số điện thoại", "090 123 4567")
  type("Phí giao (đồng)", "15000")
  type("Địa chỉ (số nhà, đường)", "12 Nguyễn Trãi")
  type("Phường / Xã", "Phường Bến Thành")
  type("Tỉnh / Thành phố", "TP. Hồ Chí Minh")
  await click(button("Đồ uống"))
  await click(button("Cơm"))
  choose(licenseBox(), LICENSE)
  choose(certificateBox(), CERTIFICATE)
  await advance(20)
}

async function open(...scenarios: Scenario[]) {
  const harness = await renderMerchant(PROFILE, scenarios.some((s) => s.method === "GET" && s.url === RESTAURANT_URL) ? scenarios : [...scenarios, none])
  return harness
}

beforeEach(startMerchantSession)
afterEach(stopMerchantSession)

describe("khai hồ sơ quán", () => {
  it("chưa có hồ sơ: tiêu đề, câu dẫn, ba khối, đủ mọi loại hình", async () => {
    await open()
    expect(screen.getByRole("heading", { level: 1, name: "Khai hồ sơ quán" })).toBeTruthy()
    expect(screen.getByText("Quản trị viên duyệt hồ sơ xong thì bạn mới thêm món và nhận đơn được.")).toBeTruthy()
    expect(screen.getAllByRole("heading", { level: 2 }).map((item) => item.textContent)).toEqual(["Thông tin quán", "Loại hình", "Giấy tờ"])
    const chips = within(screen.getByRole("group", { name: "Loại hình" })).getAllByRole("button")
    expect(chips.map((chip) => chip.textContent)).toEqual(CUISINE_TYPES.map((item) => item.name))
  })

  it("gửi ngay khi trống: lỗi ở từng ô, con trỏ vào ô đầu tiên, không gửi gì", async () => {
    const { mock } = await open()
    await send()
    expect(screen.getAllByRole("alert").map((item) => item.textContent)).toEqual([
      "Nhập tên quán",
      "Nhập số điện thoại",
      "Nhập phí giao. Miễn phí thì nhập 0.",
      "Nhập địa chỉ",
      "Nhập phường / xã",
      "Nhập tỉnh / thành phố",
      "Chọn 1 hoặc 2 loại hình",
      "Chọn giấy phép kinh doanh",
      "Chọn giấy chứng nhận an toàn thực phẩm",
    ])
    expect(document.activeElement).toBe(field("Tên quán"))
    expect(posts(mock)).toHaveLength(0)
  })

  it("nhiều ô trống: con trỏ vào thẳng tên quán, không qua ô khác", async () => {
    await open()
    const focused: EventTarget[] = []
    const record = (event: FocusEvent) => void (event.target instanceof HTMLInputElement && focused.push(event.target))
    document.addEventListener("focusin", record)
    await send()
    document.removeEventListener("focusin", record)
    // Không nhảy qua ô nào khác: trình đọc màn hình đọc cả ô đi qua.
    expect(new Set(focused)).toEqual(new Set([field("Tên quán")]))
  })

  it("chỉ còn lỗi loại hình: con trỏ vào nhóm loại hình", async () => {
    const { mock } = await open()
    await fillAll()
    await click(button(/^Cơm/))
    await click(button(/^Đồ uống/))
    await send()
    expect(document.activeElement).toBe(screen.getByRole("group", { name: "Loại hình" }))
    expect(posts(mock)).toHaveLength(0)
  })

  it("đủ và đúng: một yêu cầu, cuisineIds theo thứ tự chọn, rồi sang hồ sơ chờ duyệt", async () => {
    const { mock } = await open(post({ status: 201, data: SUBMITTED }))
    await fillAll()
    expect(field("Phí giao (đồng)").value).toBe("15.000")
    await send()
    expect(posts(mock)).toHaveLength(1)
    expect(sent(mock)).toEqual([
      ["name", "Cơm Niêu Hương Sen"],
      ["phone", "0901234567"],
      ["street", "12 Nguyễn Trãi"],
      ["ward", "Phường Bến Thành"],
      ["province", "TP. Hồ Chí Minh"],
      ["deliveryFee", "15000"],
      ["cuisineIds", "3"],
      ["cuisineIds", "1"],
      ["businessLicense", LICENSE],
      ["foodSafetyCertificate", CERTIFICATE],
    ])
    expect(screen.getByRole("heading", { level: 1, name: "Hồ sơ quán" })).toBeTruthy()
    expect(screen.getByText("Hồ sơ đang chờ duyệt. Trong lúc chờ, bạn chưa sửa được.")).toBeTruthy()
    expect(mock.count("GET", RESTAURANT_URL)).toBe(1)
  })

  it("bấm đúp: một yêu cầu; đang gửi thì cả biểu mẫu khóa", async () => {
    const { mock } = await open(
      post(async () => {
        await wait(1_000)
        return { status: 201, data: SUBMITTED }
      })
    )
    await fillAll()
    const submit = button("Gửi hồ sơ")
    fireEvent.click(submit)
    fireEvent.click(submit)
    await advance(20)
    expect(posts(mock)).toHaveLength(1)
    expect(field("Tên quán").matches(":disabled")).toBe(true)
    expect(button("Đang xử lý…").disabled).toBe(true)
    await advance(1_000)
    expect(posts(mock)).toHaveLength(1)
  })
})

describe("loại hình", () => {
  const pressed = () =>
    within(screen.getByRole("group", { name: "Loại hình" }))
      .getAllByRole("button")
      .filter((chip) => chip.getAttribute("aria-pressed") === "true")
      .map((chip) => chip.getAttribute("aria-label") ?? chip.textContent)

  it("chọn hai loại: đánh số, khóa nút còn lại; bỏ loại chính thì loại còn lại thành chính", async () => {
    await open()
    await click(button("Đồ uống"))
    await click(button("Cơm"))
    expect(pressed()).toEqual(["Cơm, loại phụ", "Đồ uống, loại chính"])
    expect(button(/^Cơm/).textContent).toBe("2Cơm")
    expect(button(/^Đồ uống/).textContent).toBe("1Đồ uống")
    expect(button("Món chay").disabled).toBe(true)
    expect(button(/^Cơm/).disabled).toBe(false)
    await click(button(/^Đồ uống/))
    expect(pressed()).toEqual(["Cơm, loại chính"])
    expect(button("Món chay").disabled).toBe(false)
  })

  it("tải lỗi: có 'Thử lại', chưa gửi được; tải lại được thì chọn được", async () => {
    await open({ method: "GET", url: CUISINES_URL, respond: (_request, nth) => (nth === 1 ? failure(503, "DOWN") : ok(CUISINE_TYPES)) })
    expect(screen.getByText("Không tải được danh sách loại hình.")).toBeTruthy()
    expect(button("Gửi hồ sơ").disabled).toBe(true)
    await click(button("Thử lại"))
    expect(button("Cơm")).toBeTruthy()
    expect(button("Gửi hồ sơ").disabled).toBe(false)
  })
})

describe("giấy tờ", () => {
  it("hiện tên và dung lượng; tệp sai báo ở đúng ô và giữ tệp đã chọn", async () => {
    const { mock } = await open(post({ status: 201, data: SUBMITTED }))
    await fillAll()
    expect(licenseBox().textContent).toContain("giay-phep.pdf")
    expect(licenseBox().textContent).toContain("1 KB")
    choose(licenseBox(), new File(["x"], "phep.docx", { type: "application/msword" }))
    await advance(20)
    expect(within(licenseBox()).getByRole("alert").textContent).toBe("Chỉ nhận tệp PDF, JPEG hoặc PNG.")
    expect(licenseBox().textContent).toContain("giay-phep.pdf")
    expect(within(certificateBox()).queryByRole("alert")).toBeNull()
    await send()
    expect(sent(mock)).toContainEqual(["businessLicense", LICENSE])
  })

  it("chọn lại tệp đúng: hết lỗi, thay tệp cũ", async () => {
    await open()
    const large = new File(["x"], "to.pdf", { type: "application/pdf" })
    Object.defineProperty(large, "size", { value: 10_485_761 })
    choose(certificateBox(), large)
    await advance(20)
    expect(within(certificateBox()).getByRole("alert").textContent).toBe("Tệp quá lớn. Chọn tệp tối đa 10 MB.")
    choose(certificateBox(), CERTIFICATE)
    await advance(20)
    expect(within(certificateBox()).queryByRole("alert")).toBeNull()
    expect(certificateBox().textContent).toContain("attp.png")
  })
})

describe("máy chủ từ chối", () => {
  it.each([
    ["cuisineIds", () => screen.getByRole("group", { name: "Loại hình" })],
    ["businessLicense", licenseBox],
    ["foodSafetyCertificate", certificateBox],
  ] as const)("lỗi ở %s gắn đúng ô, giữ nguyên nội dung", async (name, box) => {
    await open(post(failure(400, "VALIDATION_ERROR", { errors: [{ field: name, message: "Câu của ô" }] })))
    await fillAll()
    await send()
    expect(screen.getAllByRole("alert").map((item) => item.textContent)).toEqual(["Câu của ô"])
    expect(box().contains(document.activeElement)).toBe(true)
    expect(field("Tên quán").value).toBe(" Cơm Niêu Hương Sen ")
    expect(licenseBox().textContent).toContain("giay-phep.pdf")
  })

  it("lỗi ở nhiều ô: con trỏ vào ô đầu tiên theo thứ tự trên trang", async () => {
    const errors = [
      { field: "foodSafetyCertificate", message: "Giấy sai" },
      { field: "phone", message: "Số sai" },
    ]
    await open(post(failure(400, "VALIDATION_ERROR", { errors })))
    await fillAll()
    await send()
    expect(document.activeElement).toBe(field("Số điện thoại"))
  })

  it("413 kèm trường: báo ở đúng ô", async () => {
    await open(post(failure(413, "PAYLOAD_TOO_LARGE", { errors: [{ field: "businessLicense", message: "Tệp vượt quá 10 MiB" }] })))
    await fillAll()
    await send()
    expect(within(licenseBox()).getByRole("alert").textContent).toBe("Tệp quá lớn. Chọn tệp tối đa 10 MB.")
    expect(screen.getAllByRole("alert")).toHaveLength(1)
  })

  it("413 không kèm trường: câu chung cho hai tệp, con trỏ tới câu báo", async () => {
    await open(post(failure(413, "PAYLOAD_TOO_LARGE")))
    await fillAll()
    await send()
    expect(screen.getByRole("alert").textContent).toBe("Hai tệp quá lớn. Mỗi tệp tối đa 10 MB.")
    expect(document.activeElement).toBe(screen.getByRole("alert"))
  })

  it("RESTAURANT_ALREADY_EXISTS: tải lại, coi là đã nộp", async () => {
    const { mock } = await open(get((_request, nth) => (nth === 1 ? NOT_FOUND : ok(SUBMITTED))), post(failure(409, "RESTAURANT_ALREADY_EXISTS")))
    await fillAll()
    await send()
    expect(posts(mock)).toHaveLength(1)
    expect(screen.getByText("Hồ sơ đang chờ duyệt. Trong lúc chờ, bạn chưa sửa được.")).toBeTruthy()
    expect(screen.queryByRole("alert")).toBeNull()
  })
})

describe("kết quả không rõ", () => {
  const lost: Array<[string, Reply]> = [
    ["mất mạng", { networkError: true }],
    ["hết giờ chờ", { timeout: true }],
    ["5xx", failure(500, "INTERNAL_ERROR")],
  ]

  it.each(lost)("%s, máy chủ đã lưu: tải lại thấy hồ sơ thì coi là đã nộp", async (_name, reply) => {
    const { mock } = await open(get((_request, nth) => (nth === 1 ? NOT_FOUND : ok(SUBMITTED))), post(reply))
    await fillAll()
    await send()
    expect(posts(mock)).toHaveLength(1)
    expect(screen.getByText("Hồ sơ đang chờ duyệt. Trong lúc chờ, bạn chưa sửa được.")).toBeTruthy()
  })

  it.each(lost)("%s, máy chủ chưa lưu: báo lỗi, giữ nội dung, không tự gửi lại", async (_name, reply) => {
    const { mock } = await open(post(reply))
    await fillAll()
    await send()
    await advance(30_000)
    expect(posts(mock)).toHaveLength(1)
    expect(mock.count("GET", RESTAURANT_URL)).toBeGreaterThanOrEqual(2)
    expect(screen.getByRole("alert")).toBeTruthy()
    expect(field("Tên quán").value).toBe(" Cơm Niêu Hương Sen ")
    expect(licenseBox().textContent).toContain("giay-phep.pdf")
    expect(button("Gửi hồ sơ").disabled).toBe(false)
  })

  it("không tải lại được: nói chưa rõ; bấm lại nhận ALREADY_EXISTS thì thành đã nộp", async () => {
    const { mock } = await open(
      get((_request, nth) => (nth === 1 ? NOT_FOUND : nth <= 3 ? { networkError: true } : ok(SUBMITTED))),
      post((_request, nth) => (nth === 1 ? { networkError: true } : failure(409, "RESTAURANT_ALREADY_EXISTS")))
    )
    await fillAll()
    await send()
    expect(screen.getByRole("alert").textContent).toBe("Chưa rõ hồ sơ đã gửi được chưa. Kiểm tra mạng rồi bấm lại.")
    await send()
    expect(posts(mock)).toHaveLength(2)
    expect(screen.getByText("Hồ sơ đang chờ duyệt. Trong lúc chờ, bạn chưa sửa được.")).toBeTruthy()
  })
})

it("tab hiện lại mà vẫn chưa có hồ sơ: nội dung đang nhập còn nguyên", async () => {
  const { client } = await open()
  await fillAll()
  await act(() => client.invalidateQueries({ queryKey: ["merchant-restaurant"] }))
  await advance(20)
  expect(field("Tên quán").value).toBe(" Cơm Niêu Hương Sen ")
})
