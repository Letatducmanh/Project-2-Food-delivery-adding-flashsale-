import { ConfirmDialog } from "@/components/ConfirmDialog"
import type { CurrentRestaurant } from "@/features/cart/hooks/useAddToCart"

export interface CartConflictDialogProps {
  open: boolean
  /** Quán đang có trong giỏ (`details.currentRestaurant`); `null` khi server không gửi đúng hình dạng. */
  currentRestaurant: CurrentRestaurant | null
  pending: boolean
  error?: string
  onConfirm: () => void
  onCancel: () => void
}

/** Hộp thoại đổi quán khi giỏ đang có món của quán khác (D118, FR-021; US2 kịch bản 4). */
export function CartConflictDialog({ open, currentRestaurant, pending, error, onConfirm, onCancel }: CartConflictDialogProps) {
  return (
    <ConfirmDialog
      open={open}
      onOpenChange={(next) => (next ? undefined : onCancel())}
      title="Giỏ đang có món của quán khác"
      description={`Giỏ hàng đang có món của ${currentRestaurant?.name ?? "quán khác"}. Xóa giỏ cũ để thêm món của quán này?`}
      confirmLabel="Xóa giỏ và thêm"
      cancelLabel="Giữ giỏ cũ"
      pending={pending}
      error={error}
      onConfirm={onConfirm}
    />
  )
}
