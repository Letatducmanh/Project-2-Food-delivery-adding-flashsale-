import { describe, expect, it } from "vitest"
import { parseItemId, parseReservationId } from "@/features/flash-sale/routeParams"

const ID = "3f2b8c1e-5d9a-4c71-b0a4-2f6d8e9a1c33"

describe("tham số trên đường dẫn", () => {
  it("mã món là số nguyên dương an toàn", () => {
    expect(parseItemId("31")).toBe(31)
    for (const raw of [undefined, "", "0", "-1", "01", "1.5", "1e3", "abc", "31 ", "9999999999999999", "99999999999999999999"]) {
      expect(parseItemId(raw)).toBeNull()
    }
  })

  it("mã lượt giữ là UUID dạng chuẩn", () => {
    expect(parseReservationId(ID)).toBe(ID)
    expect(parseReservationId(ID.toUpperCase())).toBe(ID)
    for (const raw of [undefined, "", "1", ID.replaceAll("-", ""), `${ID}0`, `{${ID}}`, ID.replace("3", "g")]) {
      expect(parseReservationId(raw)).toBeNull()
    }
  })
})
