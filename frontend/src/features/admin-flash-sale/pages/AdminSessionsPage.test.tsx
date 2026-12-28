import { focusManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { AdminSession } from "@/features/admin-flash-sale/api/types"
import { adminSession } from "@/test/adminData"
import { FLASH_SALE, renderAdmin, SESSIONS_URL, sessionUrl, startAdminSession, stopAdminSession } from "@/test/adminHarness"
import { advance, click, failure, wait } from "@/test/merchantHarness"
import type { RecordedRequest, Reply, Scenario } from "@/test/mockAdapter"

beforeEach(startAdminSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const NETWORK = "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."
const NOT_SCHEDULED = "Phiên không còn ở trạng thái sắp diễn ra nên không làm được việc này."
const CONFLICT = "Phiên vừa thay đổi ở nơi khác. Kiểm tra lại rồi thử lần nữa."

type Scenarios = (serve: (request: RecordedRequest) => Reply) => Scenario[]
const open = (sessions: AdminSession[], scenarios?: Scenarios, entry = FLASH_SALE) => renderAdmin(entry, [], scenarios, [], { sessions })

/** Câu báo ở đầu trang. */
const alerts = () => [...document.querySelectorAll("main [data-slot=alert]")].map((alert) => alert.textContent)
const rows = () => screen.queryAllByRole("row", { hidden: true }).slice(1)
const cells = (row: HTMLElement) => within(row).getAllByRole("cell").map((cell) => cell.textContent)
const names = () => rows().map((row) => row.querySelector("[title]")?.textContent)
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const form = () => screen.queryByRole("dialog")
const inForm = () => within(screen.getByRole("dialog"))
const field = (label: string) => inForm().getByLabelText<HTMLInputElement>(label)
const preview = () => inForm().getByRole("status", { name: "Khung giờ đã nhập" }).textContent
const formAlert = () => form()?.querySelector("[data-slot=alert]")?.textContent ?? null
const cancelDialog = () => screen.queryByRole("alertdialog")
const inCancel = () => within(screen.getByRole("alertdialog"))
const reasonBox = () => inCancel().getByRole<HTMLTextAreaElement>("textbox", { name: "Lý do hủy" })
const address = (router: { state: { location: { pathname: string; search: string } } }) => router.state.location.pathname + router.state.location.search

const NEW = { name: "Flash Sale tối 19h", startAt: "2026-12-29T19:00", endAt: "2026-12-29T20:00" }
const NEW_BODY = { name: "Flash Sale tối 19h", startAt: "2026-12-29T19:00:00+07:00", endAt: "2026-12-29T20:00:00+07:00" }
/** Phiên máy chủ lưu từ `NEW`. */
const NEW_TIMES = { startAt: "2026-12-29T12:00:00Z", endAt: "2026-12-29T13:00:00Z" }

function fill({ name, startAt, endAt }: Partial<typeof NEW>) {
  if (name !== undefined) fireEvent.change(field("Tên phiên"), { target: { value: name } })
  if (startAt !== undefined) fireEvent.change(field("Bắt đầu"), { target: { value: startAt } })
  if (endAt !== undefined) fireEvent.change(field("Kết thúc"), { target: { value: endAt } })
}

async function submit(label: "Tạo phiên" | "Lưu") {
  fireEvent.click(inForm().getByRole("button", { name: label }))
  await advance(50)
  // Đưa con trỏ và tải lại danh sách bắt đầu ở lượt sau.
  await advance(20)
}

async function openCreate(values: Partial<typeof NEW> = NEW) {
  await click(button("Tạo phiên"))
  fill(values)
}

async function create(values: Partial<typeof NEW> = NEW) {
  await openCreate(values)
  await submit("Tạo phiên")
}

async function openEdit(name: string, values: Partial<typeof NEW> = {}) {
  await click(button(`Sửa ${name}`))
  fill(values)
}

async function cancel(name: string, reason = "Trùng sự kiện khác") {
  await click(button(`Hủy phiên ${name}`))
  fireEvent.change(reasonBox(), { target: { value: reason } })
  await click(inCancel().getByRole("button", { name: "Hủy phiên" }))
}

/** Máy chủ làm xong nhưng phản hồi mất trên đường về, ở lần gọi thứ nhất. */
const lostReply = (method: string, url: string): Scenarios => (serve) => [
  {
    method,
    url,
    respond: (request, nth) => {
      const reply = serve(request)
      return nth === 1 ? { networkError: true } : reply
    },
  },
]

describe("danh sách", () => {
  it("mới nhất trên cùng, giờ Việt Nam, lý do hủy, nút theo trạng thái", async () => {
    await open([
      adminSession(1, { name: "Trưa", startAt: "2026-12-27T05:00:00Z", endAt: "2026-12-27T06:00:00Z", status: "ENDED" }),
      adminSession(2, { name: "Tối", startAt: "2026-12-27T13:00:00Z", endAt: "2026-12-27T14:00:00Z", status: "CANCELLED", cancelReason: "Trùng sự kiện khác" }),
      adminSession(3, { name: "Sáng", startAt: "2026-12-28T03:00:00Z", endAt: "2026-12-28T04:00:00Z", status: "ACTIVE" }),
      adminSession(4, { name: "Đêm", startAt: "2026-12-28T16:30:00Z", endAt: "2026-12-28T17:30:00Z" }),
    ])
    expect(screen.getByText("Phiên tự mở và tự đóng theo giờ đã đặt. Chỉ sửa hoặc hủy được phiên sắp diễn ra.")).toBeTruthy()
    expect(screen.getAllByRole("columnheader").map((cell) => cell.textContent)).toEqual(["Phiên", "Khung giờ", "Trạng thái", "Thao tác"])
    expect(rows().map(cells)).toEqual([
      ["Đêm", "23:30, 28/12/2026 – 00:30, 29/12/2026", "Sắp diễn ra", "Xem đăng ký ĐêmSửa ĐêmHủy phiên Đêm"],
      ["Sáng", "10:00 – 11:00, 28/12/2026", "Đang diễn ra", "Xem đăng ký Sáng"],
      ["Tối", "20:00 – 21:00, 27/12/2026", "Đã hủyLý do: Trùng sự kiện khác", "Xem đăng ký Tối"],
      ["Trưa", "12:00 – 13:00, 27/12/2026", "Đã kết thúc", "Xem đăng ký Trưa"],
    ])
  })

  it("bộ lọc nằm trên địa chỉ; liên kết mang theo bộ lọc; trống theo bộ lọc", async () => {
    const { router, requests } = await open([adminSession(1), adminSession(2, { status: "ENDED" })])
    await click(button("Đã kết thúc"))
    expect(address(router)).toBe(`${FLASH_SALE}?trang-thai=da-ket-thuc`)
    expect(requests.at(-1)).toEqual({ url: SESSIONS_URL, params: { status: "ENDED", page: 0, size: 20 } })
    expect(names()).toEqual(["Phiên 2"])
    expect(within(rows()[0]).getByRole("link").getAttribute("href")).toBe(`${FLASH_SALE}/2?ds-trang-thai=da-ket-thuc`)
    await click(button("Đã hủy"))
    expect(screen.getByText("Không có phiên nào ở trạng thái này")).toBeTruthy()
  })

  it("chưa có phiên nào", async () => {
    await open([])
    expect(screen.getByText("Chưa có phiên nào")).toBeTruthy()
  })

  it("phân trang; trang vượt quá thì về trang cuối", async () => {
    const many = Array.from({ length: 21 }, (_, index) => adminSession(index + 1, { startAt: `2026-12-${String(30 - (index % 28)).padStart(2, "0")}T0${index < 14 ? 1 : 2}:00:00Z` }))
    const { router } = await open(many, undefined, `${FLASH_SALE}?trang=9`)
    await advance(20)
    expect(address(router)).toBe(`${FLASH_SALE}?trang=2`)
    expect(rows()).toHaveLength(1)
  })

  it("lỗi rồi thử lại; lần hỏi lại lỗi thì giữ danh sách và báo", async () => {
    let down = true
    await open([adminSession(1)], (serve) => [{ method: "GET", url: SESSIONS_URL, respond: (request) => (down ? failure(503, "DOWN") : serve(request)) }])
    expect(screen.getByText("Không tải được danh sách")).toBeTruthy()
    down = false
    await click(button("Thử lại"))
    expect(rows()).toHaveLength(1)
    down = true
    await advance(15_100)
    expect(rows()).toHaveLength(1)
    expect(screen.getByText("Chưa cập nhật được danh sách, sẽ tự thử lại.")).toBeTruthy()
  })

  it("hỏi lại mỗi 15 giây, tab ẩn thì ngừng", async () => {
    const { server, mock } = await open([adminSession(1)])
    server.sessions[0].status = "ACTIVE"
    await advance(15_100)
    expect(screen.queryByRole("button", { name: /^Sửa/ })).toBeNull()
    act(() => focusManager.setFocused(false))
    const before = mock.count("GET", SESSIONS_URL)
    await advance(60_000)
    expect(mock.count("GET", SESSIONS_URL)).toBe(before)
  })

  it("đổi bộ lọc: không để phiên của bộ lọc trước dưới bộ lọc mới", async () => {
    await open([adminSession(1), adminSession(2, { status: "ENDED" })], (serve) => [
      {
        method: "GET",
        url: SESSIONS_URL,
        respond: async (request, nth) => {
          if (nth === 2) await wait(500)
          return serve(request)
        },
      },
    ])
    await click(button("Đã kết thúc"))
    expect(screen.getByRole("status", { name: "Đang tải danh sách" })).toBeTruthy()
    expect(rows()).toHaveLength(0)
    await advance(500)
    expect(names()).toEqual(["Phiên 2"])
  })
})

describe("tạo phiên", () => {
  it("mở hộp trống, đọc lại khung giờ khi đủ hai giờ, gửi giờ kèm +07:00, xong thì báo và thấy phiên", async () => {
    const { writes } = await open([adminSession(1)])
    await click(button("Tạo phiên"))
    expect(inForm().getByRole("heading").textContent).toBe("Tạo phiên Flash Sale")
    expect([field("Tên phiên").value, field("Bắt đầu").value, field("Kết thúc").value]).toEqual(["", "", ""])
    expect(field("Bắt đầu").type).toBe("datetime-local")
    expect(preview()).toBe("Nhập đủ hai giờ để xem lại khung giờ.")
    expect(inForm().getByText("0/100")).toBeTruthy()
    fill(NEW)
    expect(preview()).toBe("19:00 – 20:00, 29/12/2026")
    expect(inForm().getByText("18/100")).toBeTruthy()
    await submit("Tạo phiên")
    expect(writes()).toEqual([[SESSIONS_URL, NEW_BODY]])
    expect(form()).toBeNull()
    expect(alerts()).toEqual(["Đã tạo phiên Flash Sale tối 19h."])
    expect(names()).toEqual(["Flash Sale tối 19h", "Phiên 1"])
    expect(document.activeElement?.textContent).toBe("Đã tạo phiên Flash Sale tối 19h.")
  })

  it("kiểm tại chỗ: thiếu cả ba thì không gửi, con trỏ vào thẳng ô đầu tiên", async () => {
    const { writes } = await open([])
    await openCreate({})
    const visited: string[] = []
    form()?.addEventListener("focusin", (event) => visited.push((event.target as HTMLElement).id || "nút"))
    act(() => inForm().getByRole("button", { name: "Tạo phiên" }).focus())
    await submit("Tạo phiên")
    expect(visited).toEqual(["nút", field("Tên phiên").id])
    expect(inForm().getAllByRole("alert").map((alert) => alert.textContent)).toEqual(["Nhập tên phiên", "Nhập giờ bắt đầu", "Nhập giờ kết thúc"])
    expect(document.activeElement).toBe(field("Tên phiên"))
    expect(writes()).toEqual([])
  })

  it("kết thúc không sau bắt đầu: báo ở ô kết thúc; sửa giờ bắt đầu cho đúng thì câu báo mất", async () => {
    const { writes } = await open([])
    await create({ ...NEW, endAt: "2026-12-29T19:00" })
    expect(inForm().getAllByRole("alert").map((alert) => alert.textContent)).toEqual(["Giờ kết thúc phải sau giờ bắt đầu"])
    expect(field("Kết thúc").getAttribute("aria-invalid")).toBe("true")
    expect(document.activeElement).toBe(field("Kết thúc"))
    fill({ startAt: "2026-12-29T18:00" })
    await advance(20)
    expect(inForm().queryByRole("alert")).toBeNull()
    expect(writes()).toEqual([])
  })

  it("giờ đã qua do máy chủ báo, gắn vào đúng ô", async () => {
    const { writes } = await open([])
    await create({ ...NEW, startAt: "2026-12-28T11:05", endAt: "2026-12-28T12:00" })
    expect(writes()).toHaveLength(1)
    expect(inForm().getAllByRole("alert").map((alert) => alert.textContent)).toEqual(["Giờ bắt đầu phải ở tương lai"])
    expect(document.activeElement).toBe(field("Bắt đầu"))
    expect(field("Tên phiên").value).toBe(NEW.name)
  })

  it.each([
    ["name", "Tên phiên"],
    ["startAt", "Bắt đầu"],
    ["endAt", "Kết thúc"],
  ])("lỗi máy chủ ở trường %s vào ô '%s'", async (name, label) => {
    await open([], () => [{ method: "POST", url: SESSIONS_URL, respond: failure(400, "VALIDATION_ERROR", { errors: [{ field: name, message: "Câu máy chủ" }] }) }])
    await create()
    const input = field(label)
    expect(document.getElementById(input.getAttribute("aria-describedby") ?? "")?.textContent).toBe("Câu máy chủ")
    expect(document.activeElement).toBe(input)
    expect(formAlert()).toBeNull()
  })

  it("lỗi ở trường không có ô: báo ở đầu hộp", async () => {
    await open([], () => [{ method: "POST", url: SESSIONS_URL, respond: failure(400, "VALIDATION_ERROR", { errors: [{ field: "khac", message: "Câu máy chủ" }] }) }])
    await create()
    expect(formAlert()).toBe("Câu máy chủ")
    expect(document.activeElement?.textContent).toBe("Câu máy chủ")
  })

  it("chồng giờ: nêu phiên bị chồng, giữ nội dung, sửa giờ rồi bấm lại được", async () => {
    await open([adminSession(1, { name: "Tối 29", startAt: "2026-12-29T12:30:00Z", endAt: "2026-12-29T14:00:00Z" })])
    await create()
    expect(formAlert()).toBe("Khung giờ trùng với phiên Tối 29 (19:30 – 21:00, 29/12/2026).")
    expect(field("Tên phiên").value).toBe(NEW.name)
    fill({ endAt: "2026-12-29T19:30" })
    await submit("Tạo phiên")
    expect(alerts()).toEqual(["Đã tạo phiên Flash Sale tối 19h."])
  })

  it("chồng giờ không có details", async () => {
    await open([], () => [{ method: "POST", url: SESSIONS_URL, respond: failure(409, "SESSION_OVERLAP") }])
    await create()
    expect(formAlert()).toBe("Khung giờ trùng với phiên khác.")
  })

  it("lần bấm đầu đã bị chồng với phiên giống hệt có sẵn: không nhận là vừa tạo", async () => {
    await open([adminSession(1, { name: NEW.name, ...NEW_TIMES })])
    await create()
    expect(formAlert()).toBe("Khung giờ trùng với phiên Flash Sale tối 19h (19:00 – 20:00, 29/12/2026).")
    expect(alerts()).toEqual([])
  })

  it("đóng rồi mở lại ngay lúc hộp chưa kịp biến mất: biểu mẫu vẫn trống", async () => {
    await open([])
    const create = button("Tạo phiên")
    await openCreate()
    act(() => {
      inForm().getByRole("button", { name: "Hủy" }).click()
      create.click()
    })
    await advance(50)
    expect(field("Tên phiên").value).toBe("")
  })

  it("bấm đúp chỉ gửi một lần; đang gửi thì khóa và không đóng được", async () => {
    const { writes } = await open([], (serve) => [
      {
        method: "POST",
        url: SESSIONS_URL,
        respond: async (request) => {
          await wait(500)
          return serve(request)
        },
      },
    ])
    await openCreate()
    const send = inForm().getByRole("button", { name: "Tạo phiên" })
    act(() => {
      send.click()
      send.click()
    })
    await advance(100)
    expect(field("Tên phiên").matches(":disabled")).toBe(true)
    fireEvent.keyDown(form() as HTMLElement, { key: "Escape" })
    await advance(20)
    expect(form()).not.toBeNull()
    await advance(500)
    expect(writes()).toHaveLength(1)
    expect(form()).toBeNull()
  })

  it("'Hủy' đóng hộp, con trỏ về nút; mở lại thì biểu mẫu trống", async () => {
    const { writes } = await open([])
    await openCreate()
    await click(inForm().getByRole("button", { name: "Hủy" }))
    expect(form()).toBeNull()
    await advance(20)
    expect(document.activeElement).toBe(button("Tạo phiên"))
    await click(button("Tạo phiên"))
    expect(field("Tên phiên").value).toBe("")
    expect(writes()).toEqual([])
  })

  it("danh sách tải lại phía sau không đụng tới nội dung đang nhập", async () => {
    const { server } = await open([adminSession(1)])
    await openCreate({ name: "Đang gõ dở", startAt: NEW.startAt })
    server.sessions.push(adminSession(2, { startAt: "2027-01-01T01:00:00Z", endAt: "2027-01-01T02:00:00Z" }))
    await advance(15_100)
    expect(names()).toEqual(["Phiên 2", "Phiên 1"])
    expect([field("Tên phiên").value, field("Bắt đầu").value]).toEqual(["Đang gõ dở", NEW.startAt])
  })
})

describe("tạo phiên mà kết quả không rõ", () => {
  it.each<[string, Reply]>([
    ["mất mạng", { networkError: true }],
    ["hết giờ chờ", { timeout: true }],
    ["503", failure(503, "DOWN")],
  ])("%s nhưng máy chủ đã tạo: tải lại thấy phiên trùng cả ba thì báo đã tạo", async (_name, lost) => {
    const { writes } = await open([], (serve) => [
      {
        method: "POST",
        url: SESSIONS_URL,
        respond: (request) => {
          serve(request)
          return lost
        },
      },
    ])
    await create()
    expect(form()).toBeNull()
    expect(alerts()).toEqual(["Đã tạo phiên Flash Sale tối 19h."])
    expect(names()).toEqual(["Flash Sale tối 19h"])
    expect(writes()).toHaveLength(1)
  })

  it("máy chủ chưa nhận: giữ hộp và nội dung, báo, không tự gửi lại; bấm lại thì tạo được", async () => {
    const { writes } = await open([], (serve) => [{ method: "POST", url: SESSIONS_URL, respond: (request, nth) => (nth === 1 ? { networkError: true } : serve(request)) }])
    await create()
    expect(formAlert()).toBe(NETWORK)
    expect(field("Tên phiên").value).toBe(NEW.name)
    await advance(30_000)
    expect(writes()).toHaveLength(1)
    await submit("Tạo phiên")
    expect(writes()).toHaveLength(2)
    expect(alerts()).toEqual(["Đã tạo phiên Flash Sale tối 19h."])
  })

  it("phiên có sẵn chỉ trùng tên thì chưa phải là đã tạo", async () => {
    await open([adminSession(1, { name: NEW.name })], () => [{ method: "POST", url: SESSIONS_URL, respond: { networkError: true } }])
    await create()
    await advance(15_100)
    expect(formAlert()).toBe(NETWORK)
    expect(alerts()).toEqual([])
  })

  it("chưa tải lại được, bấm lần nữa bị chồng với chính phiên vừa tạo: coi là đã tạo", async () => {
    let down = false
    const { writes } = await open([], (serve) => [
      {
        method: "POST",
        url: SESSIONS_URL,
        respond: (request, nth) => {
          const reply = serve(request)
          if (nth > 1) return reply
          down = true
          return { networkError: true }
        },
      },
      { method: "GET", url: SESSIONS_URL, respond: (request) => (down ? { networkError: true } : serve(request)) },
    ])
    await create()
    expect(formAlert()).toBe(NETWORK)
    await submit("Tạo phiên")
    expect(writes()).toHaveLength(2)
    expect(form()).toBeNull()
    expect(alerts()).toEqual(["Đã tạo phiên Flash Sale tối 19h."])
  })

  it("bấm lần nữa mà bị chồng với phiên khác: vẫn báo chồng", async () => {
    let down = false
    const { server } = await open([], (serve) => [
      {
        method: "POST",
        url: SESSIONS_URL,
        respond: (request, nth) => {
          if (nth > 1) return serve(request)
          down = true
          return { networkError: true }
        },
      },
      { method: "GET", url: SESSIONS_URL, respond: (request) => (down ? { networkError: true } : serve(request)) },
    ])
    await create()
    server.sessions.push(adminSession(5, { name: "Của người khác", ...NEW_TIMES }))
    await submit("Tạo phiên")
    expect(formAlert()).toBe("Khung giờ trùng với phiên Của người khác (19:00 – 20:00, 29/12/2026).")
  })

  it("lần hỏi lại sau mới thấy phiên: đóng hộp và báo", async () => {
    let down = false
    await open([], (serve) => [
      {
        method: "POST",
        url: SESSIONS_URL,
        respond: (request) => {
          serve(request)
          down = true
          return { timeout: true }
        },
      },
      { method: "GET", url: SESSIONS_URL, respond: (request) => (down ? { networkError: true } : serve(request)) },
    ])
    await create()
    expect(form()).not.toBeNull()
    down = false
    await advance(15_100)
    expect(form()).toBeNull()
    expect(alerts()).toEqual(["Đã tạo phiên Flash Sale tối 19h."])
    expect(names()).toEqual(["Flash Sale tối 19h"])
  })
})

describe("sửa phiên", () => {
  it("nạp giờ Việt Nam; chưa đổi gì thì khóa 'Lưu'; lưu gửi kèm version", async () => {
    const { writes } = await open([adminSession(7, { version: 3 })])
    await openEdit("Phiên 7")
    expect(inForm().getByRole("heading").textContent).toBe("Sửa phiên")
    expect([field("Tên phiên").value, field("Bắt đầu").value, field("Kết thúc").value]).toEqual(["Phiên 7", "2026-12-28T18:00", "2026-12-28T19:00"])
    const save = inForm().getByRole<HTMLButtonElement>("button", { name: "Lưu" })
    expect(save.disabled).toBe(true)
    fill({ name: "Phiên tối" })
    expect(save.disabled).toBe(false)
    await submit("Lưu")
    expect(writes()).toEqual([[sessionUrl(7), { name: "Phiên tối", startAt: "2026-12-28T11:00:00Z", endAt: "2026-12-28T12:00:00Z", version: 3 }]])
    expect(alerts()).toEqual(["Đã lưu phiên Phiên tối."])
    expect(names()).toEqual(["Phiên tối"])
  })

  it("VERSION_CONFLICT: tải lại, giữ nội dung, báo; lần bấm sau dùng bản vừa tải", async () => {
    const { server, writes } = await open([adminSession(7)])
    await openEdit("Phiên 7", { name: "Tên của tôi" })
    Object.assign(server.sessions[0], { name: "Tên nơi khác", version: 1 })
    await submit("Lưu")
    expect(formAlert()).toBe(CONFLICT)
    expect(field("Tên phiên").value).toBe("Tên của tôi")
    expect(names()).toEqual(["Tên nơi khác"])
    await submit("Lưu")
    expect(writes().map(([, body]) => (body as { version: number }).version)).toEqual([0, 1])
    expect(alerts()).toEqual(["Đã lưu phiên Tên của tôi."])
  })

  it("danh sách tải lại lúc đang sửa: giữ nội dung, vẫn gửi version của bản đã mở", async () => {
    const { server, writes } = await open([adminSession(7)])
    await openEdit("Phiên 7", { name: "Tên của tôi" })
    Object.assign(server.sessions[0], { name: "Tên nơi khác", version: 1 })
    await advance(15_100)
    expect(names()).toEqual(["Tên nơi khác"])
    expect(field("Tên phiên").value).toBe("Tên của tôi")
    await submit("Lưu")
    expect(writes().map(([, body]) => (body as { version: number }).version)).toEqual([0])
    expect(formAlert()).toBe(CONFLICT)
  })

  it("phiên đã mở (SESSION_NOT_SCHEDULED): đóng hộp, tải lại, báo", async () => {
    const { server } = await open([adminSession(7)])
    await openEdit("Phiên 7", { name: "Tên của tôi" })
    server.sessions[0].status = "ACTIVE"
    await submit("Lưu")
    expect(form()).toBeNull()
    expect(alerts()).toEqual([`Phiên 7: ${NOT_SCHEDULED}`])
    expect(screen.queryByRole("button", { name: /^Sửa/ })).toBeNull()
  })

  it("phiên tự mở lúc hộp đang mở: lần hỏi lại đóng hộp và báo", async () => {
    const { server, writes } = await open([adminSession(7)])
    await openEdit("Phiên 7")
    server.sessions[0].status = "ACTIVE"
    await advance(15_100)
    expect(form()).toBeNull()
    expect(alerts()).toEqual([`Phiên 7: ${NOT_SCHEDULED}`])
    expect(writes()).toEqual([])
  })

  it("SESSION_NOT_FOUND: đóng hộp, báo", async () => {
    await open([adminSession(7)], () => [{ method: "PUT", url: sessionUrl(7), respond: failure(404, "SESSION_NOT_FOUND") }])
    await openEdit("Phiên 7", { name: "Tên của tôi" })
    await submit("Lưu")
    expect(form()).toBeNull()
    expect(alerts()).toEqual(["Phiên 7: Không tìm thấy phiên này."])
  })

  it("mất phản hồi mà máy chủ đã lưu: tải lại thấy xong thì báo đã lưu", async () => {
    const { writes } = await open([adminSession(7)], lostReply("PUT", sessionUrl(7)))
    await openEdit("Phiên 7", { name: "Tên của tôi" })
    await submit("Lưu")
    expect(form()).toBeNull()
    expect(alerts()).toEqual(["Đã lưu phiên Tên của tôi."])
    expect(writes()).toHaveLength(1)
  })

  it("mất phản hồi, chưa tải lại được, bấm nữa thì VERSION_CONFLICT do chính lần trước: báo đã lưu", async () => {
    let down = false
    await open([adminSession(7)], (serve) => [
      {
        method: "PUT",
        url: sessionUrl(7),
        respond: (request, nth) => {
          const reply = serve(request)
          down = nth === 1
          return nth === 1 ? { networkError: true } : reply
        },
      },
      { method: "GET", url: SESSIONS_URL, respond: (request) => (down ? { networkError: true } : serve(request)) },
    ])
    await openEdit("Phiên 7", { name: "Tên của tôi" })
    await submit("Lưu")
    expect(formAlert()).toBe(NETWORK)
    await submit("Lưu")
    expect(form()).toBeNull()
    expect(alerts()).toEqual(["Đã lưu phiên Tên của tôi."])
  })
})

describe("hủy phiên", () => {
  it("nói rõ hậu quả, bắt buộc lý do, tối đa 255 ký tự; xong thì đổi trạng thái", async () => {
    const { writes } = await open([adminSession(7, { version: 2 })])
    await click(button("Hủy phiên Phiên 7"))
    expect(inCancel().getByRole("heading").textContent).toBe("Hủy phiên Phiên 7?")
    expect(inCancel().getByText(/Các món đã đăng ký không được bán\. Không thể hoàn tác\.$/)).toBeTruthy()
    const confirm = inCancel().getByRole<HTMLButtonElement>("button", { name: "Hủy phiên" })
    expect(confirm.disabled).toBe(true)
    fireEvent.change(reasonBox(), { target: { value: "a".repeat(256) } })
    expect(inCancel().getByText("256/255")).toBeTruthy()
    expect(confirm.disabled).toBe(true)
    fireEvent.change(reasonBox(), { target: { value: "a".repeat(255) } })
    expect(confirm.disabled).toBe(false)
    fireEvent.change(reasonBox(), { target: { value: " Trùng sự kiện " } })
    await click(confirm)
    expect(writes()).toEqual([[sessionUrl(7, "cancel"), { reason: "Trùng sự kiện", version: 2 }]])
    expect(cancelDialog()).toBeNull()
    expect(alerts()).toEqual(["Đã hủy phiên Phiên 7."])
    expect(cells(rows()[0])[2]).toBe("Đã hủyLý do: Trùng sự kiện")
  })

  it("xong thì tải lại danh sách ngay, không chờ nhịp 15 giây", async () => {
    const { server } = await open([adminSession(7)])
    server.sessions.push(adminSession(8))
    await cancel("Phiên 7")
    expect(rows()).toHaveLength(2)
  })

  it("danh sách đổi ngay từ phản hồi, không chờ lượt tải lại", async () => {
    let stuck = false
    await open([adminSession(7)], (serve) => [
      { method: "GET", url: /./, respond: (request) => (stuck ? new Promise<Reply>(() => {}) : serve(request)) },
      {
        method: "POST",
        url: sessionUrl(7, "cancel"),
        respond: (request) => {
          stuck = true
          return serve(request)
        },
      },
    ])
    await cancel("Phiên 7")
    expect(alerts()).toEqual(["Đã hủy phiên Phiên 7."])
    expect(cells(rows()[0])[2]).toBe("Đã hủyLý do: Trùng sự kiện khác")
  })

  it("đang lọc 'Sắp diễn ra' thì phiên vừa hủy rời danh sách", async () => {
    await open([adminSession(7), adminSession(8)], undefined, `${FLASH_SALE}?trang-thai=sap-dien-ra`)
    await cancel("Phiên 7")
    expect(names()).toEqual(["Phiên 8"])
  })

  it("'Quay lại' không gửi gì", async () => {
    const { writes } = await open([adminSession(7)])
    await click(button("Hủy phiên Phiên 7"))
    await click(inCancel().getByRole("button", { name: "Quay lại" }))
    expect(cancelDialog()).toBeNull()
    expect(writes()).toEqual([])
  })

  it("VERSION_CONFLICT: giữ hộp và lý do, tên mới, báo; lần bấm sau dùng version vừa tải", async () => {
    const { server, writes } = await open([adminSession(7)])
    await click(button("Hủy phiên Phiên 7"))
    fireEvent.change(reasonBox(), { target: { value: "Trùng" } })
    Object.assign(server.sessions[0], { name: "Tên mới", version: 5 })
    await click(inCancel().getByRole("button", { name: "Hủy phiên" }))
    expect(inCancel().getByText(CONFLICT)).toBeTruthy()
    expect(inCancel().getByRole("heading").textContent).toBe("Hủy phiên Tên mới?")
    expect(reasonBox().value).toBe("Trùng")
    await click(inCancel().getByRole("button", { name: "Hủy phiên" }))
    expect(writes().map(([, body]) => body)).toEqual([
      { reason: "Trùng", version: 0 },
      { reason: "Trùng", version: 5 },
    ])
    expect(alerts()).toEqual(["Đã hủy phiên Tên mới."])
  })

  it("phiên đã mở (SESSION_NOT_SCHEDULED): đóng hộp, tải lại, báo", async () => {
    const { server } = await open([adminSession(7)])
    await click(button("Hủy phiên Phiên 7"))
    fireEvent.change(reasonBox(), { target: { value: "Trùng" } })
    server.sessions[0].status = "ACTIVE"
    await click(inCancel().getByRole("button", { name: "Hủy phiên" }))
    expect(cancelDialog()).toBeNull()
    expect(alerts()).toEqual([`Phiên 7: ${NOT_SCHEDULED}`])
    expect(cells(rows()[0])[2]).toBe("Đang diễn ra")
  })

  it("phiên tự mở lúc hộp đang mở: lần hỏi lại đóng hộp và báo", async () => {
    const { server, writes } = await open([adminSession(7)])
    await click(button("Hủy phiên Phiên 7"))
    server.sessions[0].status = "ACTIVE"
    await advance(15_100)
    expect(cancelDialog()).toBeNull()
    expect(alerts()).toEqual([`Phiên 7: ${NOT_SCHEDULED}`])
    expect(writes()).toEqual([])
  })

  it("mất phản hồi mà máy chủ đã hủy: tải lại thấy đúng lý do vừa gửi thì báo đã hủy", async () => {
    const { writes } = await open([adminSession(7)], lostReply("POST", sessionUrl(7, "cancel")))
    await cancel("Phiên 7")
    expect(cancelDialog()).toBeNull()
    expect(alerts()).toEqual(["Đã hủy phiên Phiên 7."])
    expect(writes()).toHaveLength(1)
  })

  it("mất phản hồi, chưa tải lại được, bấm nữa thì SESSION_NOT_SCHEDULED do chính lần trước: báo đã hủy", async () => {
    let down = false
    await open([adminSession(7)], (serve) => [
      {
        method: "POST",
        url: sessionUrl(7, "cancel"),
        respond: (request, nth) => {
          const reply = serve(request)
          down = nth === 1
          return nth === 1 ? { networkError: true } : reply
        },
      },
      { method: "GET", url: SESSIONS_URL, respond: (request) => (down ? { networkError: true } : serve(request)) },
    ])
    await cancel("Phiên 7")
    expect(inCancel().getByText(NETWORK)).toBeTruthy()
    await click(inCancel().getByRole("button", { name: "Hủy phiên" }))
    await advance(50)
    expect(alerts()).toEqual(["Đã hủy phiên Phiên 7."])
  })

  it("quản trị viên khác hủy trước với lý do khác: không nhận là mình làm", async () => {
    const { server } = await open([adminSession(7)])
    await click(button("Hủy phiên Phiên 7"))
    fireEvent.change(reasonBox(), { target: { value: "Của tôi" } })
    Object.assign(server.sessions[0], { status: "CANCELLED", cancelReason: "Của người khác", version: 1 })
    await click(inCancel().getByRole("button", { name: "Hủy phiên" }))
    expect(alerts()).toEqual([`Phiên 7: ${NOT_SCHEDULED}`])
  })
})
