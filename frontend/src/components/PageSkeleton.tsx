import { Skeleton } from "@/components/ui/skeleton"
import { cn } from "@/lib/utils"

/** Khung xương của trang đang tải (nhấp nháy độ mờ 1,5 giây, không shimmer ngang). */
export function PageSkeleton({ className }: { className?: string }) {
  return (
    <div
      role="status"
      aria-busy="true"
      aria-label="Đang tải"
      className={cn("flex w-full flex-col gap-4 p-4", className)}
    >
      <Skeleton className="h-7 w-2/5" />
      <Skeleton className="h-24 w-full rounded-card" />
      <Skeleton className="h-24 w-full rounded-card" />
      <Skeleton className="h-24 w-full rounded-card" />
    </div>
  )
}
