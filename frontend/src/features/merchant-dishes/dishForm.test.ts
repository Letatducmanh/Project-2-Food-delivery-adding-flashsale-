import { describe, expect, it } from "vitest"
import {
  descriptionLength,
  dishFormSchema,
  dishFormValues,
  dishPriceError,
  EMPTY_DISH_FORM,
  hasDishChanges,
  toCreateBody,
  toEditBody,
  type DishFormValues,
} from "@/features/merchant-dishes/dishForm"
import { dish } from "@/features/merchant-flash-sale/testData"

const image = new File(["x"], "a.jpg", { type: "image/jpeg" })
const values = (overrides: Partial<DishFormValues> = {}): DishFormValues => ({ ...EMPTY_DISH_FORM, name: "Phở gà", price: "45.000", image, ...overrides })

function errorsOf(mode: "create" | "edit", input: DishFormValues): Record<string, string> {
  const result = dishFormSchema(mode).safeParse(input)
  return Object.fromEntries((result.error?.issues ?? []).map((issue) => [issue.path.join("."), issue.message]))
}

describe("descriptionLength: đếm như máy chủ", () => {
  it.each([
    ["", 0],
    ["  phở  ", 3],
    ["\n\n", 0],
    ["a\nb", 4],
    ["a\r\nb", 4],
    ["a\rb", 4],
    ["🍜🍜", 2],
  ])("%j → %i", (text, length) => {
    expect(descriptionLength(text)).toBe(length)
  })
})

describe("dishPriceError", () => {
  it.each([
    ["", "Nhập giá món"],
    ["39.5", "Nhập số nguyên, ví dụ 39.000"],
    ["0", "Giá món phải từ 1₫ đến 10.000.000₫"],
    ["1", undefined],
    ["10.000.000", undefined],
    ["10000001", "Giá món phải từ 1₫ đến 10.000.000₫"],
    ["1234567890", "Giá món phải từ 1₫ đến 10.000.000₫"],
  ])("%j → %s", (raw, message) => {
    expect(dishPriceError(raw)).toBe(message)
  })
})

describe("dishFormSchema", () => {
  it("biểu mẫu trống khi thêm: tên, giá, ảnh đều báo; mô tả và danh mục không bắt buộc", () => {
    expect(errorsOf("create", EMPTY_DISH_FORM)).toEqual({ image: "Chọn ảnh món", name: "Nhập tên món", price: "Nhập giá món" })
  })

  it("sửa món: không đòi ảnh và giá", () => {
    expect(errorsOf("edit", { ...EMPTY_DISH_FORM, name: "Phở gà" })).toEqual({})
  })

  it("tên đếm theo điểm mã sau khi bỏ khoảng trắng hai đầu", () => {
    expect(errorsOf("create", values({ name: ` ${"🍜".repeat(150)} ` }))).toEqual({})
    expect(errorsOf("create", values({ name: "a".repeat(151) }))).toEqual({ name: "Tên món tối đa 150 ký tự" })
    expect(errorsOf("create", values({ name: "   " }))).toEqual({ name: "Nhập tên món" })
  })

  it("mô tả: xuống dòng tính hai ký tự", () => {
    expect(errorsOf("create", values({ description: `${"a".repeat(997)}\nb` }))).toEqual({})
    expect(errorsOf("create", values({ description: `${"a".repeat(998)}\nb` }))).toEqual({ description: "Mô tả tối đa 1000 ký tự" })
  })
})

describe("hasDishChanges", () => {
  const loaded = dish(1, { name: "Phở gà", description: "Dòng một\r\nDòng hai" })
  const same = dishFormValues(loaded)

  it("mô tả nạp vào ô dùng \\n; chưa sửa gì thì không có thay đổi", () => {
    expect(same.description).toBe("Dòng một\nDòng hai")
    expect(hasDishChanges(same, loaded)).toBe(false)
  })

  it("thêm khoảng trắng hai đầu không phải thay đổi; món không mô tả và ô trống là như nhau", () => {
    expect(hasDishChanges({ ...same, name: " Phở gà ", description: "Dòng một\nDòng hai\n" }, loaded)).toBe(false)
    expect(hasDishChanges({ ...same, description: "  " }, dish(1, { name: "Phở gà", description: null }))).toBe(false)
  })

  it.each([
    ["tên", { name: "Phở bò" }],
    ["mô tả", { description: "Dòng một" }],
    ["xóa mô tả", { description: "" }],
    ["ảnh", { image }],
  ])("đổi %s", (_name, change) => {
    expect(hasDishChanges({ ...same, ...change }, loaded)).toBe(true)
  })
})

describe("thân yêu cầu", () => {
  it("thêm món: bỏ khoảng trắng, giá là số, danh mục trống là null", () => {
    expect(toCreateBody(values({ name: " Phở gà ", description: " Thơm " }))).toEqual({ name: "Phở gà", description: "Thơm", price: 45000, categoryId: null, image })
    expect(toCreateBody(values({ categoryId: "3" })).categoryId).toBe(3)
  })

  it("sửa món: version của bản đã nạp, ảnh null khi không đổi", () => {
    expect(toEditBody(values({ image: null }), 7)).toEqual({ version: 7, name: "Phở gà", description: "", image: null })
    expect(toEditBody(values(), 7).image).toBe(image)
  })
})
