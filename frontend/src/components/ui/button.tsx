import * as React from "react"
import { cva, type VariantProps } from "class-variance-authority"
import { cn } from "cn"
import { Loader2 } from "lucide-react"
import { Slot } from "radix-ui"

// Kích thước và màu theo specs/003-giao-dien-xac-thuc/contracts/design-tokens.md mục 4 và 10.
// Cao 44px (mặc định), 48px (lg: nút chính dính đáy), 36px (sm: chỉ khu chủ nhà hàng/quản trị trên máy tính).
// Vòng focus 2px cách 2px do `:focus-visible` toàn cục ở styles/theme.css.
const buttonVariants = cva(
  "inline-flex shrink-0 items-center justify-center gap-2 rounded-control border border-transparent text-base leading-6 font-semibold whitespace-nowrap transition-colors select-none disabled:pointer-events-none disabled:opacity-50 data-[loading=true]:disabled:opacity-100 [&_svg]:pointer-events-none [&_svg]:shrink-0 [&_svg:not([class*='size-'])]:size-5",
  {
    variants: {
      variant: {
        // Chính: nền action (trắng trên action 4,94:1). Mỗi màn hình chỉ có một nút chính nổi bật.
        default: "bg-action text-on-action hover:bg-action-hover",
        // Phụ: viền
        outline:
          "border-input bg-surface text-foreground hover:bg-background aria-expanded:bg-background",
        // Chữ không viền (nút biểu tượng, hành động nhẹ)
        ghost: "text-foreground hover:bg-muted aria-expanded:bg-muted",
        // Nguy hiểm (xóa, từ chối, khóa): nền đỏ sẫm, luôn kèm biểu tượng và nhãn cụ thể; khác cam của nút chính
        destructive: "bg-destructive-action text-on-action hover:bg-destructive-action-hover",
        // Liên kết
        link: "h-auto min-h-11 px-0 text-action underline-offset-4 hover:text-action-hover hover:underline",
      },
      size: {
        default: "h-11 px-4",
        lg: "h-12 px-4",
        sm: "h-9 px-3",
        icon: "size-11",
      },
    },
    defaultVariants: {
      variant: "default",
      size: "default",
    },
  }
)

type ButtonProps = React.ComponentProps<"button"> &
  VariantProps<typeof buttonVariants> & {
    asChild?: boolean
    /** Đang xử lý: tự khóa nút, hiện biểu tượng xoay và chữ "Đang xử lý…". */
    loading?: boolean
  }

function Button({
  className,
  variant = "default",
  size = "default",
  asChild = false,
  loading = false,
  children,
  disabled,
  ...props
}: ButtonProps) {
  const classes = cn(buttonVariants({ variant, size }), className)

  if (asChild) {
    return (
      <Slot.Root
        data-slot="button"
        data-variant={variant}
        data-size={size}
        className={classes}
        {...props}
      >
        {children}
      </Slot.Root>
    )
  }

  return (
    <button
      data-slot="button"
      data-variant={variant}
      data-size={size}
      data-loading={loading}
      className={classes}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...props}
    >
      {loading ? (
        <>
          <Loader2 className="animate-spin" aria-hidden="true" />
          Đang xử lý…
        </>
      ) : (
        children
      )}
    </button>
  )
}

export { Button, buttonVariants }
