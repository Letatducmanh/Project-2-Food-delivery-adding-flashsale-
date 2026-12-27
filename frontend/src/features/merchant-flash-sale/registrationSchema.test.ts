import { describe, expect, it } from "vitest"
import {
  REGISTRATION_DEFAULTS,
  registrationSchema,
  toRegisterBody,
  type RegistrationValues,
} from "@/features/merchant-flash-sale/registrationSchema"

const PRICES = new Map([[901, 59000]])
const VALID: RegistrationValues = { dishId: 901, salePrice: "39.000", totalQuantity: "100", maxPerCustomer: "2" }

/** Lỗi theo ô của biểu mẫu với một vài giá trị đổi. */
function errors(change: Partial<RegistrationValues>): Record<string, string> {
  const result = registrationSchema((id) => PRICES.get(id)).safeParse({ ...VALID, ...change })
  if (result.success) return {}
  return Object.fromEntries(result.error.issues.map((issue) => [issue.path.join("."), issue.message]))
}

describe("registrationSchema", () => {
  it("giá trị hợp lệ và ở biên", () => {
    expect(errors({})).toEqual({})
    expect(errors({ salePrice: "1", totalQuantity: "1", maxPerCustomer: "1" })).toEqual({})
    expect(errors({ salePrice: "58.999", totalQuantity: "999999999", maxPerCustomer: "99" })).toEqual({})
    expect(errors({ totalQuantity: " 5 ", maxPerCustomer: "5" })).toEqual({})
    expect(errors({ totalQuantity: "1.000", maxPerCustomer: "99" })).toEqual({})
  })

  it("mở ra: giá và số suất trống, tối đa mỗi khách là 1; báo đủ ba ô còn thiếu", () => {
    expect(REGISTRATION_DEFAULTS).toEqual({ dishId: null, salePrice: "", totalQuantity: "", maxPerCustomer: "1" })
    expect(errors(REGISTRATION_DEFAULTS)).toEqual({
      dishId: "Chọn một món",
      salePrice: "Nhập giá sale",
      totalQuantity: "Nhập tổng số suất",
    })
  })

  it("món không còn chọn được: như chưa chọn", () => {
    expect(errors({ dishId: 902 })).toEqual({ dishId: "Chọn một món" })
  })

  it.each([
    ["39.5", "Nhập số nguyên, ví dụ 39.000"],
    ["39k", "Nhập số nguyên, ví dụ 39.000"],
    ["1000000000", "Giá sale tối đa 9 chữ số"],
    ["0", "Giá sale phải từ 1₫"],
    ["59.000", "Giá sale phải thấp hơn giá gốc 59.000₫"],
    ["60000", "Giá sale phải thấp hơn giá gốc 59.000₫"],
  ])("giá sale '%s'", (salePrice, message) => {
    expect(errors({ salePrice })).toEqual({ salePrice: message })
  })

  it.each(["0", "-1", "1.5", "10.00", "10a", "1000000000", "1.000.000.000"])("tổng số suất '%s'", (totalQuantity) => {
    expect(errors({ totalQuantity })).toEqual({ totalQuantity: "Nhập số nguyên từ 1, tối đa 9 chữ số" })
  })

  it.each([
    ["", "Nhập số suất tối đa mỗi khách"],
    ["0", "Nhập số nguyên từ 1 đến 99"],
    ["100", "Nhập số nguyên từ 1 đến 99"],
    ["2.0", "Nhập số nguyên từ 1 đến 99"],
  ])("tối đa mỗi khách '%s'", (maxPerCustomer, message) => {
    expect(errors({ maxPerCustomer })).toEqual({ maxPerCustomer: message })
  })

  it("tối đa mỗi khách vượt tổng số suất; tổng chưa hợp lệ thì chưa so", () => {
    expect(errors({ totalQuantity: "5", maxPerCustomer: "6" })).toEqual({ maxPerCustomer: "Không được vượt tổng số suất" })
    expect(errors({ totalQuantity: "1.5", maxPerCustomer: "6" })).toEqual({ totalQuantity: "Nhập số nguyên từ 1, tối đa 9 chữ số" })
    expect(errors({ totalQuantity: "", maxPerCustomer: "6" })).toEqual({ totalQuantity: "Nhập tổng số suất" })
  })
})

describe("toRegisterBody", () => {
  it("mọi trường là số", () => {
    expect(toRegisterBody(7, VALID)).toEqual({ sessionId: 7, dishId: 901, salePrice: 39000, totalQuantity: 100, maxPerCustomer: 2 })
  })

  it("tổng số suất có dấu chấm ngăn nghìn", () => {
    expect(toRegisterBody(7, { ...VALID, totalQuantity: "1.000" }).totalQuantity).toBe(1000)
  })
})
