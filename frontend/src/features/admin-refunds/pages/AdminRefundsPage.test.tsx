import { focusManager } from "@tanstack/react-query"
import { act, screen, within } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { RefundView } from "@/features/admin-refunds/api/types"
import { adminDish, refund } from "@/test/adminData"
import { DISHES_URL, headerCount, newProfile, REFUNDS, REFUNDS_URL, renderAdmin, retryUrl, startAdminSession, stopAdminSession } from "@/test/adminHarness"
import { advance, click, failure, wait } from "@/test/merchantHarness"
import type { RecordedRequest, Reply, Scenario } from "@/test/mockAdapter"
import { http } from "@/lib/http"

beforeEach(startAdminSession)
afterEach(() => {
  focusManager.setFocused(undefined)
  stopAdminSession()
})

const UNCLEAR = "Chưa rõ kết quả. Kiểm tra lại danh sách trước khi bấm lần nữa."

type Scenarios = (serve: (request: RecordedRequest) => Reply) => Scenario[]
const open = (refunds: RefundView[], scenarios?: Scenarios, entry = REFUNDS) => renderAdmin(entry, [], scenarios, [], { refunds })

const alerts = () => [...document.querySelectorAll("main [data-slot=alert]")].map((alert) => alert.textContent)
const rows = () => screen.queryAllByRole("row", { hidden: true }).slice(1)
const cells = (row: HTMLElement) => within(row).getAllByRole("cell").map((cell) => cell.textContent)
const headers = () => screen.getAllByRole("columnheader").map((cell) => cell.textContent)
const button = (name: string | RegExp) => screen.getByRole<HTMLButtonElement>("button", { name })
const dialog = () => screen.queryByRole("alertdialog")
const inDialog = () => within(screen.getByRole("alertdialog"))
const address = (router: { state: { location: { pathname: string; search: string } } }) => router.state.location.pathname + router.state.location.search

const first = (overrides: Partial<RefundView> = {}) => refund(14, { orderCode: "DH2612270031", ...overrides })

async function retry(code = "DH2612270031") {
  await click(button(`Chạy lại ${code}`))
  await click(inDialog().getByRole("button", { name: "Chạy lại" }))
}

describe("danh sách", () => {
  it("'Chưa hoàn được': lệnh cũ trước, đủ cột, lỗi nguyên văn, có nút", async () => {
    const { requests } = await open([
      refund(15, { orderCode: "DH2612280004", amount: 119_000, reason: "CONFIRMATION_TIMEOUT", requestedAt: "2026-12-28T01:16:00Z", lastError: "vnp_ResponseCode 94" }),
      first(),
      refund(16, { status: "SUCCESS" }),
    ])
    expect(headers()).toEqual(["Đơn", "Số tiền", "Lý do hoàn", "Số lần thử", "Lỗi gần nhất", "Thao tác"])
    expect(rows().map(cells)).toEqual([
      ["DH2612270031Yêu cầu lúc 27/12/2026 19:42", "190.000₫", "Quán từ chối đơn", "5", "vnp_ResponseCode 99", "Chạy lại DH2612270031"],
      ["DH2612280004Yêu cầu lúc 28/12/2026 08:16", "119.000₫", "Quán không xác nhận kịp", "5", "vnp_ResponseCode 94", "Chạy lại DH2612280004"],
    ])
    expect(headerCount("Hoàn tiền")).toBe(2)
    // Khung và trang dùng chung một lượt hỏi.
    expect(requests.filter(({ url }) => url === REFUNDS_URL).map(({ params }) => params)).toEqual([{ status: "FAILED", page: 0, size: 20 }])
  })

  it("'Đang hoàn tiền': không có nút; chưa có lỗi thì nói rõ; số ở thanh trên vẫn là lệnh chưa hoàn được", async () => {
    const { router, requests } = await open([first(), refund(15, { status: "PENDING", retryCount: 0, lastError: null })])
    await click(button("Đang hoàn tiền"))
    expect(address(router)).toBe(`${REFUNDS}?trang-thai=dang-hoan`)
    expect(headers()).toEqual(["Đơn", "Số tiền", "Lý do hoàn", "Số lần thử", "Lỗi gần nhất"])
    expect(cells(rows()[0]).slice(3)).toEqual(["0", "Chưa có lỗi"])
    expect(screen.queryByRole("button", { name: /^Chạy lại/ })).toBeNull()
    expect(headerCount("Hoàn tiền")).toBe(1)
    expect(requests.filter(({ url }) => url === REFUNDS_URL).slice(1).map(({ params }) => params)).toEqual(
      expect.arrayContaining([
        { status: "PENDING", page: 0, size: 20 },
        { status: "FAILED", page: 0, size: 1 },
      ])
    )
  })

  it("'Đã hoàn tiền': cột cuối là 'Hoàn lúc'", async () => {
    await open([refund(15, { status: "SUCCESS", completedAt: "2026-12-28T03:00:00Z" })], undefined, `${REFUNDS}?trang-thai=da-hoan`)
    expect(headers()).toEqual(["Đơn", "Số tiền", "Lý do hoàn", "Số lần thử", "Hoàn lúc"])
    expect(cells(rows()[0])[4]).toBe("28/12/2026 10:00")
  })

  it("trống theo từng bộ lọc", async () => {
    await open([])
    expect(screen.getByText("Không có lệnh nào chưa hoàn được")).toBeTruthy()
    await click(button("Đang hoàn tiền"))
    expect(screen.getByText("Không có lệnh nào đang hoàn tiền")).toBeTruthy()
    await click(button("Đã hoàn tiền"))
    expect(screen.getByText("Chưa có lệnh nào đã hoàn tiền")).toBeTruthy()
  })

  it.each([
    ["chưa hoàn được", REFUNDS],
    ["đã hoàn tiền", `${REFUNDS}?trang-thai=da-hoan`],
  ])("hỏi lại mỗi 15 giây (%s), tab ẩn thì ngừng", async (_name, entry) => {
    const { server, mock } = await open([], undefined, entry)
    server.refunds.push(first(), refund(15, { status: "SUCCESS" }))
    await advance(15_100)
    expect(rows()).toHaveLength(1)
    expect(headerCount("Hoàn tiền")).toBe(1)
    act(() => focusManager.setFocused(false))
    const before = mock.count("GET", REFUNDS_URL)
    await advance(60_000)
    expect(mock.count("GET", REFUNDS_URL)).toBe(before)
  })

  it("phân trang nằm trên địa chỉ", async () => {
    const { router } = await open(Array.from({ length: 21 }, (_, index) => refund(index + 10)))
    await click(button(/sau/i))
    await advance(20)
    expect(address(router)).toBe(`${REFUNDS}?trang=2`)
    expect(rows()).toHaveLength(1)
  })

  it("payment-service lỗi: trang báo lỗi, số của mục khác vẫn hiện", async () => {
    await renderAdmin(REFUNDS, [newProfile(1)], () => [{ method: "GET", url: REFUNDS_URL, respond: failure(503, "DOWN") }], [adminDish(1)])
    expect(screen.getByText("Không tải được danh sách")).toBeTruthy()
    expect([headerCount("Nhà hàng"), headerCount("Món ăn"), headerCount("Hoàn tiền")]).toEqual([1, 1, null])
  })

  it("restaurant-service lỗi: trang hoàn tiền vẫn chạy", async () => {
    await open([first()], () => [{ method: "GET", url: DISHES_URL, respond: failure(503, "DOWN") }])
    expect(rows()).toHaveLength(1)
    expect(headerCount("Hoàn tiền")).toBe(1)
  })
})

describe("chạy lại", () => {
  it("luôn hỏi lại, nêu số tiền và mã đơn; chờ tới 60 giây; SUCCESS: báo, rời danh sách, số giảm", async () => {
    const { writes, server } = await open([first(), refund(15)])
    const timeouts: unknown[] = []
    const adapter = http.defaults.adapter as (config: { url?: string; timeout?: number }) => Promise<never>
    http.defaults.adapter = (config) => {
      if (config.url?.endsWith("/retry")) timeouts.push(config.timeout)
      return adapter(config)
    }
    await click(button("Chạy lại DH2612270031"))
    expect(inDialog().getByRole("heading").textContent).toBe("Hoàn 190.000₫ cho đơn DH2612270031?")
    expect(inDialog().getByText("Hệ thống gọi cổng thanh toán một lần để hoàn tiền cho khách.")).toBeTruthy()
    expect(writes()).toEqual([])
    await click(inDialog().getByRole("button", { name: "Chạy lại" }))
    expect(writes()).toEqual([[retryUrl(14), undefined]])
    expect(timeouts).toEqual([60_000])
    expect(alerts()).toEqual(["Đã hoàn 190.000₫ cho đơn DH2612270031."])
    expect(rows()).toHaveLength(1)
    expect(headerCount("Hoàn tiền")).toBe(1)
    expect(server.refunds[0].status).toBe("SUCCESS")
  })

  it("xong thì tải lại danh sách ngay, không chờ nhịp 15 giây", async () => {
    const { server } = await open([first()])
    server.refunds.push(refund(15), refund(16))
    await retry()
    expect(rows()).toHaveLength(2)
  })

  it("danh sách đổi ngay từ phản hồi, không chờ lượt tải lại", async () => {
    let stuck = false
    await open([first(), refund(15)], (serve) => [
      { method: "GET", url: /./, respond: (request) => (stuck ? new Promise<Reply>(() => {}) : serve(request)) },
      {
        method: "POST",
        url: retryUrl(14),
        respond: (request) => {
          stuck = true
          return serve(request)
        },
      },
    ])
    await retry()
    expect(alerts()).toEqual(["Đã hoàn 190.000₫ cho đơn DH2612270031."])
    expect(rows()).toHaveLength(1)
    expect(headerCount("Hoàn tiền")).toBe(1)
  })

  it("hoàn xong lệnh cuối: hết viên số, danh sách trống", async () => {
    await open([first()])
    await retry()
    expect(headerCount("Hoàn tiền")).toBeNull()
    expect(screen.getByText("Không có lệnh nào chưa hoàn được")).toBeTruthy()
  })

  it("200 nhưng FAILED: không nói đã hoàn; báo lỗi mới, dòng ở lại với lỗi mới, số không đổi", async () => {
    const { server } = await open([first()])
    server.gateway.result = "FAILED"
    await retry()
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual(["Cổng thanh toán vẫn chưa hoàn được đơn DH2612270031. Lỗi: vnp_ResponseCode 94."])
    expect(document.querySelector("main [data-slot=alert]")?.getAttribute("role")).toBe("alert")
    expect(cells(rows()[0]).slice(3, 5)).toEqual(["5", "vnp_ResponseCode 94"])
    expect(headerCount("Hoàn tiền")).toBe(1)
  })

  it("200 với PENDING: bộ quét đã giành lệnh", async () => {
    const { server } = await open([first()])
    server.gateway.result = "PENDING"
    await retry()
    expect(alerts()).toEqual(["Đơn DH2612270031 đang được hoàn tiền."])
    expect(rows()).toHaveLength(0)
  })

  it.each([
    ["SUCCESS", "DH2612270031: Đơn này đã được hoàn tiền."],
    ["PENDING", "DH2612270031: Đơn này đang được hoàn tiền."],
  ] as const)("REFUND_NOT_FAILED, đang %s: đóng hộp, tải lại, báo", async (status, expected) => {
    const { server } = await open([first()])
    await click(button("Chạy lại DH2612270031"))
    server.refunds[0].status = status
    await click(inDialog().getByRole("button", { name: "Chạy lại" }))
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([expected])
    expect(rows()).toHaveLength(0)
  })

  it("REFUND_NOT_FOUND", async () => {
    const { server } = await open([first()])
    await click(button("Chạy lại DH2612270031"))
    server.refunds.length = 0
    await click(inDialog().getByRole("button", { name: "Chạy lại" }))
    expect(alerts()).toEqual(["DH2612270031: Không tìm thấy lệnh hoàn này."])
  })

  it.each<[string, Reply]>([
    ["hết giờ chờ", { timeout: true }],
    ["mất mạng", { networkError: true }],
    ["504", failure(504, "GATEWAY_TIMEOUT")],
  ])("%s: lệnh có thể vẫn đang chạy, nên đóng hộp, tải lại, không nói thất bại, không tự gửi lại", async (_name, lost) => {
    const { writes, server } = await open([first()], () => [
      {
        method: "POST",
        url: retryUrl(14),
        respond: () => {
          server.refunds[0].status = "PENDING"
          return lost
        },
      },
    ])
    await retry()
    expect(dialog()).toBeNull()
    expect(alerts()).toEqual([`DH2612270031: ${UNCLEAR}`])
    expect(rows()).toHaveLength(0)
    expect(headerCount("Hoàn tiền")).toBeNull()
    await advance(60_000)
    expect(writes()).toHaveLength(1)
    // Không suy ra "đã hoàn" từ việc lệnh rời danh sách.
    expect(alerts()).toEqual([`DH2612270031: ${UNCLEAR}`])
  })

  it("chưa rõ kết quả mà lệnh vẫn còn trong danh sách: bấm lại được", async () => {
    const { writes } = await open([first()], (serve) => [
      { method: "POST", url: retryUrl(14), respond: (request, nth) => (nth === 1 ? { networkError: true } : serve(request)) },
    ])
    await retry()
    await retry()
    expect(writes()).toHaveLength(2)
    expect(alerts()).toEqual(["Đã hoàn 190.000₫ cho đơn DH2612270031."])
  })

  it("cổng trả lời chậm: bấm đúp chỉ gửi một lần, không đóng được hộp, con trỏ tới câu báo khi xong", async () => {
    const { writes } = await open([first()], (serve) => [
      {
        method: "POST",
        url: retryUrl(14),
        respond: async (request) => {
          await wait(40_000)
          return serve(request)
        },
      },
    ])
    await click(button("Chạy lại DH2612270031"))
    const confirm = inDialog().getByRole("button", { name: "Chạy lại" })
    act(() => {
      confirm.click()
      confirm.click()
    })
    await advance(20_000)
    expect(inDialog().getByRole<HTMLButtonElement>("button", { name: "Quay lại" }).disabled).toBe(true)
    await advance(20_100)
    await advance(20)
    expect(writes()).toHaveLength(1)
    expect(document.activeElement?.textContent).toBe("Đã hoàn 190.000₫ cho đơn DH2612270031.")
  })

  it("'Quay lại' không gửi gì", async () => {
    const { writes } = await open([first()])
    await click(button("Chạy lại DH2612270031"))
    await click(inDialog().getByRole("button", { name: "Quay lại" }))
    expect(dialog()).toBeNull()
    expect(writes()).toEqual([])
  })
})
