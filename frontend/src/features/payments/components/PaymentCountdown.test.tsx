import { act, render, screen } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest"
import { PaymentCountdown } from "@/features/payments/components/PaymentCountdown"

// T048 (D174, FR-534): đếm ngược hạn thanh toán, chỉ từ `paymentRemainingSeconds` của server.

async function advance(ms: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms)
  })
}

const text = () => document.body.textContent ?? ""

beforeEach(() => {
  vi.useFakeTimers()
})

afterEach(() => {
  vi.restoreAllMocks()
  vi.useRealTimers()
})

describe("PaymentCountdown", () => {
  it("inline: 'Còn mm:ss để thanh toán' và đếm giảm", async () => {
    render(<PaymentCountdown remainingSeconds={480} variant="inline" />)
    expect(text()).toContain("Còn 08:00 để thanh toán")
    await advance(5000)
    expect(text()).toContain("Còn 07:55 để thanh toán")
  })

  it("block: số lớn mm:ss kèm 'Hết thời gian này đơn sẽ tự động hủy', không nêu số phút cố định", async () => {
    render(<PaymentCountdown remainingSeconds={125} variant="block" />)
    expect(screen.getByText("02:05")).toBeTruthy()
    expect(screen.getByText("Hết thời gian này đơn sẽ tự động hủy")).toBeTruthy()
    await advance(3000)
    expect(screen.getByText("02:02")).toBeTruthy()
    expect(text()).not.toMatch(/\b10 phút\b/)
  })

  it("neo lại khi paymentRemainingSeconds đổi (lần làm mới mới của server)", async () => {
    const { rerender } = render(<PaymentCountdown remainingSeconds={480} variant="inline" />)
    await advance(10_000)
    expect(text()).toContain("Còn 07:50")
    rerender(<PaymentCountdown remainingSeconds={300} variant="inline" />)
    expect(text()).toContain("Còn 05:00")
    await advance(2000)
    expect(text()).toContain("Còn 04:58")
  })

  it("về 0 thì hiện 'Đã quá hạn thanh toán. Đơn sắp tự hủy.' ở cả hai biến thể", async () => {
    render(<PaymentCountdown remainingSeconds={2} variant="inline" />)
    await advance(2500)
    expect(text()).toContain("Đã quá hạn thanh toán. Đơn sắp tự hủy.")
    expect(text()).not.toContain("để thanh toán")
  })

  it("0 giây từ server: quá hạn ngay (block)", () => {
    render(<PaymentCountdown remainingSeconds={0} variant="block" />)
    expect(screen.getByText("Đã quá hạn thanh toán. Đơn sắp tự hủy.")).toBeTruthy()
    expect(screen.queryByText("Hết thời gian này đơn sẽ tự động hủy")).toBeNull()
  })

  it("không dùng giờ máy khách: Date.now đổi mạnh không làm lệch", async () => {
    render(<PaymentCountdown remainingSeconds={480} variant="inline" />)
    vi.spyOn(Date, "now").mockReturnValue(4_000_000_000_000)
    await advance(5000)
    expect(text()).toContain("Còn 07:55")
  })

  it("onExpire: gọi đúng một lần khi về 0 (cả khi nhận 0 từ server)", async () => {
    const onExpire = vi.fn()
    render(<PaymentCountdown remainingSeconds={2} variant="inline" onExpire={onExpire} />)
    await advance(1000)
    expect(onExpire).not.toHaveBeenCalled()
    await advance(1500)
    expect(onExpire).toHaveBeenCalledTimes(1)
    await advance(3000)
    expect(onExpire).toHaveBeenCalledTimes(1)
    const fromServer = vi.fn()
    render(<PaymentCountdown remainingSeconds={0} variant="block" onExpire={fromServer} />)
    expect(fromServer).toHaveBeenCalledTimes(1)
  })
})
