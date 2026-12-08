import { useCallback, useId, useState, useSyncExternalStore, type FormEvent } from "react"
import { useQueryClient } from "@tanstack/react-query"
import { Search, X } from "lucide-react"
import { useLocation, useNavigate } from "react-router"
import { Button } from "@/components/ui/button"
import {
  KEYWORD_MAX,
  KEYWORD_MIN,
  applySearchChange,
  keywordLength,
  normalizeKeyword,
  parseSearchParams,
  toSearchSearch,
} from "@/features/restaurants/searchParams"
import { ApiError } from "@/lib/errors"
import { cn } from "@/lib/utils"

export interface SearchBoxProps {
  /** `hero`: ô lớn ở phần đầu trang chủ; `header`: ô ở giữa thanh trên. */
  size: "hero" | "header"
  className?: string
}

/**
 * Lỗi `400` của server tại `q` từ các truy vấn tìm kiếm đang hiển thị (T031): ô tìm kiếm nằm ở thanh trên,
 * tách khỏi trang kết quả, nên đọc thẳng bộ nhớ truy vấn thay vì truyền qua props.
 */
function useServerKeywordError(): string | undefined {
  const cache = useQueryClient().getQueryCache()
  const subscribe = useCallback((onChange: () => void) => cache.subscribe(onChange), [cache])
  const read = useCallback(() => {
    for (const query of cache.findAll({ queryKey: ["search"], type: "active" })) {
      const error = query.state.error
      if (error instanceof ApiError && error.fieldErrors.q) return error.fieldErrors.q
    }
    return undefined
  }, [cache])
  return useSyncExternalStore(subscribe, read, read)
}

/**
 * Ô tìm kiếm quán và món (FR-002, FR-015). Gửi khi bấm "Tìm kiếm" hoặc Enter, không theo từng phím.
 * Độ dài 2–150 do `isValidKeyword` quyết (đếm theo điểm mã), nên ô nhập KHÔNG đặt `maxLength` của HTML.
 * Ở `/tim-kiem`: hiện sẵn `q`, tìm lại giữ bộ lọc và tab, về trang 1.
 */
export function SearchBox({ size, className }: SearchBoxProps) {
  const location = useLocation()
  const navigate = useNavigate()
  const onSearchPage = location.pathname === "/tim-kiem"
  const current = onSearchPage ? parseSearchParams(new URLSearchParams(location.search)) : null
  const urlKeyword = current?.q ?? ""

  // Giữ chữ đang gõ; khi `q` trên URL đổi (điều hướng, nút lùi) thì nạp lại chữ theo URL.
  const [syncedKeyword, setSyncedKeyword] = useState(urlKeyword)
  const [text, setText] = useState(urlKeyword)
  const [error, setError] = useState<string | null>(null)
  if (syncedKeyword !== urlKeyword) {
    setSyncedKeyword(urlKeyword)
    setText(urlKeyword)
    setError(null)
  }

  const serverError = useServerKeywordError()
  const shownError = error ?? (onSearchPage ? serverError : undefined) ?? null
  const errorId = useId()
  const hero = size === "hero"

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const keyword = normalizeKeyword(text)
    const length = keywordLength(keyword)
    if (length < KEYWORD_MIN) {
      setError("Nhập ít nhất 2 ký tự")
      return
    }
    if (length > KEYWORD_MAX) {
      setError("Từ khóa tối đa 150 ký tự")
      return
    }
    setError(null)
    const next = current
      ? applySearchChange(current, { q: keyword })
      : { q: keyword, cuisine: null, minPrice: null, maxPrice: null, tab: "quan" as const, page: 1 }
    navigate({ pathname: "/tim-kiem", search: `?${toSearchSearch(next).toString()}` })
  }

  return (
    <form role="search" onSubmit={submit} className={cn("relative flex w-full flex-col gap-1", className)} noValidate>
      <div className="flex w-full items-center gap-2">
        <div className="relative min-w-0 flex-1">
          <Search
            className={cn(
              "pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-foreground-muted",
              hero ? "size-5" : "size-4"
            )}
            aria-hidden="true"
          />
          <input
            type="search"
            value={text}
            onChange={(event) => {
              setText(event.target.value)
              if (error) setError(null)
            }}
            placeholder="Tìm quán hoặc món ăn"
            aria-label="Từ khóa tìm quán hoặc món"
            aria-invalid={shownError ? true : undefined}
            aria-describedby={shownError ? errorId : undefined}
            className={cn(
              "w-full rounded-control border border-input bg-surface pr-10 text-foreground placeholder:text-placeholder focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-ring-field aria-invalid:border-destructive [&::-webkit-search-cancel-button]:hidden",
              hero ? "h-12 pl-10 text-base leading-6" : "h-11 pl-9 text-base leading-6"
            )}
          />
          {text ? (
            <button
              type="button"
              aria-label="Xóa từ khóa"
              onClick={() => {
                setText("")
                setError(null)
              }}
              className="absolute top-1/2 right-1 inline-flex size-8 -translate-y-1/2 items-center justify-center rounded-control text-foreground-muted hover:bg-muted hover:text-foreground focus-visible:outline-2 focus-visible:outline-ring"
            >
              <X className="size-4" aria-hidden="true" />
            </button>
          ) : null}
        </div>
        {/* Ở thanh trên nút là nút viền: hành động chính của màn hình thuộc về nội dung trang (quy luật 11.4). */}
        <Button type="submit" size={hero ? "lg" : "default"} variant={hero ? "default" : "outline"}>
          Tìm kiếm
        </Button>
      </div>
      {shownError ? (
        <p
          id={errorId}
          role="alert"
          className={cn(
            "text-sm leading-5 text-destructive",
            // Thanh trên cao cố định: lỗi nổi ngay dưới ô, không đẩy thanh trên cao thêm.
            !hero && "absolute top-full left-0 z-10 mt-1 rounded-control border border-border bg-surface px-3 py-1.5 shadow-dialog"
          )}
        >
          {shownError}
        </p>
      ) : null}
    </form>
  )
}
