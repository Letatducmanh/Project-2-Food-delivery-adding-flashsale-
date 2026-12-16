import { describe, expect, it } from "vitest"
import {
  CHECKOUT_DEFAULTS,
  checkoutSchema,
  toPlaceOrderBody,
  type CheckoutValues,
} from "@/features/orders/checkoutSchema"

const valid: CheckoutValues = {
  recipientName: "Trần Minh Khang",
  recipientPhone: "0901234567",
  deliveryStreet: "12 Nguyễn Huệ",
  deliveryWard: "Phường Bến Nghé",
  deliveryProvince: "TP. Hồ Chí Minh",
  deliveryNote: "",
}

function errorsOf(values: CheckoutValues): Record<string, string> {
  const result = checkoutSchema.safeParse(values)
  if (result.success) return {}
  const errors: Record<string, string> = {}
  for (const issue of result.error.issues) {
    const field = String(issue.path[0])
    if (!(field in errors)) errors[field] = issue.message
  }
  return errors
}

/** Chuỗi có dấu tiếng Việt dài đúng `n` điểm mã (mỗi "ệ" dạng NFC là 1 điểm mã). */
function vietnamese(n: number): string {
  return "ệ".repeat(n)
}

describe("checkoutSchema (D106, data-model.md mục 7)", () => {
  it("giá trị đầu là sáu chuỗi rỗng (không nhớ lần trước)", () => {
    expect(CHECKOUT_DEFAULTS).toEqual({
      recipientName: "",
      recipientPhone: "",
      deliveryStreet: "",
      deliveryWard: "",
      deliveryProvince: "",
      deliveryNote: "",
    })
  })

  it("giá trị hợp lệ qua", () => {
    expect(errorsOf(valid)).toEqual({})
  })

  it("năm trường bắt buộc: rỗng hoặc chỉ khoảng trắng → lỗi đúng ô", () => {
    const errors = errorsOf({
      ...valid,
      recipientName: "   ",
      recipientPhone: "",
      deliveryStreet: " ",
      deliveryWard: "",
      deliveryProvince: "\t",
    })
    expect(Object.keys(errors).sort()).toEqual(
      ["deliveryProvince", "deliveryStreet", "deliveryWard", "recipientName", "recipientPhone"].sort()
    )
  })

  it("họ tên có dấu đúng 100 điểm mã qua, 101 không (đếm theo điểm mã, sau trim)", () => {
    expect(errorsOf({ ...valid, recipientName: vietnamese(100) })).toEqual({})
    expect(errorsOf({ ...valid, recipientName: `  ${vietnamese(100)}  ` })).toEqual({})
    expect(errorsOf({ ...valid, recipientName: vietnamese(101) })).toHaveProperty("recipientName")
  })

  it("emoji ngoài BMP đếm là một ký tự: 100 emoji qua dù dài 200 đơn vị UTF-16", () => {
    const name = "😀".repeat(100)
    expect(name.length).toBe(200)
    expect(errorsOf({ ...valid, recipientName: name })).toEqual({})
  })

  it("địa chỉ tối đa 255, phường và tỉnh tối đa 100", () => {
    expect(errorsOf({ ...valid, deliveryStreet: vietnamese(255) })).toEqual({})
    expect(errorsOf({ ...valid, deliveryStreet: vietnamese(256) })).toHaveProperty("deliveryStreet")
    expect(errorsOf({ ...valid, deliveryWard: vietnamese(101) })).toHaveProperty("deliveryWard")
    expect(errorsOf({ ...valid, deliveryProvince: vietnamese(101) })).toHaveProperty("deliveryProvince")
    expect(errorsOf({ ...valid, deliveryWard: vietnamese(100), deliveryProvince: vietnamese(100) })).toEqual({})
  })

  it("ghi chú giao hàng tùy chọn, tối đa 255 sau trim", () => {
    expect(errorsOf({ ...valid, deliveryNote: "" })).toEqual({})
    expect(errorsOf({ ...valid, deliveryNote: vietnamese(255) })).toEqual({})
    expect(errorsOf({ ...valid, deliveryNote: vietnamese(256) })).toHaveProperty("deliveryNote")
  })

  it("số điện thoại: bỏ khoảng trắng và dấu chấm rồi khớp ^0\\d{9}$", () => {
    expect(errorsOf({ ...valid, recipientPhone: "090 123.4567" })).toEqual({})
    expect(errorsOf({ ...valid, recipientPhone: " 0901 234 567 " })).toEqual({})
  })

  it.each(["12345", "1901234567", "09012345678", "090123456", "090-123-4567", "+84901234567", "09o1234567"])(
    "số điện thoại sai %s → câu lỗi đã thống nhất",
    (phone) => {
      expect(errorsOf({ ...valid, recipientPhone: phone }).recipientPhone).toBe("Số điện thoại phải gồm 0 và 9 chữ số")
    }
  )
})

describe("toPlaceOrderBody", () => {
  it("chuẩn hóa, thêm COD và expectedTotal; ghi chú rỗng bỏ khỏi thân", () => {
    const body = toPlaceOrderBody(
      {
        recipientName: "  Trần Minh Khang ",
        recipientPhone: "090 123.4567",
        deliveryStreet: " 12 Nguyễn Huệ ",
        deliveryWard: " Phường Bến Nghé",
        deliveryProvince: "TP. Hồ Chí Minh ",
        deliveryNote: "   ",
      },
      80000
    )
    expect(body).toEqual({
      paymentMethod: "COD",
      expectedTotal: 80000,
      recipientName: "Trần Minh Khang",
      recipientPhone: "0901234567",
      deliveryStreet: "12 Nguyễn Huệ",
      deliveryWard: "Phường Bến Nghé",
      deliveryProvince: "TP. Hồ Chí Minh",
    })
    expect("deliveryNote" in body).toBe(false)
  })

  it("ghi chú có chữ được giữ (đã trim)", () => {
    expect(toPlaceOrderBody({ ...valid, deliveryNote: "  Gọi trước khi giao " }, 1).deliveryNote).toBe(
      "Gọi trước khi giao"
    )
  })

  it("expectedTotal lấy nguyên số truyền vào (giao diện không tự tính)", () => {
    expect(toPlaceOrderBody(valid, 123456).expectedTotal).toBe(123456)
  })

  // 012 (FR-511, T036): tham số thứ ba chọn phương thức; mặc định vẫn COD.
  it('tham số thứ ba "VNPAY" ghi paymentMethod: "VNPAY", các trường khác không đổi', () => {
    const vnpay = toPlaceOrderBody(valid, 80000, "VNPAY")
    expect(vnpay.paymentMethod).toBe("VNPAY")
    expect(vnpay).toEqual({ ...toPlaceOrderBody(valid, 80000), paymentMethod: "VNPAY" })
  })

  it('không truyền hoặc truyền "COD" thì vẫn là COD', () => {
    expect(toPlaceOrderBody(valid, 80000).paymentMethod).toBe("COD")
    expect(toPlaceOrderBody(valid, 80000, "COD").paymentMethod).toBe("COD")
  })
})
