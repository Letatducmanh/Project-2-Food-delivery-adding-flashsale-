import { describe, expect, it } from "vitest"
import { paymentLine } from "@/features/orders/paymentLine"

describe("paymentLine: dòng phương thức thanh toán ở chi tiết đơn (data-model.md, orderPayment)", () => {
  it("COD: chỉ hiện phương thức, không kèm 'Chưa thanh toán'", () => {
    expect(paymentLine("COD", "UNPAID")).toBe("Thanh toán khi nhận hàng (COD)")
  })

  it("COD đã thu tiền: vẫn chỉ hiện phương thức", () => {
    expect(paymentLine("COD", "PAID")).toBe("Thanh toán khi nhận hàng (COD)")
  })

  it("phương thức khác: '{phương thức} · {nhãn orderPayment}'", () => {
    expect(paymentLine("VNPAY", "UNPAID")).toBe("VNPay · Chưa thanh toán")
    expect(paymentLine("VNPAY", "PAID")).toBe("VNPay · Đã thanh toán")
    expect(paymentLine("VNPAY", "REFUNDED")).toBe("VNPay · Đã hoàn tiền")
  })

  // 012 (T055, FR-536): ba trạng thái của đơn VNPAY ở chi tiết; `paymentLine.ts` không đổi.
  it("012: VNPAY + UNPAID → 'VNPay · Chưa thanh toán'", () => {
    expect(paymentLine("VNPAY", "UNPAID")).toBe("VNPay · Chưa thanh toán")
  })

  it("012: VNPAY + PAID → 'VNPay · Đã thanh toán'", () => {
    expect(paymentLine("VNPAY", "PAID")).toBe("VNPay · Đã thanh toán")
  })

  it("012: VNPAY + REFUNDED → 'VNPay · Đã hoàn tiền'", () => {
    expect(paymentLine("VNPAY", "REFUNDED")).toBe("VNPay · Đã hoàn tiền")
  })

  it("giá trị lạ: hiện nguyên chuỗi", () => {
    expect(paymentLine("MOMO", "HOLD")).toBe("MOMO · HOLD")
  })
})
