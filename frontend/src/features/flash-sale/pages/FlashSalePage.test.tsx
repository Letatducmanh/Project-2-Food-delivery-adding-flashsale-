import { QueryClient, QueryClientProvider } from "@tanstack/react-query"
import { act, render, screen, waitFor, within } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { MemoryRouter } from "react-router"
import { afterEach, describe, expect, it, vi } from "vitest"
import type { FlashSaleSession } from "@/features/flash-sale/api/types"
import { FlashSalePage } from "@/features/flash-sale/pages/FlashSalePage"
import { active, item, response, scheduled } from "@/features/flash-sale/testData"
import { http } from "@/lib/http"
import { createMockAdapter, type MockAdapter, type Reply } from "@/test/mockAdapter"

const URL = "/api/flashsale-service/sessions"
const originalAdapter = http.defaults.adapter
let mock: MockAdapter

const ok = (sessions: FlashSaleSession[], serverTime?: string): Reply => ({ status: 200, data: response(sessions, serverTime) })

function setup(respond: Reply | ((nth: number) => Reply)) {
  mock = createMockAdapter([
    { method: "GET", url: URL, respond: typeof respond === "function" ? (_r, nth) => respond(nth) : respond },
  ])
  http.defaults.adapter = mock.adapter
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <FlashSalePage />
      </MemoryRouter>
    </QueryClientProvider>
  )
}

afterEach(() => {
  http.defaults.adapter = originalAdapter
})

describe("/flash-sale", () => {
  it("phiên đang mở: khung giờ, huy hiệu, đồng hồ, món còn suất có liên kết mua", async () => {
    setup(ok([active()]))
    const block = await screen.findByRole("region", { name: "Flash Sale đợt 1" })
    expect(within(block).getByText("Đang diễn ra")).toBeTruthy()
    expect(within(block).getByText("12:00 – 13:00, 27/12/2026")).toBeTruthy()
    expect(within(block).getByRole("timer").textContent).toBe("Kết thúc sau24:35")
    expect(within(block).getByText("Cơm Niêu Hương Sen")).toBeTruthy()
    expect(block.textContent).toContain("Còn 87 suất")
    expect(block.textContent).toContain("Tối đa 2 suất")
    expect(within(block).getByText("-30%", { exact: false })).toBeTruthy()
    expect(within(block).getByRole("link", { name: /^Mua ngay/ }).getAttribute("href")).toBe("/flash-sale/mua/31")
    expect(screen.getByText("Mỗi món chỉ mua được một lần trong phiên. Thanh toán qua VNPay.")).toBeTruthy()
  })

  it("phần trăm giảm là số của máy chủ, không tự tính", async () => {
    setup(ok([active({ items: [item({ salePrice: 8000, originalPrice: 10000, discountPercent: 20 })] })]))
    const block = await screen.findByRole("region", { name: "Flash Sale đợt 1" })
    expect(block.textContent).toContain("-20%")
  })

  it("món hết suất: không mua được, nhãn Hết suất; còn 5 suất dùng màu cảnh báo, 6 suất thì không", async () => {
    setup(
      ok([
        active({
          items: [
            item({ itemId: 1, dishName: "Bánh mì thịt nướng", remaining: 0 }),
            item({ itemId: 2, remaining: 5 }),
            item({ itemId: 3, remaining: 6 }),
          ],
        }),
      ])
    )
    const block = await screen.findByRole("region", { name: "Flash Sale đợt 1" })
    const button = within(block).getByRole("button", { name: /Hết suất/ }) as HTMLButtonElement
    expect(button.disabled).toBe(true)
    const hrefs = within(block).getAllByRole("link", { name: /^Mua ngay/ }).map((a) => a.getAttribute("href"))
    expect(hrefs).toEqual(["/flash-sale/mua/2", "/flash-sale/mua/3"])
    expect(within(block).getByText("Còn 5 suất").className).toContain("text-tone-warning-foreground")
    expect(within(block).getByText("Còn 6 suất").className).not.toContain("text-tone-warning-foreground")
  })

  it("phiên sắp mở: đồng hồ Mở sau, có tên quán, không nút mua, không số suất", async () => {
    setup(ok([scheduled()]))
    const block = await screen.findByRole("region", { name: "Flash Sale đợt 2" })
    expect(within(block).getByText("Sắp diễn ra")).toBeTruthy()
    expect(within(block).getByRole("timer").textContent).toBe("Mở sau05:24:35")
    expect(within(block).getByText("Phở Bát Đá Ông Tư")).toBeTruthy()
    expect(within(block).queryByRole("link")).toBeNull()
    expect(within(block).queryByRole("button")).toBeNull()
    expect(block.textContent).not.toContain("suất")
  })

  it("phiên còn đúng 24 giờ trở lên: ghi giờ mở thay cho đồng hồ", async () => {
    setup(ok([scheduled({ startAt: "2026-12-28T11:00:00Z", endAt: "2026-12-28T12:00:00Z" })], "2026-12-27T11:00:00Z"))
    const block = await screen.findByRole("region", { name: "Flash Sale đợt 2" })
    expect(within(block).getByText("Mở lúc 18:00, 28/12/2026")).toBeTruthy()
    expect(within(block).queryByRole("timer")).toBeNull()
  })

  it("đã tới giờ mà máy chủ chưa đổi trạng thái: Đang mở phiên…; Phiên đang kết thúc và khóa mua", async () => {
    setup(ok([active(), scheduled({ startAt: "2026-12-27T06:00:00Z", endAt: "2026-12-27T07:00:00Z" })], "2026-12-27T06:00:02Z"))
    const ending = await screen.findByRole("region", { name: "Flash Sale đợt 1" })
    expect(within(ending).getByRole("timer").textContent).toBe("Phiên đang kết thúc")
    expect(within(ending).queryByRole("link", { name: /^Mua ngay/ })).toBeNull()
    expect((within(ending).getByRole("button", { name: /^Mua ngay/ }) as HTMLButtonElement).disabled).toBe(true)
    const opening = screen.getByRole("region", { name: "Flash Sale đợt 2" })
    expect(within(opening).getByRole("timer").textContent).toBe("Đang mở phiên…")
  })

  it("itemsAvailable false: nói chưa tải được món, không nói phiên không có món", async () => {
    setup(ok([active({ itemsAvailable: false, items: [] })]))
    expect(await screen.findByText("Chưa tải được món của phiên này. Trang sẽ tự thử lại.")).toBeTruthy()
    expect(screen.queryByText("Phiên này chưa có món nào.")).toBeNull()
  })

  it("phiên mở nhưng không có món", async () => {
    setup(ok([active({ items: [] })]))
    expect(await screen.findByText("Phiên này chưa có món nào.")).toBeTruthy()
  })

  it("không có phiên nào", async () => {
    setup(ok([]))
    expect(await screen.findByText("Chưa có phiên Flash Sale nào")).toBeTruthy()
  })

  it("lỗi tải: Thử lại rồi hiện phiên", async () => {
    setup((nth) => (nth === 1 ? { status: 500, data: { code: "INTERNAL_ERROR", message: "x" } } : ok([active()])))
    await userEvent.click(await screen.findByRole("button", { name: "Thử lại" }))
    expect(await screen.findByRole("region", { name: "Flash Sale đợt 1" })).toBeTruthy()
  })

  it("hỏi lại mỗi 5 giây; lần hỏi lại lỗi thì giữ dữ liệu cũ", async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    setup((nth) => (nth === 1 ? ok([active()]) : { networkError: true }))
    await screen.findByRole("region", { name: "Flash Sale đợt 1" })
    expect(mock.count("GET", URL)).toBe(1)
    await act(async () => void (await vi.advanceTimersByTimeAsync(5_100)))
    await waitFor(() => expect(mock.count("GET", URL)).toBe(2))
    expect(screen.getByRole("region", { name: "Flash Sale đợt 1" })).toBeTruthy()
    expect(screen.queryByRole("button", { name: "Thử lại" })).toBeNull()
  })
})
