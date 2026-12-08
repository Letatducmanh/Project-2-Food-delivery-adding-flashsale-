import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { CuisineType } from "@/features/restaurants/api/types"
import { cuisineIcon } from "@/features/restaurants/cuisineIcons"
import { cn } from "@/lib/utils"

export interface CuisineChipsProps {
  /** Danh sách theo thứ tự server trả (`displayOrder`); `undefined` khi chưa tải. */
  types: readonly CuisineType[] | undefined
  isLoading: boolean
  isError: boolean
  onRetry: () => void
  /** Slug đang chọn (đã qua `resolveCuisine`); `null` = tất cả. */
  selected: string | null
  /** Bấm chip đang chọn → `null` (bỏ chọn). */
  onSelect: (slug: string | null) => void
}

const SKELETON_COUNT = 12

/**
 * Chip loại hình ở trang chủ (ảnh 01, D115, FR-013): hàng chip tự xuống dòng, mỗi chip có biểu tượng và tên đầy đủ.
 * Chip đang chọn nền nhạt viền cam, `aria-pressed`.
 */
export function CuisineChips({ types, isLoading, isError, onRetry, selected, onSelect }: CuisineChipsProps) {
  if (isError && !types) {
    return (
      <div role="alert" className="flex items-center gap-3 text-sm leading-5 text-foreground-muted">
        <span>Không tải được danh sách loại hình.</span>
        <Button variant="outline" size="sm" onClick={onRetry}>
          Thử lại
        </Button>
      </div>
    )
  }
  if (isLoading || !types) {
    return (
      <div className="flex flex-wrap gap-3" aria-busy="true" aria-label="Đang tải loại hình">
        {Array.from({ length: SKELETON_COUNT }, (_, index) => (
          <Skeleton key={index} className={cn("h-10 rounded-control", index % 3 === 0 ? "w-40" : "w-28")} />
        ))}
      </div>
    )
  }
  return (
    // Chip rộng theo chữ, tự xuống dòng: lưới 6 cột cắt tên dài ("Bánh ngọt, tráng miệng" cần ~161px, ô chỉ có 124px).
    <ul className="flex flex-wrap gap-3">
      {types.map((type) => {
        const Icon = cuisineIcon(type.slug)
        const active = type.slug === selected
        return (
          <li key={type.id}>
            <button
              type="button"
              aria-pressed={active}
              onClick={() => onSelect(active ? null : type.slug)}
              className={cn(
                "flex h-10 items-center gap-2 rounded-control border px-4 text-left text-sm leading-5 font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring",
                active
                  ? "border-action bg-action-tint text-action-hover"
                  : "border-border bg-surface text-foreground hover:bg-background"
              )}
            >
              <Icon className="size-4 shrink-0" aria-hidden="true" />
              <span className="whitespace-nowrap">{type.name}</span>
            </button>
          </li>
        )
      })}
    </ul>
  )
}
