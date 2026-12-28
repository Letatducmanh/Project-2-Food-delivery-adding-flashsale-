import { describe, expect, it } from "vitest"
import { dishImageFileError } from "@/features/merchant-dishes/dishImageFile"

describe("dishImageFileError", () => {
  it.each([
    ["image/jpeg", 1, undefined],
    ["image/png", 5_242_880, undefined],
    ["image/png", 5_242_881, "Ảnh quá lớn. Chọn ảnh tối đa 5 MB."],
    ["image/jpeg", 0, "Tệp ảnh trống. Chọn ảnh khác."],
    ["image/webp", 100, "Chỉ nhận ảnh JPEG hoặc PNG."],
    ["application/pdf", 6_000_000, "Chỉ nhận ảnh JPEG hoặc PNG."],
    ["", 100, "Chỉ nhận ảnh JPEG hoặc PNG."],
  ])("%s, %i byte → %s", (type, size, message) => {
    expect(dishImageFileError({ type, size })).toBe(message)
  })
})
