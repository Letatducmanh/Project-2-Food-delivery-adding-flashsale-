import { focusManager } from "@tanstack/react-query"
import { act, fireEvent, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { AdminRegistration, AdminSession } from "@/features/admin-flash-sale/api/types"
import { adminRegistration, adminSession } from "@/test/adminData"
import { FLASH_SALE, itemUrl, renderAdmin, SESSIONS_URL, sessionUrl, startAdminSession, stopAdminSession } from "@/test/adminHarness"
import { OTHER_ADMIN_ID } from "@/test/adminServer"
import { advance, click, failure, wait } from "@/test/merchantHarness"
import type { RecordedRequest, Reply, Scenario } from "@/test/mockAdapter"

beforeEach(startAdminSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const PAGE = `${FLASH_SALE}/7`
const NETWORK = "Không kết nối được tới hệ thống. Kiểm tra mạng rồi bấm lại."
const NOT_SCHEDULED = "Phiên không còn ở trạng thái sắp diễn ra nên không làm được việc này."
const MOVED = "Việc này vừa được xử lý ở nơi khác. Đã tải lại trạng thái mới nhất."

type Scenarios = (serve: (request: RecordedRequest) => Reply) => Scenario[]
interface Setup {
  entry?: string
  session?: Partial<AdminSession>
  scenarios?: Scenarios
}
const open = (registrations: AdminRegistration[], { entry = PAGE, session, scenarios }: Setup = {}) =>
  renderAdmin(entry, [], scenarios, [], { sessions: [adminSession(7, { name: "Flash Sale tối 18h", ...session }), adminSession(8)], registrations })

const alerts = () => [...document.querySelectorAll("main [data-slot=alert]")].map((alert) => alert.textContent)
const rows = () => screen.queryAllByRole("row", { hidden: true }).slice(1)
const cells = (row: HTMLElement) => within(row).getAllByRole("cell").map((cell) => cell.textContent)
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const decisions = () => screen.queryAllByRole("button", { name: /^(Duyệt|Từ chối) / })
const dialog = () => screen.queryByRole("alertdialog")
const inDialog = () => within(screen.getByRole("alertdialog"))
const address = (router: { state: { location: { pathname: string; search: string } } }) => router.state.location.pathname + router.state.location.search

async function approve(name = "Món 31") {
  await click(button(`Duyệt ${name}`))
  await click(inDialog().getByRole("button", { name: "Duyệt" }))
}

async function reject(reason = "Mức giảm quá thấp", name = "Món 31") {
  await click(button(`Từ chối ${name}`))
  fireEvent.change(inDialog().getByRole("textbox"), { target: { value: reason } })
  await click(inDialog().getByRole("button", { name: "Từ chối" }))
}

describe("nội dung", () => {
  it("đầu trang, đủ cột, phần trăm giảm của máy chủ, lý do từ chối, nút chỉ ở đăng ký đang chờ", async () => {
    await open([
      adminRegistration(31, { discountPercent: 31 }),
      adminRegistration(32, { status: "APPROVED" }),
      adminRegistration(33, { status: "REJECTED", reviewNote: "Mức giảm quá thấp", restaurantName: "Phở Bát Đá" }),
    ])
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Flash Sale tối 18h")
    expect(screen.getByText("18:00 – 19:00, 28/12/2026 · Chỉ duyệt được trước khi phiên mở.")).toBeTruthy()
    expect(screen.getAllByRole("columnheader").map((cell) => cell.textContent)).toEqual(["Món", "Giá sale", "Số suất", "Trạng thái", "Thao tác"])
    expect(rows().map(cells)).toEqual([
      ["Món 31Cơm Niêu Hương Sen", "45.000₫Giá gốc 65.000₫Giảm -31%", "100 suấtTối đa 2 mỗi khách", "Chờ duyệt", "Từ chối Món 31Duyệt Món 31"],
      ["Món 32Cơm Niêu Hương Sen", "45.000₫Giá gốc 65.000₫Giảm -30%", "100 suấtTối đa 2 mỗi khách", "Được bán", ""],
      ["Món 33Phở Bát Đá", "45.000₫Giá gốc 65.000₫Giảm -30%", "100 suấtTối đa 2 mỗi khách", "Bị từ chốiLý do: Mức giảm quá thấp", ""],
    ])
  })

  it.each([
    ["ACTIVE", "Đang diễn ra"],
    ["ENDED", "Đã kết thúc"],
    ["CANCELLED", "Đã hủy"],
  ] as const)("phiên %s: không có nút, câu dưới tên phiên đổi", async (status, label) => {
    await open([adminRegistration(31)], { session: { status } })
    expect(decisions()).toEqual([])
    expect(screen.getByText(/Phiên này không còn duyệt đăng ký được\.$/)).toBeTruthy()
    expect(screen.getByText(label)).toBeTruthy()
  })

  it("trống, trống theo bộ lọc; bộ lọc và trang trên địa chỉ, giữ chỗ quay về", async () => {
    const { router, requests } = await open([], { entry: `${PAGE}?ds-trang-thai=da-ket-thuc&ds-trang=3` })
    expect(screen.getByText("Chưa có món nào đăng ký")).toBeTruthy()
    await click(button("Được bán"))
    expect(screen.getByText("Không có đăng ký nào ở trạng thái này")).toBeTruthy()
    expect(address(router)).toBe(`${PAGE}?trang-thai=duoc-ban&ds-trang-thai=da-ket-thuc&ds-trang=3`)
    expect(requests.at(-1)).toEqual({ url: sessionUrl(7, "items"), params: { status: "APPROVED", page: 0, size: 20 } })
    expect(screen.getByRole("link", { name: "Quay lại Flash Sale" }).getAttribute("href")).toBe(`${FLASH_SALE}?trang-thai=da-ket-thuc&trang=3`)
  })

  it("phân trang", async () => {
    const { router } = await open(Array.from({ length: 21 }, (_, index) => adminRegistration(index + 1)))
    await click(button(/sau/i))
    await advance(20)
    expect(address(router)).toBe(`${PAGE}?trang=2`)
    expect(rows()).toHaveLength(1)
  })

  it.each(["999", "abc", "0"])("mã phiên %s: không tìm thấy phiên, không hỏi đăng ký", async (id) => {
    const { mock } = await open([adminRegistration(31)], { entry: `${FLASH_SALE}/${id}` })
    expect(screen.getByText("Không tìm thấy phiên này")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Quay lại Flash Sale" })).toBeTruthy()
    expect(mock.calls.filter((call) => call.url.endsWith("/items"))).toEqual([])
  })

  it("phiên nằm ở trang sau của danh sách vẫn tìm thấy", async () => {
    const many = Array.from({ length: 101 }, (_, index) => adminSession(index + 100, { startAt: "2026-12-30T01:00:00Z", endAt: "2026-12-30T02:00:00Z" }))
    await renderAdmin(PAGE, [], undefined, [], { sessions: [...many, adminSession(7, { name: "Phiên xa" })], registrations: [] })
    expect(screen.getByRole("heading", { level: 1 }).textContent).toBe("Phiên xa")
  })

  it("không tải được phiên: báo, 'Thử lại'", async () => {
    let down = true
    await open([adminRegistration(31)], {
      scenarios: (serve) => [{ method: "GET", url: SESSIONS_URL, respond: (request) => (down ? failure(503, "DOWN") : serve(request)) }],
    })
    expect(screen.getByText("Không tải được phiên")).toBeTruthy()
    down = false
    await click(button("Thử lại"))
    await advance(20)
    expect(rows()).toHaveLength(1)
  })
})

describe("duyệt", () => {
  it("hỏi lại, nêu giá và số suất; xong thì đổi trạng thái và hết nút", async () => {
    const { writes } = await open([adminRegistration(31)])
    await click(button("Duyệt Món 31"))
    expect(inDialog().getByRole("heading").textContent).toBe("Duyệt Món 31 vào phiên?")
    expect(inDialog().getByText("Cơm Niêu Hương Sen bán 45.000₫, 100 suất, tối đa 2 mỗi khách. Duyệt rồi không gỡ khỏi phiên được.")).toBeTruthy()
    expect(writes()).toEqual([])
    await click(inDialog().getByRole("button", { name: "Duyệt" }))
    expect(writes()).toEqual([[itemUrl(31, "approve"), undefined]])
    expect(alerts()).toEqual(["Đã duyệt Món 31 vào phiên."])
    expect(cells(rows()[0])[3]).toBe("Được bán")
    expect(decisions()).toEqual([])
  })

  it("xong thì tải lại danh sách ngay, không chờ nhịp 15 giây", async () => {
    const { server } = await open([adminRegistration(31)])
    server.registrations.push(adminRegistration(32))
    await approve()
    expect(rows()).toHaveLength(2)
  })

  it("danh sách đổi ngay từ phản hồi, không chờ lượt tải lại", async () => {
    let stuck = false
    await open([adminRegistration(31)], { scenarios: (serve) => [
      { method: "GET", url: /./, respond: (request) => (stuck ? new Promise<Reply>(() => {}) : serve(request)) },
      {
        method: "POST",
        url: itemUrl(31, "approve"),
        respond: (request) => {
          stuck = true
          return serve(request)
        },
      },
    ] })
    await approve()
    expect(alerts()).toEqual(["Đã duyệt Món 31 vào phiên."])
    expect(cells(rows()[0])[3]).toBe("Được bán")
  })

  it("đang lọc 'Chờ duyệt' thì dòng rời danh sách", async () => {
    await open([adminRegistration(31), adminRegistration(32)], { entry: `${PAGE}?trang-thai=cho-duyet` })
    await approve()
    expect(rows().map((row) => cells(row)[0])).toEqual(["Món 32Cơm Niêu Hương Sen"])
  })

  it("bấm đúp chỉ gửi một lần", async () => {
    const { writes } = await open([adminRegistration(31)], {
      scenarios: (serve) => [
        {
          method: "POST",
          url: itemUrl(31, "approve"),
          respond: async (request) => {
            await wait(500)
            return serve(request)
          },
        },
      ],
    })
    await click(button("Duyệt Món 31"))
    const confirm = inDialog().getByRole("button", { name: "Duyệt" })
    act(() => {
      confirm.click()
      confirm.click()
    })
    await advance(600)
    expect(writes()).toHaveLength(1)
    expect(alerts()).toEqual(["Đã duyệt Món 31 vào phiên."])
  })

  it("quản trị viên khác đã duyệt (ITEM_ALREADY_REVIEWED): đóng hộp, tải lại, báo", async () => {
    const { server } = await open([adminRegistration(31)])
    await click(button("Duyệt Món 31"))
    Object.assign(server.registrations[0], { status: "APPROVED", reviewedBy: OTHER_ADMIN_ID })
    await click(inDialog().getByRole("button", { name: "Duyệt" }))
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([`Món 31: ${MOVED}`])
    expect(cells(rows()[0])[3]).toBe("Được bán")
  })

  it("phiên đã mở (SESSION_NOT_SCHEDULED): đóng hộp, báo, mọi nút biến mất", async () => {
    const { server } = await open([adminRegistration(31), adminRegistration(32)])
    await click(button("Duyệt Món 31"))
    server.sessions[0].status = "ACTIVE"
    await click(inDialog().getByRole("button", { name: "Duyệt" }))
    expect(alerts()).toEqual([`Món 31: ${NOT_SCHEDULED}`])
    expect(decisions()).toEqual([])
    expect(screen.getByText("Đang diễn ra")).toBeTruthy()
  })

  it("ITEM_NOT_FOUND: đóng hộp, báo", async () => {
    await open([adminRegistration(31)], { scenarios: () => [{ method: "POST", url: itemUrl(31, "approve"), respond: failure(404, "ITEM_NOT_FOUND") }] })
    await approve()
    expect(alerts()).toEqual(["Món 31: Không tìm thấy đăng ký này."])
  })

  it("mất phản hồi mà máy chủ đã duyệt, đang lọc 'Chờ duyệt': vẫn biết là mình vừa duyệt", async () => {
    const { writes } = await open([adminRegistration(31)], {
      entry: `${PAGE}?trang-thai=cho-duyet`,
      scenarios: (serve) => [
        {
          method: "POST",
          url: itemUrl(31, "approve"),
          respond: (request) => {
            serve(request)
            return { networkError: true }
          },
        },
      ],
    })
    await approve()
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual(["Đã duyệt Món 31 vào phiên."])
    expect(screen.getByText("Không có đăng ký nào ở trạng thái này")).toBeTruthy()
    expect(writes()).toHaveLength(1)
  })

  it("mất phản hồi, chưa tải lại được, bấm nữa thì ITEM_ALREADY_REVIEWED do chính lần trước: báo đã duyệt", async () => {
    let down = false
    await open([adminRegistration(31)], {
      scenarios: (serve) => [
        {
          method: "POST",
          url: itemUrl(31, "approve"),
          respond: (request, nth) => {
            const reply = serve(request)
            down = nth === 1
            return nth === 1 ? { networkError: true } : reply
          },
        },
        { method: "GET", url: sessionUrl(7, "items"), respond: (request) => (down ? { networkError: true } : serve(request)) },
      ],
    })
    await approve()
    expect(inDialog().getByText(NETWORK)).toBeTruthy()
    await click(inDialog().getByRole("button", { name: "Duyệt" }))
    await advance(50)
    expect(alerts()).toEqual(["Đã duyệt Món 31 vào phiên."])
  })

  it("mất mạng, máy chủ chưa nhận: giữ hộp, báo, không tự gửi lại", async () => {
    const { writes } = await open([adminRegistration(31)], {
      scenarios: (serve) => [
        { method: "POST", url: itemUrl(31, "approve"), respond: (request, nth) => (nth === 1 ? { networkError: true } : serve(request)) },
      ],
    })
    await approve()
    expect(inDialog().getByText(NETWORK)).toBeTruthy()
    await advance(30_000)
    expect(writes()).toHaveLength(1)
    await click(inDialog().getByRole("button", { name: "Duyệt" }))
    expect(alerts()).toEqual(["Đã duyệt Món 31 vào phiên."])
  })
})

describe("từ chối", () => {
  it("bắt buộc lý do, tối đa 500 ký tự; gửi lý do; hiện lý do", async () => {
    const { writes } = await open([adminRegistration(31)])
    await click(button("Từ chối Món 31"))
    expect(inDialog().getByRole("heading").textContent).toBe("Từ chối Món 31?")
    expect(inDialog().getByText("Chủ quán thấy lý do này. Món này không đăng ký lại vào phiên này được.")).toBeTruthy()
    expect(inDialog().getByText("0/500")).toBeTruthy()
    expect(inDialog().getByRole<HTMLButtonElement>("button", { name: "Từ chối" }).disabled).toBe(true)
    fireEvent.change(inDialog().getByRole("textbox"), { target: { value: " Mức giảm quá thấp " } })
    await click(inDialog().getByRole("button", { name: "Từ chối" }))
    expect(writes()).toEqual([[itemUrl(31, "reject"), { reason: "Mức giảm quá thấp" }]])
    expect(alerts()).toEqual(["Đã từ chối Món 31."])
    expect(cells(rows()[0])[3]).toBe("Bị từ chốiLý do: Mức giảm quá thấp")
  })

  it("máy chủ chê lý do: câu của máy chủ trong hộp", async () => {
    await open([adminRegistration(31)], {
      scenarios: () => [
        { method: "POST", url: itemUrl(31, "reject"), respond: failure(400, "VALIDATION_ERROR", { errors: [{ field: "reason", message: "Lý do sai" }] }) },
      ],
    })
    await reject()
    expect(inDialog().getByText("Lý do sai")).toBeTruthy()
  })
})

describe("hỏi lại định kỳ", () => {
  it("phiên mở lúc đang xem: mọi nút biến mất, trạng thái và câu dưới tên phiên đổi", async () => {
    const { server } = await open([adminRegistration(31)])
    expect(decisions()).toHaveLength(2)
    server.sessions[0].status = "ACTIVE"
    await advance(15_100)
    expect(decisions()).toEqual([])
    expect(screen.getByText("Đang diễn ra")).toBeTruthy()
    expect(screen.getByText(/Phiên này không còn duyệt đăng ký được\.$/)).toBeTruthy()
  })

  it("phiên mở mà danh sách phiên chưa tải lại được: theo trạng thái ghi ở đăng ký", async () => {
    let down = false
    const { server } = await open([adminRegistration(31)], {
      scenarios: (serve) => [{ method: "GET", url: SESSIONS_URL, respond: (request) => (down ? failure(503, "DOWN") : serve(request)) }],
    })
    server.sessions[0].status = "ACTIVE"
    down = true
    await advance(15_100)
    expect(decisions()).toEqual([])
    expect(screen.getByText("Đang diễn ra")).toBeTruthy()
  })

  it("phiên mở lúc hộp thoại đang mở: đóng hộp và báo", async () => {
    const { server, writes } = await open([adminRegistration(31)])
    await click(button("Duyệt Món 31"))
    server.sessions[0].status = "ACTIVE"
    await advance(15_100)
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([`Món 31: ${NOT_SCHEDULED}`])
    expect(writes()).toEqual([])
  })

  it("quản trị viên khác xử lý lúc hộp thoại đang mở: đóng hộp và báo", async () => {
    const { server } = await open([adminRegistration(31)])
    await click(button("Từ chối Món 31"))
    Object.assign(server.registrations[0], { status: "APPROVED", reviewedBy: OTHER_ADMIN_ID })
    await advance(15_100)
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([`Món 31: ${MOVED}`])
  })

  it("chỉ hỏi lại khi phiên sắp diễn ra; tab ẩn thì ngừng", async () => {
    const { mock } = await open([adminRegistration(31)], { session: { status: "ENDED" } })
    const asked = () => mock.calls.filter((call) => call.url.includes("flashsale-service")).length
    const before = asked()
    await advance(60_000)
    expect(asked()).toBe(before)
  })

  it("đăng ký mới hiện ra sau 15 giây; tab ẩn thì ngừng", async () => {
    const { server, mock } = await open([adminRegistration(31)])
    server.registrations.push(adminRegistration(32))
    await advance(15_100)
    expect(rows()).toHaveLength(2)
    act(() => focusManager.setFocused(false))
    const before = mock.count("GET", sessionUrl(7, "items"))
    await advance(60_000)
    expect(mock.count("GET", sessionUrl(7, "items"))).toBe(before)
  })
})
