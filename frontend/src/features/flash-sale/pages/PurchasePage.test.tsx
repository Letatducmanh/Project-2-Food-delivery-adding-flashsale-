import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, fireEvent, render, screen, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { Link, MemoryRouter, Route, Routes, useLocation } from "react-router"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { getAccessToken, resetSessionStoreForTests, setSession } from "@/features/auth/session/sessionStore"
import type { FlashSaleItem, FlashSaleSession } from "@/features/flash-sale/api/types"
import { PurchasePage } from "@/features/flash-sale/pages/PurchasePage"
import { active, item, response, scheduled } from "@/features/flash-sale/testData"
import { http, installAuthInterceptors } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply, type Scenario } from "@/test/mockAdapter"

const SESSIONS = "/api/flashsale-service/sessions"
const RESERVE = "/api/flashsale-service/reservations"
const ID = "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33"
const customer = { id: 324, email: "khach@example.com", fullName: "Khách", roles: ["CUSTOMER"] }
const originalAdapter = http.defaults.adapter

const ok = (sessions: FlashSaleSession[], serverTime?: string): Reply => ({ status: 200, data: response(sessions, serverTime) })
const withItem = (over: Partial<FlashSaleItem>, others: FlashSaleItem[] = []) => ok([active({ items: [item(over), ...others] })])
const created: Reply = {
  status: 201,
  data: { reservationId: ID, itemId: 31, quantity: 1, unitPrice: 45000, status: "RESERVED", expiresAt: "2026-12-27T05:40:25Z", createdAt: "2026-12-27T05:35:25Z" },
}
const failure = (status: number, code: string, extra: Record<string, unknown> = {}): Reply => ({ status, data: { code, message: "x", ...extra } })

let mock: MockAdapter
let uninstall: () => void

function Where() {
  const { pathname, search, state } = useLocation()
  return (
    <div>
      <p data-testid="path">{pathname + search}</p>
      <p data-testid="state">{JSON.stringify(state)}</p>
    </div>
  )
}

function setup({
  sessions = ok([active()]),
  reserve = created,
  delayMs,
  entry = "/flash-sale/mua/31",
}: { sessions?: Reply | ((nth: number) => Reply); reserve?: Scenario["respond"]; delayMs?: number; entry?: string } = {}) {
  mock = createMockAdapter([
    { method: "GET", url: SESSIONS, respond: typeof sessions === "function" ? (_r, nth) => sessions(nth) : sessions },
    { method: "POST", url: RESERVE, respond: reserve, delayMs },
  ])
  http.defaults.adapter = mock.adapter
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[entry]}>
        <Link to="/khac">rời trang</Link>
        <Routes>
          <Route path="/flash-sale/mua/:itemId" element={<PurchasePage />} />
          <Route path="*" element={<Where />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>
  )
}

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

const user = () => userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
const name = () => screen.getByLabelText("Họ tên người nhận") as HTMLInputElement
const submit = () => screen.getByRole("button", { name: "Giữ suất và đặt đơn" }) as HTMLButtonElement
const plus = () => screen.getByRole("button", { name: "Tăng số lượng" }) as HTMLButtonElement
const minus = () => screen.getByRole("button", { name: "Giảm số lượng" }) as HTMLButtonElement
const posts = () => mock.calls.filter((call) => call.method === "POST")
const summary = () => screen.getByRole("complementary", { name: "Tóm tắt" })

/** Đặt thẳng giá trị thay vì gõ từng phím: test này không kiểm việc gõ, và nhanh hơn khi máy đang tải nặng. */
async function fill() {
  const values: Array<[string, string]> = [
    ["Họ tên người nhận", " Trần Minh Khang "],
    ["Số điện thoại", "0901 234 567"],
    ["Địa chỉ (số nhà, đường)", "12 Lê Lợi"],
    ["Phường / Xã", "Bến Nghé"],
    ["Tỉnh / Thành phố", "TP. Hồ Chí Minh"],
  ]
  await screen.findByLabelText(values[0][0])
  for (const [label, value] of values) fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

beforeEach(() => {
  vi.useFakeTimers({ shouldAdvanceTime: true })
  resetSessionStoreForTests()
  uninstall = installAuthInterceptors({ getAccessToken })
  setSession({ accessToken: "AT", refreshToken: "RT", user: customer })
})

afterEach(() => {
  uninstall()
  http.defaults.adapter = originalAdapter
  resetSessionStoreForTests()
  vi.useRealTimers()
})

describe("trang mua: vào trang", () => {
  it("món đang mở bán: biểu mẫu trống, số lượng 1, tóm tắt không có tổng tiền", async () => {
    setup()
    expect((await screen.findByLabelText("Họ tên người nhận") as HTMLInputElement).value).toBe("")
    expect((screen.getByLabelText("Số điện thoại") as HTMLInputElement).value).toBe("")
    const box = summary()
    expect(box.textContent).toContain("45.000₫ / suất")
    expect(box.textContent).toContain("Số lượng1")
    expect(box.textContent).toContain("Phí giaoTính khi tạo đơn")
    expect(box.textContent).toContain("Thanh toánVNPay")
    expect(box.textContent).toContain("Suất được giữ trong ít phút để bạn thanh toán. Quá hạn, suất sẽ được trả lại.")
    expect(box.textContent).not.toMatch(/tổng|tạm tính/i)
    expect(screen.getByText("Tối đa 2 suất mỗi khách")).toBeTruthy()
    expect(screen.getByRole("timer").textContent).toContain("Kết thúc sau")
  })

  it("2/2 suất: nút cộng khóa, nút trừ bấm được; không nhân tiền theo số lượng", async () => {
    setup()
    const u = user()
    await screen.findByLabelText("Họ tên người nhận")
    await u.click(plus())
    expect(plus().disabled).toBe(true)
    expect(minus().disabled).toBe(false)
    expect(summary().textContent).toContain("Số lượng2")
    expect(document.body.textContent).not.toContain("90.000")
  })

  it.each(["/flash-sale/mua/abc", "/flash-sale/mua/0"])("%s: không tìm thấy, không gọi API", async (entry) => {
    setup({ entry })
    expect(await screen.findByText("Không tìm thấy món Flash Sale này")).toBeTruthy()
    expect(mock.calls).toHaveLength(0)
  })

  it.each<[string, Reply, string]>([
    ["không có món", ok([active({ items: [item({ itemId: 5 })] })]), "Không tìm thấy món Flash Sale này"],
    ["chưa đọc được số suất", ok([active({ itemsAvailable: false, items: [] })]), "Chưa tải được món này"],
    ["hết suất", withItem({ remaining: 0 }), "Đã hết suất"],
    ["phiên chưa mở", ok([scheduled({ items: [item({ remaining: undefined })] })]), "Phiên chưa mở"],
    ["quá giờ kết thúc", ok([active()], "2026-12-27T06:00:02Z"), "Phiên đã kết thúc"],
  ])("%s: thẻ trạng thái, không có biểu mẫu", async (_name, sessions, title) => {
    setup({ sessions })
    expect(await screen.findByRole("heading", { name: title })).toBeTruthy()
    expect(screen.queryByLabelText("Họ tên người nhận")).toBeNull()
  })

  it("phiên vừa mở trong lúc chờ: biểu mẫu tự hiện", async () => {
    setup({ sessions: (nth) => (nth === 1 ? ok([scheduled({ items: [item({ remaining: undefined })] })]) : ok([active()])) })
    await screen.findByRole("heading", { name: "Phiên chưa mở" })
    await advance(5100)
    expect(name()).toBeTruthy()
  })

  it("tải lỗi: báo lỗi và Thử lại", async () => {
    setup({ sessions: (nth) => (nth === 1 ? { status: 503, data: {} } : ok([active()])) })
    const u = user()
    await u.click(await screen.findByRole("button", { name: "Thử lại" }))
    expect(await screen.findByLabelText("Họ tên người nhận")).toBeTruthy()
  })
})

describe("trang mua: hỏi lại khi khách đang nhập", () => {
  it.each<[string, Reply, RegExp]>([
    ["hết suất", withItem({ remaining: 0 }), /Món vừa hết suất/],
    ["phiên biến mất", ok([]), /Phiên đã kết thúc/],
    ["Redis lỗi", ok([active({ itemsAvailable: false, items: [] })]), /Chưa tải được số suất/],
    ["món biến mất", ok([active({ items: [item({ itemId: 5 })] })]), /không còn bán trong phiên/],
  ])("%s: giữ món và nội dung nhập, khóa nút; có suất lại thì mở", async (_label, changed, text) => {
    setup({ sessions: (nth) => (nth === 2 ? changed : ok([active()])) })
    const u = user()
    await u.type(await screen.findByLabelText("Họ tên người nhận"), "Khang")
    await advance(5100)
    expect(within(summary()).getByText(text)).toBeTruthy()
    expect(submit().disabled).toBe(true)
    expect(name().value).toBe("Khang")
    expect(screen.getByRole("heading", { name: "Cơm niêu cá kho tộ" })).toBeTruthy()
    await advance(5000)
    expect(submit().disabled).toBe(false)
    expect(name().value).toBe("Khang")
  })

  it("suất tụt dưới số đang chọn: không tự đổi số, báo Chỉ còn 1 suất; giảm rồi gửi được", async () => {
    setup({ sessions: (nth) => (nth === 1 ? ok([active()]) : withItem({ remaining: 1 })) })
    const u = user()
    await screen.findByLabelText("Họ tên người nhận")
    await u.click(plus())
    await advance(5100)
    expect(summary().textContent).toContain("Số lượng2")
    expect(within(summary()).getByText(/Chỉ còn 1 suất/)).toBeTruthy()
    expect(submit().disabled).toBe(true)
    await u.click(minus())
    expect(submit().disabled).toBe(false)
  })

  it("hỏi lại bị lỗi: giữ nguyên trang", async () => {
    setup({ sessions: (nth) => (nth === 1 ? ok([active()]) : { networkError: true }) })
    await screen.findByLabelText("Họ tên người nhận")
    await advance(5100)
    expect(name()).toBeTruthy()
    expect(submit().disabled).toBe(false)
  })
})

describe("trang mua: gửi", () => {
  it("thân đúng, bấm hai lần một yêu cầu, sang trang giữ suất và không mang thông tin người nhận", async () => {
    setup({ delayMs: 300, reserve: { status: 201, data: { ...(created as { data: object }).data, quantity: 2 } } })
    const u = user()
    await fill()
    await u.click(plus())
    const button = submit()
    await act(async () => {
      button.click()
      button.click()
    })
    await advance(50)
    expect((screen.getByRole("button", { name: /Đang giữ suất/ }) as HTMLButtonElement).disabled).toBe(true)
    await advance(500)
    expect(posts()).toHaveLength(1)
    expect(posts()[0].body).toEqual({
      itemId: 31,
      quantity: 2,
      recipientName: "Trần Minh Khang",
      recipientPhone: "0901234567",
      deliveryStreet: "12 Lê Lợi",
      deliveryWard: "Bến Nghé",
      deliveryProvince: "TP. Hồ Chí Minh",
    })
    expect(screen.getByTestId("path").textContent).toBe(`/flash-sale/giu-suat/${ID}`)
    expect(JSON.parse(screen.getByTestId("state").textContent!)).toEqual({
      itemId: 31,
      dishName: "Cơm niêu cá kho tộ",
      restaurantName: "Cơm Niêu Hương Sen",
      imageUrl: "/api/restaurant-service/dishes/901/image",
      quantity: 2,
      unitPrice: 45000,
    })
  })

  it("biểu mẫu sai: báo ở ô, không gửi", async () => {
    setup()
    const u = user()
    await screen.findByLabelText("Họ tên người nhận")
    await u.click(submit())
    expect(await screen.findByText("Nhập họ tên người nhận")).toBeTruthy()
    expect(posts()).toHaveLength(0)
  })

  it("rời trang trong lúc đang gửi: không bị kéo sang trang giữ suất", async () => {
    setup({ delayMs: 1000 })
    const u = user()
    await fill()
    await u.click(submit())
    await u.click(screen.getByRole("link", { name: "rời trang" }))
    await advance(1500)
    expect(posts()).toHaveLength(1)
    expect(screen.getByTestId("path").textContent).toBe("/khac")
  })

  it("VALIDATION_ERROR gắn vào đúng ô, giữ nội dung", async () => {
    setup({ reserve: failure(400, "VALIDATION_ERROR", { errors: [{ field: "recipientPhone", message: "Số điện thoại không hợp lệ" }] }) })
    const u = user()
    await fill()
    await u.click(submit())
    expect(await screen.findByText("Số điện thoại không hợp lệ")).toBeTruthy()
    expect(screen.getByLabelText("Số điện thoại").getAttribute("aria-invalid")).toBe("true")
    expect(name().value).toBe(" Trần Minh Khang ")
  })

  it("SOLD_OUT khi còn 1 mà chọn 2: giữ biểu mẫu, nhắc giảm số lượng", async () => {
    setup({ sessions: (nth) => (nth === 1 ? ok([active()]) : withItem({ remaining: 1 })), reserve: failure(409, "SOLD_OUT") })
    const u = user()
    await fill()
    await u.click(plus())
    await u.click(submit())
    expect(await within(summary()).findByText(/Chỉ còn 1 suất/)).toBeTruthy()
    expect(name().value).toBe(" Trần Minh Khang ")
    expect(screen.queryByRole("heading", { name: "Đã hết suất" })).toBeNull()
  })

  it("SOLD_OUT hết hẳn: thẻ hết suất, gợi ý tối đa hai món còn suất cùng phiên", async () => {
    const others = [
      item({ itemId: 1, dishName: "Phở bò", remaining: 42 }),
      item({ itemId: 2, dishName: "Bánh mì", remaining: 0 }),
      item({ itemId: 3, dishName: "Trà sữa", remaining: 5 }),
      item({ itemId: 4, dishName: "Bún chả", remaining: 9 }),
    ]
    setup({ sessions: (nth) => (nth === 1 ? ok([active()]) : withItem({ remaining: 0 }, others)), reserve: failure(409, "SOLD_OUT") })
    const u = user()
    await fill()
    await u.click(submit())
    expect(await screen.findByRole("heading", { name: "Đã hết suất" })).toBeTruthy()
    expect(screen.getByText("Món này vừa được mua hết. Bạn chưa bị trừ tiền.")).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem món khác" }).getAttribute("href")).toBe("/flash-sale")
    expect(screen.getByRole("link", { name: "Về trang chủ" }).getAttribute("href")).toBe("/")
    const list = screen.getByRole("region", { name: "Còn suất trong phiên này" })
    expect(within(list).getAllByRole("link").map((a) => a.getAttribute("href"))).toEqual(["/flash-sale/mua/1", "/flash-sale/mua/3"])
  })

  it("hết suất và không món nào còn: ẩn khối gợi ý", async () => {
    setup({ sessions: withItem({ remaining: 0 }) })
    await screen.findByRole("heading", { name: "Đã hết suất" })
    expect(screen.queryByText("Còn suất trong phiên này")).toBeNull()
  })

  it("SOLD_OUT mà tải lại lỗi: báo ở tóm tắt, giữ biểu mẫu, bấm lại được", async () => {
    setup({ sessions: (nth) => (nth === 1 ? ok([active()]) : { networkError: true }), reserve: failure(409, "SOLD_OUT") })
    const u = user()
    await fill()
    await u.click(submit())
    expect(await within(summary()).findByText("Không còn đủ suất.")).toBeTruthy()
    expect(submit().disabled).toBe(false)
  })

  it.each<[string, Record<string, unknown>, string, string]>([
    ["có mã", { details: { reservationId: ID, expiresAt: "x" } }, "Xem suất đang giữ", `/flash-sale/giu-suat/${ID}`],
    ["không mã", {}, "Đơn của tôi", "/don-hang"],
  ])("ALREADY_RESERVED %s", async (_label, extra, link, href) => {
    setup({ reserve: failure(409, "ALREADY_RESERVED", extra) })
    const u = user()
    await fill()
    await u.click(submit())
    expect(await screen.findByRole("heading", { name: "Bạn đã giữ suất món này rồi" })).toBeTruthy()
    expect(screen.getByRole("link", { name: link }).getAttribute("href")).toBe(href)
  })

  it("hết giờ chờ rồi ALREADY_RESERVED có mã: coi như lần trước thành công, giữ số lượng của lần trước", async () => {
    setup({ reserve: (_r, nth) => (nth === 1 ? { timeout: true } : failure(409, "ALREADY_RESERVED", { details: { reservationId: ID } })) })
    const u = user()
    await fill()
    await u.click(plus())
    await u.click(submit())
    expect(await within(summary()).findByText("Hệ thống phản hồi quá chậm. Bấm lại để kiểm tra kết quả.")).toBeTruthy()
    expect(posts()).toHaveLength(1)
    await advance(20_000)
    expect(posts()).toHaveLength(1) // không tự gửi lại
    await u.click(minus())
    await u.click(submit())
    expect((await screen.findByTestId("path")).textContent).toBe(`/flash-sale/giu-suat/${ID}`)
    expect(JSON.parse(screen.getByTestId("state").textContent!).quantity).toBe(2)
  })

  it.each([
    ["SESSION_ENDED", 409, "Phiên đã kết thúc"],
    ["ITEM_WITHDRAWN", 409, "Món đã ngừng bán"],
    ["ITEM_NOT_FOUND", 404, "Không tìm thấy món Flash Sale này"],
  ])("%s: thẻ trạng thái và Xem món khác", async (code, status, title) => {
    setup({ reserve: failure(status, code) })
    const u = user()
    await fill()
    await u.click(submit())
    expect(await screen.findByRole("heading", { name: title })).toBeTruthy()
    expect(screen.getByRole("link", { name: "Xem món khác" })).toBeTruthy()
    expect(screen.queryByLabelText("Họ tên người nhận")).toBeNull()
  })

  it("503 báo ở tóm tắt, bấm lại gửi được", async () => {
    setup({ reserve: (_r, nth) => (nth === 1 ? failure(503, "PURCHASE_BUSY") : created) })
    const u = user()
    await fill()
    await u.click(submit())
    expect(await within(summary()).findByText("Đang có nhiều người mua cùng lúc. Thử lại sau vài giây.")).toBeTruthy()
    await u.click(submit())
    expect((await screen.findByTestId("path")).textContent).toBe(`/flash-sale/giu-suat/${ID}`)
  })

  it("503 SERVICE_UNAVAILABLE của Gateway: báo hệ thống đang bận, giữ nội dung nhập, không tự gửi lại; bấm lại gửi được", async () => {
    setup({ reserve: (_r, nth) => (nth === 1 ? failure(503, "SERVICE_UNAVAILABLE") : created) })
    const u = user()
    await fill()
    await u.click(submit())
    expect(await within(summary()).findByText("Hệ thống đang bận. Thử lại sau vài giây.")).toBeTruthy()
    await advance(20_000)
    expect(posts()).toHaveLength(1)
    expect(name().value).toBe(" Trần Minh Khang ")
    expect((screen.getByLabelText("Số điện thoại") as HTMLInputElement).value).toBe("0901 234 567")
    expect((screen.getByLabelText("Địa chỉ (số nhà, đường)") as HTMLInputElement).value).toBe("12 Lê Lợi")
    expect((screen.getByLabelText("Phường / Xã") as HTMLInputElement).value).toBe("Bến Nghé")
    expect((screen.getByLabelText("Tỉnh / Thành phố") as HTMLInputElement).value).toBe("TP. Hồ Chí Minh")
    await u.click(submit())
    expect((await screen.findByTestId("path")).textContent).toBe(`/flash-sale/giu-suat/${ID}`)
    expect(posts()).toHaveLength(2)
  })
})
