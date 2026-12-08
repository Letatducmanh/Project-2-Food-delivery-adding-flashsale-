import { ChevronLeft, ChevronRight } from "lucide-react"
import { cn } from "@/lib/utils"

const MAX_BUTTONS = 7

/**
 * Các ô cần vẽ (tối đa 7, có "…"): trang đầu, trang cuối, trang hiện tại và hai bên.
 * `current` tính từ 1.
 */
function pageItems(current: number, totalPages: number): Array<number | "…"> {
  if (totalPages <= MAX_BUTTONS) return Array.from({ length: totalPages }, (_, i) => i + 1)
  if (current <= 4) return [1, 2, 3, 4, 5, "…", totalPages]
  if (current >= totalPages - 3) {
    return [1, "…", totalPages - 4, totalPages - 3, totalPages - 2, totalPages - 1, totalPages]
  }
  return [1, "…", current - 1, current, current + 1, "…", totalPages]
}

export interface PaginationProps {
  /** Trang đang xem, tính từ 1 (khớp tham số `trang` trên URL). */
  page: number
  totalPages: number
  onPageChange: (page: number) => void
  className?: string
}

/**
 * Phân trang bằng nút số trang và mũi tên trước/sau (FR-009, ảnh tham chiếu 02, 07).
 * Ẩn khi chỉ có một trang; mũi tên khóa ở trang đầu và trang cuối.
 */
export function Pagination({ page, totalPages, onPageChange, className }: PaginationProps) {
  if (totalPages <= 1) return null
  const arrow =
    "inline-flex size-10 items-center justify-center rounded-control text-foreground transition-colors hover:bg-muted focus-visible:outline-2 focus-visible:outline-ring disabled:pointer-events-none disabled:text-placeholder"
  return (
    <nav aria-label="Phân trang" className={cn("flex items-center justify-center gap-1", className)}>
      <button
        type="button"
        className={arrow}
        aria-label="Trang trước"
        disabled={page <= 1}
        onClick={() => onPageChange(page - 1)}
      >
        <ChevronLeft className="size-5" aria-hidden="true" />
      </button>
      {pageItems(page, totalPages).map((item, index) =>
        item === "…" ? (
          <span key={`gap-${index}`} className="inline-flex size-10 items-center justify-center text-foreground-muted">
            …
          </span>
        ) : (
          <button
            key={item}
            type="button"
            aria-label={`Trang ${item}`}
            aria-current={item === page ? "page" : undefined}
            onClick={() => onPageChange(item)}
            className={cn(
              "inline-flex size-10 items-center justify-center rounded-control text-sm leading-5 font-semibold tabular-nums transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring",
              item === page
                ? "bg-action text-on-action"
                : "border border-border bg-surface text-foreground hover:bg-background"
            )}
          >
            {item}
          </button>
        )
      )}
      <button
        type="button"
        className={arrow}
        aria-label="Trang sau"
        disabled={page >= totalPages}
        onClick={() => onPageChange(page + 1)}
      >
        <ChevronRight className="size-5" aria-hidden="true" />
      </button>
    </nav>
  )
}
