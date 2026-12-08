import { afterEach, describe, expect, it, vi } from "vitest"
import { anchorFromRemaining } from "@/features/orders/confirmCountdown"

const EPOCH = "1970-01-01T00:00:00.000Z"

afterEach(() => {
  vi.restoreAllMocks()
})

describe("anchorFromRemaining (D109, FR-032)", () => {
  it("mốc gốc 1970-01-01T00:00:00.000Z, hiệu đúng seconds × 1000 ms", () => {
    const anchor = anchorFromRemaining(412)
    expect(anchor.serverNow).toBe(EPOCH)
    expect(Date.parse(anchor.expiresAt) - Date.parse(anchor.serverNow)).toBe(412_000)
  })

  it("0 và null → đã hết hạn (hiệu ≤ 0)", () => {
    for (const value of [0, null]) {
      const anchor = anchorFromRemaining(value)
      expect(Date.parse(anchor.expiresAt) - Date.parse(anchor.serverNow)).toBeLessThanOrEqual(0)
    }
  })

  it("số âm coi như hết hạn", () => {
    const anchor = anchorFromRemaining(-5)
    expect(Date.parse(anchor.expiresAt) - Date.parse(anchor.serverNow)).toBeLessThanOrEqual(0)
  })

  it("không đọc đồng hồ máy khách", () => {
    const spy = vi.spyOn(Date, "now")
    anchorFromRemaining(60)
    expect(spy).not.toHaveBeenCalled()
  })
})
