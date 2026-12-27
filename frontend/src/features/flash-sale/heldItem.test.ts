import { describe, expect, it } from "vitest"
import { readHeldItem } from "@/features/flash-sale/heldItem"

const held = { itemId: 31, dishName: "Cơm niêu", restaurantName: "Hương Sen", imageUrl: null, quantity: 2, unitPrice: 45000 }

describe("readHeldItem", () => {
  it("đúng hình dạng thì đọc được, khóa lạ bị bỏ", () => {
    expect(readHeldItem(held)).toEqual(held)
    expect(readHeldItem({ ...held, recipientPhone: "x" })).toEqual(held)
  })

  it("không có hoặc sai hình dạng thì không có khối món", () => {
    for (const state of [null, undefined, "x", {}, { ...held, quantity: 0 }, { ...held, unitPrice: "45000" }, { from: "/" }]) {
      expect(readHeldItem(state)).toBeUndefined()
    }
  })
})
