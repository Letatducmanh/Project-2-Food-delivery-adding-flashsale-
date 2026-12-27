import { act, render, screen } from "@testing-library/react"
import { Profiler } from "react"
import { beforeEach, describe, expect, it, vi } from "vitest"
import { FlashCountdown } from "@/features/flash-sale/components/FlashCountdown"

const text = () => screen.getByRole("timer").textContent

describe("FlashCountdown (giờ máy chủ, không tin giờ máy khách)", () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  it("dữ liệu đệm đã cũ 3 phút: đồng hồ trừ đủ 3 phút", () => {
    const clock = { serverTime: "2026-12-27T05:00:00Z", receivedAt: performance.now() }
    act(() => void vi.advanceTimersByTime(180_000))
    render(<FlashCountdown expiresAt="2026-12-27T05:10:00Z" clock={clock} />)
    expect(text()).toBe("07:00")
  })

  it("cha render lại nhiều lần (đối tượng clock mới, cùng giá trị): không lặp vô hạn, đồng hồ vẫn chạy đúng", () => {
    const receivedAt = performance.now()
    let commits = 0
    const view = () => (
      <Profiler id="dong-ho" onRender={() => (commits += 1)}>
        <FlashCountdown expiresAt="2026-12-27T05:10:00Z" clock={{ serverTime: "2026-12-27T05:00:00Z", receivedAt }} />
      </Profiler>
    )
    const { rerender } = render(view())
    for (let i = 0; i < 20; i += 1) {
      act(() => void vi.advanceTimersByTime(1_000))
      rerender(view())
    }
    expect(text()).toBe("09:40")
    expect(commits).toBeLessThan(200)
  })

  it("hạn tới muộn hơn giờ máy chủ 2 phút: vẫn tính từ giờ máy chủ hiện tại", () => {
    const clock = { serverTime: "2026-12-27T05:00:00Z", receivedAt: performance.now() }
    const { rerender } = render(<FlashCountdown clock={clock} />)
    expect(screen.getByRole("timer").getAttribute("data-status")).toBe("syncing")
    act(() => void vi.advanceTimersByTime(120_000))
    rerender(<FlashCountdown expiresAt="2026-12-27T05:05:00Z" clock={clock} />)
    expect(text()).toBe("03:00")
  })

  it("chưa có phiên nào tải được: trạng thái chờ hoặc lỗi đồng bộ, không dùng giờ máy khách", () => {
    const { rerender } = render(<FlashCountdown expiresAt="2099-01-01T00:00:00Z" />)
    expect(screen.getByRole("timer").getAttribute("data-status")).toBe("syncing")
    rerender(<FlashCountdown expiresAt="2099-01-01T00:00:00Z" syncError />)
    expect(screen.getByRole("timer").getAttribute("data-status")).toBe("syncError")
  })
})
