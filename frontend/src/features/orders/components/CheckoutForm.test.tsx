import { render, screen } from "@testing-library/react"
import userEvent from "@testing-library/user-event"
import { useState } from "react"
import { describe, expect, it, vi } from "vitest"
import type { PaymentMethod } from "@/features/orders/api/types"
import { CheckoutForm } from "@/features/orders/components/CheckoutForm"

/** CheckoutPage giữ `paymentMethod`; ở đây một khung nhỏ làm đúng việc đó. */
function Harness({ initial = "COD", disabled = false }: { initial?: PaymentMethod; disabled?: boolean }) {
  const [method, setMethod] = useState<PaymentMethod>(initial)
  return (
    <CheckoutForm
      formId="f"
      disabled={disabled}
      onPlace={vi.fn(async () => null)}
      paymentMethod={method}
      onPaymentMethodChange={setMethod}
    />
  )
}

const cod = () => screen.getByRole("radio", { name: /Thanh toán khi nhận hàng \(COD\)/ }) as HTMLInputElement
const vnpay = () => screen.getByRole("radio", { name: /Thanh toán qua VNPay/ }) as HTMLInputElement

describe("CheckoutForm: phương thức thanh toán (012, FR-511, T037)", () => {
  it("mặc định chọn COD, VNPay không chọn, chưa có dòng giải thích VNPay", () => {
    render(<Harness />)
    expect(cod().checked).toBe(true)
    expect(vnpay().checked).toBe(false)
    expect(screen.queryByText(/cổng VNPay/)).toBeNull()
  })

  it("có đúng hai lựa chọn và mỗi lựa chọn bấm được", () => {
    render(<Harness />)
    expect(screen.getAllByRole("radio")).toHaveLength(2)
    expect(cod().disabled).toBe(false)
    expect(vnpay().disabled).toBe(false)
  })

  it("đổi sang VNPay: hiện giải thích (chuyển sang cổng, đơn gửi tới quán sau khi trả), không nêu số phút", async () => {
    const user = userEvent.setup()
    render(<Harness />)
    await user.click(vnpay())
    expect(vnpay().checked).toBe(true)
    expect(cod().checked).toBe(false)
    const note = screen.getByText(/cổng VNPay/)
    expect(note.textContent).toMatch(/sau khi thanh toán/)
    expect(document.body.textContent).not.toMatch(/phút/i)
  })

  it("đổi qua lại không làm mất nội dung đã nhập", async () => {
    const user = userEvent.setup()
    render(<Harness />)
    await user.type(screen.getByLabelText("Họ tên người nhận"), "Trần Minh Khang")
    await user.type(screen.getByLabelText("Số điện thoại"), "0901234567")
    await user.type(screen.getByLabelText(/Ghi chú giao hàng/), "Gọi trước khi đến")

    await user.click(vnpay())
    await user.click(cod())
    await user.click(vnpay())

    expect((screen.getByLabelText("Họ tên người nhận") as HTMLInputElement).value).toBe("Trần Minh Khang")
    expect((screen.getByLabelText("Số điện thoại") as HTMLInputElement).value).toBe("0901234567")
    expect((screen.getByLabelText(/Ghi chú giao hàng/) as HTMLTextAreaElement).value).toBe("Gọi trước khi đến")
  })

  it("chọn VNPay từ ngoài vào (prop) thì hiện đúng lựa chọn đó", () => {
    render(<Harness initial="VNPAY" />)
    expect(vnpay().checked).toBe(true)
    expect(screen.getByText(/cổng VNPay/)).toBeTruthy()
  })

  it("khi biểu mẫu bị khóa (đang gửi) thì không đổi được phương thức", async () => {
    const user = userEvent.setup()
    render(<Harness disabled />)
    // fieldset bị khóa: ô con khớp :disabled dù thuộc tính disabled của chính nó không đặt
    expect(vnpay().matches(":disabled")).toBe(true)
    await user.click(vnpay())
    expect(cod().checked).toBe(true)
  })
})
