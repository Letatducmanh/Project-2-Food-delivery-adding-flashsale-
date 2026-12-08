import type { LucideIcon } from "lucide-react"
import type { ReactNode } from "react"
import { cn } from "@/lib/utils"

export interface EmptyStateProps {
  /** Biểu tượng lucide-react nét mảnh, màu chữ phụ. */
  icon: LucideIcon
  /** Câu chính, nói rõ vì sao trống. */
  title: string
  /** Câu phụ gợi ý làm gì tiếp (không bắt buộc). */
  description?: string
  /** Nút hoặc liên kết hành động (không bắt buộc), ví dụ `<Button asChild><Link to="/">Xem quán</Link></Button>`. */
  action?: ReactNode
  className?: string
}

/** Trạng thái rỗng của một khối hoặc trang (quy luật mục 5.3, FR-004). */
export function EmptyState({ icon: Icon, title, description, action, className }: EmptyStateProps) {
  return (
    <div className={cn("flex flex-col items-center gap-3 px-4 py-10 text-center", className)}>
      <span className="inline-flex size-14 items-center justify-center rounded-full bg-muted">
        <Icon className="size-7 text-foreground-muted" aria-hidden="true" strokeWidth={1.75} />
      </span>
      <p className="text-lg leading-7 font-semibold text-foreground">{title}</p>
      {description ? <p className="max-w-md text-sm leading-5 text-foreground-muted">{description}</p> : null}
      {action ? <div className="mt-1">{action}</div> : null}
    </div>
  )
}
