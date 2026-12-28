import { describe, expect, it } from "vitest"
import { categoryNameError, movedCategoryIds } from "@/features/merchant-menu-categories/categoryRules"

describe("movedCategoryIds", () => {
  it("đổi chỗ với danh mục liền kề, giữ đủ mã", () => {
    expect(movedCategoryIds([5, 3, 4], 3, "up")).toEqual([3, 5, 4])
    expect(movedCategoryIds([5, 3, 4], 3, "down")).toEqual([5, 4, 3])
  })

  it.each([
    ["đầu lên", 5, "up"],
    ["cuối xuống", 4, "down"],
    ["mã lạ", 9, "up"],
  ] as const)("%s: không đổi được", (_name, id, direction) => {
    expect(movedCategoryIds([5, 3, 4], id, direction)).toBeNull()
  })

  it("không sửa mảng đưa vào", () => {
    const ids = [5, 3, 4]
    movedCategoryIds(ids, 3, "up")
    expect(ids).toEqual([5, 3, 4])
  })
})

describe("categoryNameError", () => {
  it.each([
    ["", "Nhập tên danh mục"],
    ["   ", "Nhập tên danh mục"],
    ["Món chính", undefined],
    ["🍜".repeat(100), undefined],
    ["a".repeat(101), "Tên danh mục tối đa 100 ký tự"],
    // Chữ có dấu tách rời: máy chủ gộp (NFC) rồi mới đếm.
    ["e\u0301".repeat(100), undefined],
  ])("%j", (raw, message) => {
    expect(categoryNameError(raw)).toBe(message)
  })
})
