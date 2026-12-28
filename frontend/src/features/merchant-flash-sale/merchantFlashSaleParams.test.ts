import { describe, expect, it } from "vitest"
import { merchantFlashSalePath, parseRegistrationsPage, registerDishPath } from "@/features/merchant-flash-sale/merchantFlashSaleParams"

describe("địa chỉ trang Flash Sale của quán", () => {
  it.each([
    ["", 1],
    ["trang=2", 2],
    ["trang=0", 1],
    ["trang=-1", 1],
    ["trang=abc", 1],
    ["trang=1.5", 1],
  ])("?%s là trang %i", (query, page) => {
    expect(parseRegistrationsPage(new URLSearchParams(query))).toBe(page)
  })

  it("bỏ trang 1 khỏi địa chỉ", () => {
    expect(merchantFlashSalePath()).toBe("/nha-hang/flash-sale")
    expect(merchantFlashSalePath(1)).toBe("/nha-hang/flash-sale")
    expect(merchantFlashSalePath(3)).toBe("/nha-hang/flash-sale?trang=3")
    expect(registerDishPath(7)).toBe("/nha-hang/flash-sale/dang-ky/7")
  })
})
