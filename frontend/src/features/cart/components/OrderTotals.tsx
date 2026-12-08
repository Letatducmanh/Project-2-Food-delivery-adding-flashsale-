import { formatMoney } from "@/lib/format"
import { cn } from "@/lib/utils"

export interface OrderTotalsProps {
  /** Ba số do server trả (giỏ hoặc đơn); thành phần chỉ in, KHÔNG cộng trừ (FR-007). */
  subtotal: number
  shippingFee: number
  total: number
  className?: string
}

/** "Tạm tính", "Phí giao", "Tổng cộng" (dùng chung giỏ, đặt hàng, chi tiết đơn; FR-006, FR-025, FR-027). */
export function OrderTotals({ subtotal, shippingFee, total, className }: OrderTotalsProps) {
  return (
    <dl className={cn("flex flex-col gap-2 text-base leading-6", className)}>
      <div className="flex items-baseline justify-between gap-4">
        <dt className="text-foreground-muted">Tạm tính</dt>
        <dd className="tabular-nums">{formatMoney(subtotal)}</dd>
      </div>
      <div className="flex items-baseline justify-between gap-4">
        <dt className="text-foreground-muted">Phí giao</dt>
        <dd className="tabular-nums">{shippingFee === 0 ? "Miễn phí" : formatMoney(shippingFee)}</dd>
      </div>
      <div className="flex items-baseline justify-between gap-4 border-t border-border pt-3">
        <dt className="font-semibold">Tổng cộng</dt>
        <dd className="text-xl leading-7 font-bold tabular-nums">{formatMoney(total)}</dd>
      </div>
    </dl>
  )
}
