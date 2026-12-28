import { afterEach, describe, expect, it, vi } from "vitest"
import { toVietnamInput, toVietnamIso } from "@/features/admin-flash-sale/vietnamTime"

afterEach(() => vi.unstubAllEnvs())

// Máy của quản trị viên có thể đặt múi giờ khác; kết quả không được đổi theo.
describe.each([
  ["Asia/Ho_Chi_Minh", -420],
  ["UTC", 0],
  ["America/Los_Angeles", 480],
  ["Pacific/Kiritimati", -840],
])("máy đặt múi giờ %s", (zone, offset) => {
  it("múi giờ giả có tác dụng", () => {
    vi.stubEnv("TZ", zone)
    expect(new Date("2026-12-29T12:00:00Z").getTimezoneOffset()).toBe(offset)
  })

  it.each([
    ["2026-12-29T19:00", "2026-12-29T19:00:00+07:00", "2026-12-29T12:00:00Z"],
    // Qua nửa đêm: giờ Việt Nam đã sang ngày mới, giờ UTC thì chưa.
    ["2026-12-30T00:30", "2026-12-30T00:30:00+07:00", "2026-12-29T17:30:00Z"],
    ["2027-01-01T06:59", "2027-01-01T06:59:00+07:00", "2026-12-31T23:59:00Z"],
  ])("%s ⇄ %s", (input, sent, utc) => {
    vi.stubEnv("TZ", zone)
    expect(toVietnamIso(input)).toBe(sent)
    expect(new Date(sent).getTime()).toBe(new Date(utc).getTime())
    expect(toVietnamInput(utc)).toBe(input)
  })
})

it("ô có giây thì giữ giây", () => {
  expect(toVietnamIso("2026-12-29T19:00:30")).toBe("2026-12-29T19:00:30+07:00")
})

it.each(["", "2026-12-29", "2026-13-29T19:00", "2026-12-29T25:00", "2026-02-30T10:00", "12026-12-29T19:00", "29/12/2026 19:00"])("%j chưa phải giờ dùng được", (input) => {
  expect(toVietnamIso(input)).toBeNull()
})

it("giờ máy chủ hỏng thì ô để trống", () => {
  expect(toVietnamInput("không phải giờ")).toBe("")
})
