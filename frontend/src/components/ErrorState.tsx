import { TriangleAlert } from "lucide-react"
import { Button } from "@/components/ui/button"
import { cn } from "@/lib/utils"

export interface ErrorStateProps {
  title?: string
  /** Nói rõ chuyện gì xảy ra và làm gì tiếp. */
  message: string
  /** Có thì hiện nút "Thử lại". */
  onRetry?: () => void
  /** Mã tham chiếu của máy chủ, hiện nhỏ để báo lỗi. */
  traceId?: string
  className?: string
}

/** Trạng thái lỗi của trang: thông báo rõ ràng và nút "Thử lại". */
export function ErrorState({
  title = "Không tải được nội dung",
  message,
  onRetry,
  traceId,
  className,
}: ErrorStateProps) {
  return (
    <div
      role="alert"
      className={cn("mx-auto flex w-full max-w-sm flex-col items-start gap-3 p-4", className)}
    >
      <TriangleAlert className="size-6 text-destructive" aria-hidden="true" />
      <h2 className="text-lg leading-7 font-semibold">{title}</h2>
      <p className="text-base leading-6 text-foreground-muted">{message}</p>
      {traceId ? (
        <p className="text-xs leading-4 text-foreground-muted">Mã tham chiếu: {traceId}</p>
      ) : null}
      {onRetry ? <Button onClick={onRetry}>Thử lại</Button> : null}
    </div>
  )
}
