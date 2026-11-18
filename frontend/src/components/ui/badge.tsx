import * as React from "react"
import { cva, type VariantProps } from "class-variance-authority"
import { cn } from "cn"

// Huy hiệu: chữ 14px, bo 6px; sáu tông trạng thái (nền/chữ ở styles/theme.css, tương phản ≥4,5:1).
const badgeVariants = cva(
  "inline-flex w-fit shrink-0 items-center justify-center gap-1 rounded-badge border border-transparent px-2 py-0.5 text-sm leading-5 font-medium whitespace-nowrap [&>svg]:pointer-events-none [&>svg]:size-4",
  {
    variants: {
      tone: {
        warning: "bg-tone-warning text-tone-warning-foreground",
        "info-light": "bg-tone-info-light text-tone-info-light-foreground",
        info: "bg-tone-info text-tone-info-foreground",
        success: "bg-tone-success text-tone-success-foreground",
        neutral: "bg-tone-neutral text-tone-neutral-foreground",
        danger: "bg-tone-danger text-tone-danger-foreground",
      },
    },
    defaultVariants: {
      tone: "neutral",
    },
  }
)

function Badge({
  className,
  tone = "neutral",
  ...props
}: React.ComponentProps<"span"> & VariantProps<typeof badgeVariants>) {
  return (
    <span
      data-slot="badge"
      data-tone={tone}
      className={cn(badgeVariants({ tone }), className)}
      {...props}
    />
  )
}

export { Badge, badgeVariants }
