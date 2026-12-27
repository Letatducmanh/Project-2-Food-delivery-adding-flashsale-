import { CircleX } from "lucide-react"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import type { OrderDetail } from "@/features/orders/api/types"
import { formatMoney } from "@/lib/format"

const REASON_MAX = 255

export interface RejectOrderDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  order: OrderDetail
  pending: boolean
  error?: string
  onConfirm: (reason: string) => void
}

function moneySentence(order: OrderDetail): string {
  if (order.paymentMethod === "COD") return "Khách chưa trả tiền cho đơn này. "
  if (order.paymentStatus !== "PAID") return ""
  return `Khách đã thanh toán ${formatMoney(order.totalAmount)}. Hệ thống sẽ hoàn tiền cho khách sau khi bạn từ chối. `
}

/** Từ chối đơn: bắt buộc có lý do, khách đọc được lý do này. */
export function RejectOrderDialog({ open, onOpenChange, order, pending, error, onConfirm }: RejectOrderDialogProps) {
  return (
    <ConfirmDialog
      open={open}
      onOpenChange={onOpenChange}
      title={`Từ chối đơn ${order.orderCode}?`}
      description={`${moneySentence(order)}Khách sẽ thấy lý do bạn nhập. Không thể hoàn tác.`}
      reasonMode="required"
      reasonLabel="Lý do từ chối"
      reasonMaxLength={REASON_MAX}
      reasonPlaceholder="Ví dụ: quán vừa hết món"
      cancelLabel="Quay lại"
      confirmLabel="Từ chối đơn"
      confirmIcon={<CircleX aria-hidden="true" />}
      destructive
      pending={pending}
      error={error}
      onConfirm={(reason) => onConfirm(reason ?? "")}
    />
  )
}
