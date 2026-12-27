import { Minus, Plus } from "lucide-react"
import { cn } from "@/lib/utils"

const QUANTITY_MIN = 1
const QUANTITY_MAX = 99

export interface QuantityStepperProps {
  /** Số lượng hiện tại (1–99). Ở giỏ đây là số server trả, không cập nhật lạc quan. */
  value: number
  onChange: (next: number) => void
  /** Số lớn nhất được chọn (mặc định 99). `value` có thể đang lớn hơn: khi đó chỉ nút giảm bấm được. */
  max?: number
  /** Khóa cả hai nút, ví dụ khi đang gửi. */
  disabled?: boolean
  /** `md` cho trang giỏ và hộp thoại, `sm` cho khung giỏ bên phải. */
  size?: "sm" | "md"
  className?: string
}

/** Bộ tăng giảm số lượng 1–99 (quy luật mục 5.3, tính năng 009). Nút giảm khóa ở 1, nút tăng khóa ở `max`. */
export function QuantityStepper({ value, onChange, max = QUANTITY_MAX, disabled = false, size = "md", className }: QuantityStepperProps) {
  const button = cn(
    "inline-flex items-center justify-center rounded-control text-foreground transition-colors hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring disabled:pointer-events-none disabled:text-placeholder",
    size === "sm" ? "size-8" : "size-10"
  )
  const icon = size === "sm" ? "size-4" : "size-5"
  return (
    <div
      className={cn(
        "inline-flex items-center rounded-control border border-input bg-surface",
        disabled && "opacity-70",
        className
      )}
    >
      <button
        type="button"
        className={button}
        aria-label="Giảm số lượng"
        disabled={disabled || value <= QUANTITY_MIN}
        onClick={() => onChange(Math.max(QUANTITY_MIN, value - 1))}
      >
        <Minus className={icon} aria-hidden="true" />
      </button>
      <span
        className={cn(
          "min-w-8 text-center font-semibold tabular-nums",
          size === "sm" ? "text-sm leading-5" : "text-base leading-6"
        )}
        aria-live="polite"
      >
        {value}
      </span>
      <button
        type="button"
        className={button}
        aria-label="Tăng số lượng"
        disabled={disabled || value >= max}
        onClick={() => onChange(Math.min(max, value + 1))}
      >
        <Plus className={icon} aria-hidden="true" />
      </button>
    </div>
  )
}
