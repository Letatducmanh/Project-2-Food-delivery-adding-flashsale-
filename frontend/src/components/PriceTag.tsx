import { formatMoney } from "@/lib/format"
import { cn } from "@/lib/utils"

export interface PriceTagProps {
  /** Giá bán hiện tại (đồng, số nguyên). */
  amount: number
  /** Giá gốc; nếu cao hơn `amount` thì hiện kiểu giảm giá. */
  originalAmount?: number
  /** Phần trăm giảm do máy chủ tính (016); không truyền thì tự làm tròn từ hai số tiền như trước. */
  discountPercent?: number
  size?: "sm" | "lg"
  className?: string
}

/**
 * Giá thường: text-lg 700 (cỡ lg). Giá giảm: giá sale text-xl 700 màu flash + giá gốc text-xs gạch ngang + phần trăm giảm.
 * Phần trăm giảm CHỈ để hiển thị (làm tròn xuống từ hai số máy chủ trả về), không dùng để quyết định hay tính số tiền phải trả (FR-026).
 */
export function PriceTag({ amount, originalAmount, discountPercent, size = "lg", className }: PriceTagProps) {
  const discounted = originalAmount !== undefined && originalAmount > amount
  if (!discounted) {
    return (
      <span
        className={cn(
          "font-bold tabular-nums text-foreground",
          size === "lg" ? "text-lg leading-6" : "text-base leading-6",
          className
        )}
      >
        {formatMoney(amount)}
      </span>
    )
  }
  const percent = discountPercent ?? Math.floor((1 - amount / originalAmount) * 100)
  return (
    <span className={cn("inline-flex flex-wrap items-baseline gap-x-2 gap-y-0.5", className)}>
      <span
        className={cn(
          "font-bold tabular-nums text-flash",
          size === "lg" ? "text-xl leading-7" : "text-lg leading-7"
        )}
      >
        {formatMoney(amount)}
      </span>
      <s className="text-xs leading-4 font-normal tabular-nums text-foreground-muted">
        <span className="sr-only">Giá gốc </span>
        {formatMoney(originalAmount)}
      </s>
      <span className="rounded-badge bg-tone-danger px-1.5 text-xs leading-5 font-semibold tabular-nums text-flash">
        <span className="sr-only">Giảm </span>-{percent}%
      </span>
    </span>
  )
}
