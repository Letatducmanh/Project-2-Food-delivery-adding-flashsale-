import type { Ref } from "react"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { MAX_CUISINES, toggleCuisine } from "@/features/merchant-restaurant/profileForm"
import type { CuisineRef } from "@/features/restaurants/api/types"
import { useCuisineTypes } from "@/features/restaurants/hooks/useCuisineTypes"
import { cn } from "@/lib/utils"

export interface CuisineFieldProps {
  /** Mã đang chọn, loại chính trước. */
  value: readonly number[]
  onChange: (ids: number[]) => void
  error?: string
  /** Loại hình quán đang có; loại không còn trong danh sách chung vẫn hiện để bỏ được. */
  current?: readonly CuisineRef[]
  /** Id của tiêu đề đặt tên cho nhóm. */
  labelledBy: string
  /** Nhóm nút, nhận con trỏ khi có lỗi. */
  ref?: Ref<HTMLDivElement>
}

const NONE: readonly CuisineRef[] = []

/** Chọn 1 hoặc 2 loại hình; số trên nút là thứ tự chọn. */
export function CuisineField({ value, onChange, error, current = NONE, labelledBy, ref }: CuisineFieldProps) {
  const { data: types, isError, refetch } = useCuisineTypes()
  const options = types && [...types, ...current.filter((item) => !types.some((type) => type.id === item.id))]

  return (
    <div className="flex flex-col gap-3">
      <p id="loai-hinh-hint" className="text-sm leading-5 text-foreground-muted">
        Chọn 1 hoặc 2 loại. Loại chọn trước là loại chính.
      </p>
      <div
        ref={ref}
        role="group"
        tabIndex={-1}
        aria-labelledby={labelledBy}
        aria-describedby={error ? "loai-hinh-hint loai-hinh-error" : "loai-hinh-hint"}
        aria-busy={(!options && !isError) || undefined}
        className="flex flex-wrap gap-2 rounded-control"
      >
        {options
          ? options.map((type) => {
              const position = value.indexOf(type.id)
              const selected = position >= 0
              return (
                <button
                  key={type.id}
                  type="button"
                  aria-pressed={selected}
                  aria-label={selected ? `${type.name}, ${position === 0 ? "loại chính" : "loại phụ"}` : undefined}
                  disabled={!selected && value.length >= MAX_CUISINES}
                  onClick={() => onChange(toggleCuisine(value, type.id))}
                  className={cn(
                    "inline-flex min-h-10 items-center gap-2 rounded-full border px-4 py-1.5 text-left text-sm leading-5 font-medium transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring disabled:cursor-not-allowed disabled:opacity-50",
                    selected ? "border-action bg-action text-on-action" : "border-input bg-surface text-foreground enabled:hover:bg-background"
                  )}
                >
                  {selected ? (
                    <span className="-ml-1.5 inline-flex size-5 shrink-0 items-center justify-center rounded-full bg-surface text-xs leading-4 font-semibold text-action">
                      {position + 1}
                    </span>
                  ) : null}
                  {type.name}
                </button>
              )
            })
          : isError
            ? (
                <div role="alert" className="flex items-center gap-3 text-sm leading-5 text-foreground-muted">
                  <span>Không tải được danh sách loại hình.</span>
                  <Button type="button" variant="outline" size="sm" onClick={() => void refetch()}>
                    Thử lại
                  </Button>
                </div>
              )
            : Array.from({ length: 6 }, (_, index) => <Skeleton key={index} className="h-10 w-28 rounded-full" />)}
      </div>
      {error ? (
        <p id="loai-hinh-error" role="alert" className="text-sm leading-5 text-destructive">
          {error}
        </p>
      ) : null}
    </div>
  )
}
