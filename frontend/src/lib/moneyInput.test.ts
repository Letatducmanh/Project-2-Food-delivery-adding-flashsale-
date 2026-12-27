import { describe, expect, it } from "vitest"
import { formatMoneyInput, parseMoneyInput } from "@/lib/moneyInput"

describe("parseMoneyInput", () => {
  it.each([
    ["39000", 39000],
    ["39.000", 39000],
    ["  39.000 ", 39000],
    ["1.234.567", 1234567],
    ["999.999.999", 999999999],
    ["999999999", 999999999],
    ["0", 0],
    ["007", 7],
  ])("'%s' là %i đồng", (raw, amount) => {
    expect(parseMoneyInput(raw)).toEqual({ ok: true, amount })
  })

  it.each(["39.5", "3.90", "39,5", "-1", "39k", "39.0000", "3900.000", ".000", "39.", "39 000", "0.039", "1e5", "39.000₫"])(
    "'%s' sai dạng, không đoán thành số khác",
    (raw) => {
      expect(parseMoneyInput(raw)).toEqual({ ok: false, reason: "format" })
    }
  )

  it.each(["", "   "])("'%s' là để trống", (raw) => {
    expect(parseMoneyInput(raw)).toEqual({ ok: false, reason: "empty" })
  })

  it.each(["1000000000", "1.000.000.000", "99999999999999999999"])("'%s' quá 9 chữ số", (raw) => {
    expect(parseMoneyInput(raw)).toEqual({ ok: false, reason: "too-long" })
  })
})

describe("formatMoneyInput", () => {
  it.each([
    ["39000", "39.000"],
    [" 39.000 ", "39.000"],
    ["1234567", "1.234.567"],
    ["500", "500"],
  ])("'%s' thành '%s'", (raw, expected) => {
    expect(formatMoneyInput(raw)).toBe(expected)
  })

  it.each(["39.5", "39k", "", "1000000000"])("'%s' chưa hợp lệ thì giữ nguyên để người dùng sửa", (raw) => {
    expect(formatMoneyInput(raw)).toBe(raw)
  })
})
