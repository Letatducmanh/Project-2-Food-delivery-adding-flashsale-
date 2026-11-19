import * as React from "react"
import { cva, type VariantProps } from "class-variance-authority"
import { cn } from "@/lib/utils"

// Thông báo: thông tin, thành công (nền action-tint), lỗi (role="alert").
// Màu chỉ lấy từ token ở styles/theme.css; cặp chữ/nền ≥4,5:1.
const alertVariants = cva(
  "relative grid w-full gap-1 rounded-control border px-3 py-3 text-left text-sm leading-5 has-[>svg]:grid-cols-[auto_1fr] has-[>svg]:gap-x-2 *:[svg]:row-span-2 *:[svg]:size-5 *:[svg]:text-current",
  {
    variants: {
      variant: {
        default: "border-tone-info-light-foreground/30 bg-tone-info-light text-tone-info-light-foreground",
        success: "border-tone-success-foreground/30 bg-tone-success text-tone-success-foreground",
        destructive: "border-destructive/30 bg-tone-danger text-destructive",
      },
    },
    defaultVariants: {
      variant: "default",
    },
  }
)

function Alert({
  className,
  variant,
  role,
  ...props
}: React.ComponentProps<"div"> & VariantProps<typeof alertVariants>) {
  // Lỗi luôn là role="alert" (đọc ngay); thông tin và thành công là role="status".
  const resolvedRole = role ?? (variant === "destructive" ? "alert" : "status")
  return (
    <div
      data-slot="alert"
      role={resolvedRole}
      className={cn(alertVariants({ variant }), className)}
      {...props}
    />
  )
}

function AlertTitle({ className, ...props }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="alert-title"
      className={cn("font-semibold group-has-[>svg]/alert:col-start-2", className)}
      {...props}
    />
  )
}

function AlertDescription({
  className,
  ...props
}: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="alert-description"
      className={cn("text-sm text-pretty [&_a]:underline [&_a]:underline-offset-3", className)}
      {...props}
    />
  )
}

function AlertAction({ className, ...props }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="alert-action"
      className={cn("absolute top-1 right-1", className)}
      {...props}
    />
  )
}

export { Alert, AlertTitle, AlertDescription, AlertAction }
