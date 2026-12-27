import { describe, expect, it } from "vitest"
import { homeItems, openingAt, pickHomeSession, sessionWindow } from "@/features/flash-sale/sessionView"
import { active, item, scheduled } from "@/features/flash-sale/testData"

describe("pickHomeSession", () => {
  it("lấy phiên đang mở đầu tiên dù phiên sắp mở đứng trước", () => {
    expect(pickHomeSession([scheduled(), active({ sessionId: 7 }), active({ sessionId: 9 })])?.sessionId).toBe(7)
  })
  it("không có phiên đang mở thì lấy phiên sắp mở đầu tiên", () => {
    expect(pickHomeSession([scheduled({ sessionId: 8 }), scheduled({ sessionId: 9 })])?.sessionId).toBe(8)
  })
  it("không có phiên nào thì không có gì", () => {
    expect(pickHomeSession([])).toBeUndefined()
  })
})

describe("homeItems", () => {
  it("tối đa bốn món, còn suất đứng trước, trong mỗi nhóm giữ thứ tự máy chủ", () => {
    const items = [
      item({ itemId: 1, remaining: 0 }),
      item({ itemId: 2, remaining: 5 }),
      item({ itemId: 3, remaining: 0 }),
      item({ itemId: 4, remaining: 9 }),
      item({ itemId: 5, remaining: 1 }),
    ]
    expect(homeItems(items).map((i) => i.itemId)).toEqual([2, 4, 5, 1])
  })
  it("món phiên sắp mở (không có số suất) giữ nguyên thứ tự", () => {
    const items = [3, 1, 2].map((itemId) => item({ itemId, remaining: undefined }))
    expect(homeItems(items).map((i) => i.itemId)).toEqual([3, 1, 2])
  })
})

describe("khung giờ theo giờ Việt Nam", () => {
  it("cùng ngày: ghi ngày một lần", () => {
    expect(sessionWindow("2026-12-27T05:00:00Z", "2026-12-27T06:00:00Z")).toBe("12:00 – 13:00, 27/12/2026")
  })
  it("qua nửa đêm giờ Việt Nam (cùng ngày UTC): ghi đủ ngày hai đầu", () => {
    expect(sessionWindow("2026-12-27T16:30:00Z", "2026-12-27T17:30:00Z")).toBe("23:30, 27/12/2026 – 00:30, 28/12/2026")
  })
  it("giờ mở của phiên còn xa", () => {
    expect(openingAt("2026-12-28T11:00:00Z")).toBe("Mở lúc 18:00, 28/12/2026")
  })
})
