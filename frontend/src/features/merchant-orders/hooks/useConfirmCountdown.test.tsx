import { act, renderHook } from "@testing-library/react"
import { beforeEach, describe, expect, it, vi } from "vitest"
import { useConfirmCountdown } from "@/features/merchant-orders/hooks/useConfirmCountdown"

beforeEach(() => {
  vi.useFakeTimers()
})

const pass = (ms: number) => act(() => vi.advanceTimersByTime(ms))

describe("useConfirmCountdown", () => {
  it("gắn muộn 60 giây sau khi nhận dữ liệu: vẫn ra số đúng", () => {
    const receivedAt = performance.now()
    pass(60_000)
    const { result } = renderHook(() => useConfirmCountdown(300, receivedAt))
    expect(result.current).toEqual({ seconds: 240, urgent: false, expired: false })
  })

  it("chạy tiếp, qua mốc 2 phút thì gấp, về 0 thì quá hạn", () => {
    const receivedAt = performance.now()
    const { result } = renderHook(() => useConfirmCountdown(122, receivedAt))
    expect(result.current.urgent).toBe(false)
    pass(2_000)
    expect(result.current).toEqual({ seconds: 120, urgent: true, expired: false })
    pass(120_000)
    expect(result.current).toEqual({ seconds: 0, urgent: true, expired: true })
  })

  it("render lại nhiều lần không lặp vô hạn và không làm lệch đồng hồ", () => {
    const receivedAt = performance.now()
    let renders = 0
    const { result, rerender } = renderHook(() => {
      renders += 1
      return useConfirmCountdown(300, receivedAt)
    })
    for (let i = 0; i < 30; i++) {
      pass(100)
      rerender()
    }
    expect(result.current.seconds).toBe(297)
    expect(renders).toBeLessThan(60) // 30 lần render lại và khoảng 12 nhịp 250 ms
  })

  it("dữ liệu mới của máy chủ neo lại đồng hồ", () => {
    const { result, rerender } = renderHook(({ seconds, at }) => useConfirmCountdown(seconds, at), {
      initialProps: { seconds: 300, at: performance.now() },
    })
    pass(5_000)
    rerender({ seconds: 290, at: performance.now() })
    expect(result.current.seconds).toBe(290)
  })
})
