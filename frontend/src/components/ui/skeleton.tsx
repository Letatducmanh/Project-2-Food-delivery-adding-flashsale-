import { cn } from "cn"

// Khung xương nhấp nháy độ mờ 1,5 giây (animate-skeleton ở theme.css), không shimmer ngang.
function Skeleton({ className, ...props }: React.ComponentProps<"div">) {
  return (
    <div
      data-slot="skeleton"
      className={cn("animate-skeleton rounded-control bg-border", className)}
      {...props}
    />
  )
}

export { Skeleton }
