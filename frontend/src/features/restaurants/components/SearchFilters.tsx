import { useId, useState, type FormEvent } from "react"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { Skeleton } from "@/components/ui/skeleton"
import type { CuisineType } from "@/features/restaurants/api/types"
import { parsePriceInput } from "@/features/restaurants/searchParams"

export interface FilterValue {
  cuisine: string | null
  minPrice: number | null
  maxPrice: number | null
}

export interface SearchFiltersProps {
  /** Loại hình theo thứ tự server; `undefined` khi chưa tải. */
  types: readonly CuisineType[] | undefined
  /** Không tải được danh sách loại hình: hiện lỗi kèm "Thử lại" thay cho khung xương. */
  typesError?: boolean
  onRetryTypes?: () => void
  /** Bộ lọc đang áp dụng (đọc từ URL, loại hình đã qua `resolveCuisine`). */
  value: FilterValue
  /** `errors[]` của server theo trường `cuisine`, `minPrice`, `maxPrice`. */
  serverErrors?: Record<string, string>
  onApply: (next: FilterValue) => void
  onClear: () => void
}

const INVALID_PRICE = "Nhập số nguyên từ 0, tối đa 18 chữ số"
const MAX_BELOW_MIN = "Giá cao nhất không được nhỏ hơn giá thấp nhất"

function priceText(value: number | null): string {
  return value === null ? "" : String(value)
}

/**
 * Khung "Bộ lọc" ở trang tìm kiếm (ảnh 02, FR-015; US1 kịch bản 7, 11): loại hình (nút tròn), khoảng giá món, "Áp dụng".
 * Kiểm ở giao diện trước khi gửi; lỗi của server hiện tại đúng ô.
 */
export function SearchFilters({
  types,
  typesError = false,
  onRetryTypes,
  value,
  serverErrors = {},
  onApply,
  onClear,
}: SearchFiltersProps) {
  const [synced, setSynced] = useState(value)
  const [cuisine, setCuisine] = useState(value.cuisine)
  const [minText, setMinText] = useState(priceText(value.minPrice))
  const [maxText, setMaxText] = useState(priceText(value.maxPrice))
  const [errors, setErrors] = useState<{ minPrice?: string; maxPrice?: string }>({})
  // Bộ lọc trên URL đổi (Xóa bộ lọc, nút lùi) → nạp lại ô theo URL.
  if (
    synced.cuisine !== value.cuisine ||
    synced.minPrice !== value.minPrice ||
    synced.maxPrice !== value.maxPrice
  ) {
    setSynced(value)
    setCuisine(value.cuisine)
    setMinText(priceText(value.minPrice))
    setMaxText(priceText(value.maxPrice))
    setErrors({})
  }

  const baseId = useId()
  const hasFilters = value.cuisine !== null || value.minPrice !== null || value.maxPrice !== null
  const minError = errors.minPrice ?? serverErrors.minPrice
  const maxError = errors.maxPrice ?? serverErrors.maxPrice
  const cuisineError = serverErrors.cuisine

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const min = parsePriceInput(minText)
    const max = parsePriceInput(maxText)
    const next: { minPrice?: string; maxPrice?: string } = {}
    if (!min.ok) next.minPrice = INVALID_PRICE
    if (!max.ok) next.maxPrice = INVALID_PRICE
    if (min.ok && max.ok && min.value !== null && max.value !== null && max.value < min.value) {
      next.maxPrice = MAX_BELOW_MIN
    }
    setErrors(next)
    if (next.minPrice || next.maxPrice || !min.ok || !max.ok) return
    onApply({ cuisine, minPrice: min.value, maxPrice: max.value })
  }

  return (
    <form
      onSubmit={apply}
      noValidate
      aria-label="Bộ lọc"
      className="flex flex-col gap-4 rounded-card border border-border bg-surface p-4"
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="text-lg leading-7 font-semibold">Bộ lọc</h2>
        {hasFilters ? (
          <button
            type="button"
            onClick={onClear}
            className="rounded-control text-sm leading-5 font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring"
          >
            Xóa bộ lọc
          </button>
        ) : null}
      </div>

      {/* Đường kẻ đặt ở khối bọc: kẻ trên `fieldset` sẽ chạy ngang qua chữ của `legend`. */}
      <div className="border-t border-border pt-4">
        <fieldset className="flex flex-col gap-2" aria-describedby={cuisineError ? `${baseId}-cuisine` : undefined}>
          <legend className="mb-2 text-base leading-6 font-semibold">Loại hình</legend>
          {types ? (
            <div className="flex flex-col gap-1">
              <RadioRow name={`${baseId}-loai`} label="Tất cả" checked={cuisine === null} onSelect={() => setCuisine(null)} />
              {types.map((type) => (
                <RadioRow
                  key={type.id}
                  name={`${baseId}-loai`}
                  label={type.name}
                  checked={cuisine === type.slug}
                  onSelect={() => setCuisine(type.slug)}
                />
              ))}
            </div>
          ) : typesError ? (
            <div role="alert" className="flex flex-col items-start gap-2 text-sm leading-5 text-foreground-muted">
              <span>Không tải được danh sách loại hình.</span>
              {onRetryTypes ? (
                <Button type="button" variant="outline" size="sm" onClick={onRetryTypes}>
                  Thử lại
                </Button>
              ) : null}
            </div>
          ) : (
            <div className="flex flex-col gap-2" aria-busy="true" aria-label="Đang tải loại hình">
              {Array.from({ length: 6 }, (_, index) => (
                <Skeleton key={index} className="h-6 w-3/4" />
              ))}
            </div>
          )}
          {cuisineError ? (
            <p id={`${baseId}-cuisine`} className="text-sm leading-5 text-destructive">
              {cuisineError}
            </p>
          ) : null}
        </fieldset>
      </div>

      <div className="border-t border-border pt-4">
        <fieldset className="flex flex-col gap-2">
          <legend className="mb-2 text-base leading-6 font-semibold">Khoảng giá món</legend>
          <div className="grid grid-cols-2 gap-2">
            <PriceInput id={`${baseId}-tu`} label="Từ (đồng)" value={minText} onChange={setMinText} invalid={!!minError} />
            <PriceInput id={`${baseId}-den`} label="Đến (đồng)" value={maxText} onChange={setMaxText} invalid={!!maxError} />
          </div>
          {/* Câu lỗi trải hết bề ngang dưới hai ô (cột hẹp làm câu xuống nhiều dòng). */}
          {minError ? (
            <p id={`${baseId}-tu-loi`} className="text-sm leading-5 text-destructive">
              Ô “Từ”: {minError}
            </p>
          ) : null}
          {maxError ? (
            <p id={`${baseId}-den-loi`} className="text-sm leading-5 text-destructive">
              {maxError === MAX_BELOW_MIN ? maxError : `Ô “Đến”: ${maxError}`}
            </p>
          ) : null}
          <p className="text-xs leading-4 text-foreground-muted">Chỉ hiện quán có món trong khoảng này</p>
        </fieldset>
      </div>

      <Button type="submit" className="w-full">
        Áp dụng
      </Button>
    </form>
  )
}

function RadioRow({ name, label, checked, onSelect }: { name: string; label: string; checked: boolean; onSelect: () => void }) {
  return (
    <label className="flex min-h-8 cursor-pointer items-center gap-2 text-sm leading-5 text-foreground">
      <input type="radio" name={name} checked={checked} onChange={onSelect} className="size-4 accent-action" />
      <span>{label}</span>
    </label>
  )
}

function PriceInput({
  id,
  label,
  value,
  onChange,
  invalid,
}: {
  id: string
  label: string
  value: string
  onChange: (text: string) => void
  /** Có lỗi: câu lỗi nằm ở `${id}-loi` dưới cặp ô. */
  invalid: boolean
}) {
  return (
    <div className="flex min-w-0 flex-col gap-1">
      <label htmlFor={id} className="text-sm leading-5 font-medium">
        {label}
      </label>
      <Input
        id={id}
        inputMode="numeric"
        value={value}
        onChange={(event) => onChange(event.target.value)}
        aria-invalid={invalid || undefined}
        aria-describedby={invalid ? `${id}-loi` : undefined}
        className="h-10 px-2 tabular-nums"
      />
    </div>
  )
}
