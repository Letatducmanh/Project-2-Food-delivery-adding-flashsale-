import type { ComponentProps } from "react"
import { FieldFrame } from "@/components/FormField"
import { Button } from "@/components/ui/button"
import { useMenuCategories } from "@/features/merchant-menu-categories/hooks/useMenuCategories"

export interface CategorySelectProps {
  id: string
  label: string
  /** Mã danh mục dạng chữ; rỗng là không có danh mục. */
  value: string
  onValueChange: (value: string) => void
  onBlur?: () => void
  error?: string
  disabled?: boolean
  ref?: ComponentProps<"select">["ref"]
}

/** Ô chọn danh mục của món. Tải lỗi thì ô khóa và giữ nguyên lựa chọn, nơi dùng vẫn làm tiếp được việc khác. */
export function CategorySelect({ id, label, value, onValueChange, onBlur, error, disabled, ref }: CategorySelectProps) {
  const { data: categories, isError, isFetching, refetch } = useMenuCategories()
  const failed = categories === undefined && isError
  const missing = value !== "" && !categories?.some((category) => String(category.id) === value)

  return (
    <div className="flex flex-col gap-2">
      <FieldFrame id={id} label={label} error={error ?? (failed ? "Chưa tải được danh mục." : undefined)}>
        {(aria) => (
          <select
            {...aria}
            ref={ref}
            value={value}
            onChange={(event) => onValueChange(event.target.value)}
            onBlur={onBlur}
            disabled={disabled || categories === undefined}
            // Cùng kiểu với Input.
            className="h-11 w-full min-w-0 rounded-control border border-input bg-surface px-3 text-base leading-6 text-foreground transition-colors disabled:cursor-not-allowed disabled:bg-muted disabled:text-foreground-muted aria-invalid:border-destructive focus-visible:outline-ring-field"
          >
            {missing ? <option value={value}>{categories ? "Danh mục không còn nữa" : "Danh mục đang chọn"}</option> : null}
            <option value="">Chưa có danh mục</option>
            {categories?.map((category) => (
              <option key={category.id} value={category.id}>
                {category.name}
              </option>
            ))}
          </select>
        )}
      </FieldFrame>
      {failed ? (
        <Button variant="outline" size="sm" type="button" className="self-start" disabled={isFetching} onClick={() => void refetch()}>
          Thử lại
        </Button>
      ) : null}
    </div>
  )
}
