import { render, screen } from "@testing-library/react"
import { describe, expect, it, vi } from "vitest"
import { CancelOrderDialog } from "@/features/orders/components/CancelOrderDialog"

// T050 (FR-534, D175): mô tả hộp thoại hủy theo trạng thái đơn.

const COD_TEXT = "Quán chưa xác nhận nên bạn vẫn hủy được. Đơn đã hủy không khôi phục lại được."
const PAYING_TEXT =
  "Đơn này chưa thanh toán nên bạn hủy được. Nếu bạn đã trả tiền ở cổng thanh toán, tiền sẽ được hoàn lại. Đơn đã hủy không khôi phục lại được."

function open(awaitingPayment?: boolean) {
  render(
    <CancelOrderDialog
      open
      onOpenChange={vi.fn()}
      orderCode="DH-0061"
      pending={false}
      onConfirm={vi.fn()}
      awaitingPayment={awaitingPayment}
    />
  )
}

describe("CancelOrderDialog", () => {
  it("không truyền awaitingPayment: mô tả của 009 giữ nguyên", () => {
    open()
    expect(screen.getByText(COD_TEXT)).toBeTruthy()
    expect(screen.queryByText(PAYING_TEXT)).toBeNull()
  })

  it("awaitingPayment: mô tả cho đơn chờ thanh toán, không có câu 'Quán chưa xác nhận…'", () => {
    open(true)
    expect(screen.getByText(PAYING_TEXT)).toBeTruthy()
    expect(screen.queryByText(/Quán chưa xác nhận/)).toBeNull()
    expect(document.body.textContent).not.toMatch(/giỏ hàng|đặt lại|hỗ trợ/i)
  })

  it("awaitingPayment=false: như 009", () => {
    open(false)
    expect(screen.getByText(COD_TEXT)).toBeTruthy()
  })

  it("tiêu đề và nút giữ nguyên ở cả hai", () => {
    open(true)
    expect(screen.getByText("Hủy đơn DH-0061?")).toBeTruthy()
    expect(screen.getByRole("button", { name: "Không hủy" })).toBeTruthy()
    expect(screen.getByRole("button", { name: "Hủy đơn" })).toBeTruthy()
  })
})
