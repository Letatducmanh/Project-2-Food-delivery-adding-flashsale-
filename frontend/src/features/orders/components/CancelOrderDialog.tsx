import { CircleX } from "lucide-react"
import { ConfirmDialog } from "@/components/ConfirmDialog"

export const CANCEL_REASON_MAX = 255

export interface CancelOrderDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  orderCode: string
  pending: boolean
  /** Câu lỗi đã dịch bằng `commerceErrorMessage(…, "cancelOrder")`; lý do đã nhập được giữ. */
  error?: string
  onConfirm: (reason?: string) => void
}

/** Hộp thoại hủy đơn của khách (FR-033; US3 kịch bản 6): lý do không bắt buộc, tối đa 255 ký tự. */
export function CancelOrderDialog({ open, onOpenChange, orderCode, pending, error, onConfirm }: CancelOrderDialogProps) {
  return (
    <ConfirmDialog
      open={open}
      onOpenChange={onOpenChange}
      title={`Hủy đơn ${orderCode}?`}
      description="Quán chưa xác nhận nên bạn vẫn hủy được. Đơn đã hủy không khôi phục lại được."
      reasonMode="optional"
      reasonLabel="Lý do (không bắt buộc)"
      reasonMaxLength={CANCEL_REASON_MAX}
      reasonPlaceholder="Ví dụ: đặt nhầm món, muốn đổi địa chỉ"
      cancelLabel="Không hủy"
      confirmLabel="Hủy đơn"
      confirmIcon={<CircleX aria-hidden="true" />}
      destructive
      pending={pending}
      error={error}
      onConfirm={onConfirm}
    />
  )
}
