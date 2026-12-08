import * as React from "react"
import { cn } from "cn"

// Ô nhập cao 44px, chữ 16px (≥16px để iOS không phóng to trang khi chạm), viền 1px border-input (3,38:1),
// đệm ngang 12px, bo 8px. Vòng focus do `:focus-visible` toàn cục.
function Input({ className, type, ...props }: React.ComponentProps<"input">) {
  return (
    <input
      type={type}
      data-slot="input"
      className={cn(
        "h-11 w-full min-w-0 rounded-control border border-input bg-surface px-3 text-base leading-6 text-foreground transition-colors placeholder:text-placeholder disabled:cursor-not-allowed disabled:bg-muted disabled:text-foreground-muted aria-invalid:border-destructive focus-visible:outline-ring-field",
        className
      )}
      {...props}
    />
  )
}

export { Input }
