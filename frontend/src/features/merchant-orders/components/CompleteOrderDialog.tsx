import { ConfirmDialog } from "@/components/ConfirmDialog"
import type { PaymentMethod } from "@/features/orders/api/types"
import { formatMoney } from "@/lib/format"

export interface CompleteOrderDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  order: { orderCode: string; totalAmount: number; paymentMethod: PaymentMethod }
  pending: boolean
  error?: string
  onConfirm: () => void
}

/** Hỏi lại trước khi hoàn tất. Hoàn tất đơn COD đồng thời ghi nhận đã thu tiền nên câu nói rõ số tiền. */
export function CompleteOrderDialog({ open, onOpenChange, order, pending, error, onConfirm }: CompleteOrderDialogProps) {
  return (
    <ConfirmDialog
      open={open}
      onOpenChange={onOpenChange}
      title={`Hoàn tất đơn ${order.orderCode}?`}
      description={
        order.paymentMethod === "COD"
          ? `Chỉ bấm khi khách đã nhận món và quán đã thu đủ ${formatMoney(order.totalAmount)}. Không thể hoàn tác.`
          : "Chỉ bấm khi khách đã nhận món. Không thể hoàn tác."
      }
      cancelLabel="Quay lại"
      confirmLabel="Hoàn tất"
      pending={pending}
      error={error}
      onConfirm={() => onConfirm()}
    />
  )
}
