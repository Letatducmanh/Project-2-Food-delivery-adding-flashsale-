import { Check, X } from "lucide-react"
import type { HistoryRow } from "@/features/merchant-orders/orderHistory"
import { cn } from "@/lib/utils"

/** Lịch sử đơn xếp dọc; mốc đang chờ chữ đậm, không ghi giờ. */
export function OrderHistoryList({ rows }: { rows: HistoryRow[] }) {
  return (
    <ol className="flex flex-col">
      {rows.map((row, index) => (
        <li key={index} aria-current={row.current ? "step" : undefined} className="relative flex gap-3 pb-4 last:pb-0">
          {index < rows.length - 1 ? <span aria-hidden="true" className="absolute top-6 bottom-0 left-2.5 w-0.5 -translate-x-1/2 bg-input" /> : null}
          <span
            aria-hidden="true"
            className={cn(
              "mt-0.5 inline-flex size-5 shrink-0 items-center justify-center rounded-full border-2",
              row.current ? "border-action bg-surface" : "border-foreground-muted bg-foreground-muted text-surface"
            )}
          >
            {row.current ? <span className="size-2 rounded-full bg-action" /> : row.cancelled ? <X className="size-3" strokeWidth={3} /> : <Check className="size-3" strokeWidth={3} />}
          </span>
          <div className="flex flex-col">
            <span className={cn("text-base leading-6", row.current && "font-semibold")}>{row.label}</span>
            {row.time ? <span className="text-sm leading-5 text-foreground-muted tabular-nums">{row.time}</span> : null}
          </div>
        </li>
      ))}
    </ol>
  )
}
