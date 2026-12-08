import { fireEvent, render, screen } from "@testing-library/react"
import { describe, expect, it, vi } from "vitest"
import { ConfirmDialog, type ConfirmDialogProps } from "@/components/ConfirmDialog"

function renderDialog(props: Partial<ConfirmDialogProps> = {}) {
  const onConfirm = vi.fn()
  render(
    <ConfirmDialog
      open
      onOpenChange={vi.fn()}
      title="Xác nhận?"
      description="Mô tả"
      confirmLabel="Đồng ý"
      onConfirm={onConfirm}
      {...props}
    />
  )
  return onConfirm
}

const confirmButton = () => screen.getByRole("button", { name: "Đồng ý" }) as HTMLButtonElement
const reasonBox = () => screen.queryByRole("textbox") as HTMLTextAreaElement | null

describe("ConfirmDialog: hành vi cũ (003) giữ nguyên khi không truyền reasonMode", () => {
  it("mặc định không có ô lý do; xác nhận gọi onConfirm(undefined)", () => {
    const onConfirm = renderDialog()
    expect(reasonBox()).toBeNull()
    fireEvent.click(confirmButton())
    expect(onConfirm).toHaveBeenCalledWith(undefined)
  })

  it("reasonRequired: ô 'Lý do (bắt buộc)', khóa tới khi có chữ, gửi lý do đã cắt khoảng trắng", () => {
    const onConfirm = renderDialog({ reasonRequired: true })
    expect(screen.getByLabelText("Lý do (bắt buộc)")).toBeTruthy()
    expect(confirmButton().disabled).toBe(true)
    fireEvent.change(reasonBox()!, { target: { value: "  món hỏng  " } })
    expect(confirmButton().disabled).toBe(false)
    fireEvent.click(confirmButton())
    expect(onConfirm).toHaveBeenCalledWith("món hỏng")
  })
})

describe("ConfirmDialog: reasonMode", () => {
  it("optional: có ô với nhãn riêng, không khóa; trống → onConfirm(undefined)", () => {
    const onConfirm = renderDialog({ reasonMode: "optional", reasonLabel: "Lý do (không bắt buộc)" })
    expect(screen.getByLabelText("Lý do (không bắt buộc)")).toBeTruthy()
    expect(confirmButton().disabled).toBe(false)
    fireEvent.click(confirmButton())
    expect(onConfirm).toHaveBeenCalledWith(undefined)
  })

  it("optional có chữ → gửi lý do đã cắt khoảng trắng", () => {
    const onConfirm = renderDialog({ reasonMode: "optional" })
    fireEvent.change(reasonBox()!, { target: { value: " Đặt nhầm " } })
    fireEvent.click(confirmButton())
    expect(onConfirm).toHaveBeenCalledWith("Đặt nhầm")
  })

  it("none: không có ô dù reasonRequired", () => {
    renderDialog({ reasonMode: "none", reasonRequired: true })
    expect(reasonBox()).toBeNull()
  })

  it("reasonMaxLength: bộ đếm n/max theo điểm mã; vượt thì khóa nút", () => {
    renderDialog({ reasonMode: "optional", reasonMaxLength: 5 })
    expect(screen.getByText("0/5")).toBeTruthy()
    fireEvent.change(reasonBox()!, { target: { value: "ằằằằằ" } })
    expect(screen.getByText("5/5")).toBeTruthy()
    expect(confirmButton().disabled).toBe(false)
    fireEvent.change(reasonBox()!, { target: { value: "ằằằằằằ" } })
    expect(screen.getByText("6/5")).toBeTruthy()
    expect(confirmButton().disabled).toBe(true)
  })

  it("lỗi máy chủ hiện trong hộp thoại, giữ lý do đã nhập", () => {
    const { rerender } = render(
      <ConfirmDialog open onOpenChange={vi.fn()} title="T" description="D" confirmLabel="Đồng ý" reasonMode="optional" onConfirm={vi.fn()} />
    )
    fireEvent.change(reasonBox()!, { target: { value: "Đổi ý" } })
    rerender(
      <ConfirmDialog open onOpenChange={vi.fn()} title="T" description="D" confirmLabel="Đồng ý" reasonMode="optional" error="Không hủy được" onConfirm={vi.fn()} />
    )
    expect(screen.getByText("Không hủy được")).toBeTruthy()
    expect(reasonBox()!.value).toBe("Đổi ý")
  })
})
