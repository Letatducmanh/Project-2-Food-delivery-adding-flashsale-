import { LOW_STOCK } from "@/features/flash-sale/sessionView"
import { cn } from "@/lib/utils"

/** Số suất còn lại do máy chủ trả; ít suất thì dùng màu cảnh báo, hết thì ghi "Hết suất". */
export function StockText({ remaining }: { remaining: number }) {
  if (remaining <= 0) return <span className="font-medium text-foreground-muted">Hết suất</span>
  return (
    <span
      className={cn(
        "tabular-nums",
        remaining <= LOW_STOCK ? "font-medium text-tone-warning-foreground" : "text-foreground-muted"
      )}
    >
      {`Còn ${remaining} suất`}
    </span>
  )
}
