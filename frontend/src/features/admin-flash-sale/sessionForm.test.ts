import { describe, expect, it } from "vitest"
import {
  hasSessionChanges,
  nameLength,
  sessionFormSchema,
  sessionFormValues,
  sessionPreview,
  toSessionDraft,
  type SessionFormValues,
} from "@/features/admin-flash-sale/sessionForm"
import { adminSession } from "@/test/adminData"

const FULL: SessionFormValues = { name: "Flash Sale tối 19h", startAt: "2026-12-29T19:00", endAt: "2026-12-29T20:00" }

function errors(values: SessionFormValues) {
  const result = sessionFormSchema.safeParse(values)
  return result.success ? {} : Object.fromEntries(result.error.issues.map((issue) => [issue.path[0], issue.message]))
}

describe("kiểm tại chỗ", () => {
  it("đủ và đúng", () => {
    expect(errors(FULL)).toEqual({})
  })

  it("để trống cả ba", () => {
    expect(errors({ name: "  ", startAt: "", endAt: "" })).toEqual({
      name: "Nhập tên phiên",
      startAt: "Nhập giờ bắt đầu",
      endAt: "Nhập giờ kết thúc",
    })
  })

  it("tên đếm theo ký tự, sau khi bỏ khoảng trắng hai đầu", () => {
    expect(errors({ ...FULL, name: ` ${"🍜".repeat(100)} ` })).toEqual({})
    expect(errors({ ...FULL, name: "a".repeat(101) })).toEqual({ name: "Tên phiên tối đa 100 ký tự" })
    expect(nameLength("  🍜🍜 ")).toBe(2)
  })

  it.each(["2026-12-29T19:00", "2026-12-29T18:59", "2026-12-28T23:00"])("kết thúc %s không sau bắt đầu", (endAt) => {
    expect(errors({ ...FULL, endAt })).toEqual({ endAt: "Giờ kết thúc phải sau giờ bắt đầu" })
  })

  it("không tự kiểm 'phải ở tương lai': việc của máy chủ", () => {
    expect(errors({ ...FULL, startAt: "2000-01-01T00:00", endAt: "2000-01-01T01:00" })).toEqual({})
  })
})

describe("dòng đọc lại khung giờ", () => {
  it.each([
    [FULL, "19:00 – 20:00, 29/12/2026"],
    [{ ...FULL, startAt: "2026-12-29T23:30", endAt: "2026-12-30T00:30" }, "23:30, 29/12/2026 – 00:30, 30/12/2026"],
    [{ ...FULL, endAt: "" }, null],
    [{ ...FULL, startAt: "" }, null],
  ])("%j → %s", (values, expected) => {
    expect(sessionPreview(values)).toBe(expected)
  })
})

describe("sửa phiên", () => {
  const session = adminSession(7, { name: "Tối 18h", startAt: "2026-12-28T11:00:42Z", endAt: "2026-12-28T17:30:00Z" })

  it("nạp theo giờ Việt Nam", () => {
    expect(sessionFormValues(session)).toEqual({ name: "Tối 18h", startAt: "2026-12-28T18:00", endAt: "2026-12-29T00:30" })
  })

  it("chưa đổi gì", () => {
    const values = sessionFormValues(session)
    expect(hasSessionChanges(values, session)).toBe(false)
    expect(hasSessionChanges({ ...values, name: " Tối 18h " }, session)).toBe(false)
    expect(hasSessionChanges({ ...values, name: "Tối 19h" }, session)).toBe(true)
    expect(hasSessionChanges({ ...values, startAt: "2026-12-28T18:01" }, session)).toBe(true)
    expect(hasSessionChanges({ ...values, endAt: "2026-12-29T00:31" }, session)).toBe(true)
  })

  it("giờ không đổi thì gửi lại đúng giờ của máy chủ, kể cả phần giây ô không hiện", () => {
    const values = { ...sessionFormValues(session), name: " Tên mới ", endAt: "2026-12-29T01:00" }
    expect(toSessionDraft(values, session)).toEqual({ name: "Tên mới", startAt: "2026-12-28T11:00:42Z", endAt: "2026-12-29T01:00:00+07:00" })
  })

  it("tạo mới thì gửi giờ kèm +07:00", () => {
    expect(toSessionDraft(FULL, null)).toEqual({
      name: "Flash Sale tối 19h",
      startAt: "2026-12-29T19:00:00+07:00",
      endAt: "2026-12-29T20:00:00+07:00",
    })
  })
})
