import { describe, expect, it } from "vitest"
import { formatDateTime, formatInteger, formatTime } from "@/lib/format"

describe("formatTime (FR-006)", () => {
  it("giờ UTC đổi sang giờ Việt Nam (UTC+7), dạng HH:mm 24 giờ", () => {
    expect(formatTime("2026-12-08T05:15:00Z")).toBe("12:15")
    expect(formatTime("2026-12-08T16:05:00Z")).toBe("23:05")
  })

  it("qua nửa đêm giờ Việt Nam thì về 00:xx", () => {
    expect(formatTime("2026-12-08T17:00:00Z")).toBe("00:00")
  })

  it("cùng múi giờ với formatDateTime", () => {
    const iso = "2026-12-08T03:42:10Z"
    expect(formatDateTime(iso).endsWith(formatTime(iso))).toBe(true)
  })

  it("chuỗi sai → chuỗi rỗng", () => {
    expect(formatTime("không phải ngày")).toBe("")
  })
})

describe("formatInteger", () => {
  it("ngăn nhóm ba chữ số bằng dấu chấm, không có đơn vị", () => {
    expect([0, 100, 39000, 1234567].map(formatInteger)).toEqual(["0", "100", "39.000", "1.234.567"])
  })
})
