import { describe, expect, it } from "vitest"
import { addDishPath, editDishPath, merchantDishesPath, parseDishesPage } from "@/features/merchant-dishes/merchantDishesParams"

describe("địa chỉ trang món ăn", () => {
  it.each([
    ["", 1],
    ["?trang=2", 2],
    ["?trang=0", 1],
    ["?trang=-1", 1],
    ["?trang=abc", 1],
    ["?trang=1234567890", 1],
  ])("%s → trang %i", (search, page) => {
    expect(parseDishesPage(new URLSearchParams(search))).toBe(page)
  })

  it("trang 1 không ghi tham số; trang sửa nhớ trang đã rời", () => {
    expect(merchantDishesPath()).toBe("/nha-hang/mon-an")
    expect(merchantDishesPath(3)).toBe("/nha-hang/mon-an?trang=3")
    expect(addDishPath()).toBe("/nha-hang/mon-an/them")
    expect(editDishPath(31)).toBe("/nha-hang/mon-an/31/sua")
    expect(editDishPath(31, 3)).toBe("/nha-hang/mon-an/31/sua?trang=3")
  })
})
