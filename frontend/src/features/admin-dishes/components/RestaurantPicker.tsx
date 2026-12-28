import { Search, Store } from "lucide-react"
import { useId, useState, type FormEvent } from "react"
import { Link } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { adminDishesPath } from "@/features/admin-dishes/adminDishesParams"
import { RefreshFailed } from "@/features/admin-dishes/components/RefreshFailed"
import { useRestaurantPicker } from "@/features/admin-dishes/hooks/useRestaurantDishes"
import { QueueView } from "@/features/admin-shared/components/QueueView"
import { TABLE_CELL, TABLE_HEAD } from "@/features/admin-shared/styles"
import { KEYWORD_MAX, KEYWORD_MIN, keywordLength, normalizeKeyword } from "@/features/restaurants/searchParams"

export interface RestaurantPickerProps {
  q: string | null
  page: number
  onSearch: (q: string | null) => void
  onPageChange: (page: number) => void
}

/** Bước đầu của "Món theo quán": tìm rồi chọn một quán. */
export function RestaurantPicker({ q, page, onSearch, onPageChange }: RestaurantPickerProps) {
  const list = useRestaurantPicker(q, page)
  return (
    <>
      {/* Từ khóa trên địa chỉ đổi (nút lùi, "Chọn quán khác") thì ô nhập lấy lại chữ theo địa chỉ. */}
      <SearchForm key={q ?? ""} initial={q ?? ""} onSearch={onSearch} />
      <RefreshFailed list={list} />
      <QueueView
        list={list}
        page={page}
        pagePath={(next) => adminDishesPath({ tab: "by-restaurant", q, page: next })}
        onPageChange={onPageChange}
        empty={<EmptyState icon={Store} title="Không tìm thấy quán nào" />}
      >
        {(data) => (
          <div className="overflow-hidden rounded-card border border-border bg-surface">
            <table className="w-full table-fixed text-left" aria-busy={list.isPlaceholder || undefined}>
              <thead className="bg-background">
                <tr>
                  <th scope="col" className={`w-[42%] ${TABLE_HEAD}`}>
                    Quán
                  </th>
                  <th scope="col" className={`w-[40%] ${TABLE_HEAD}`}>
                    Loại hình
                  </th>
                  <th scope="col" className={TABLE_HEAD}>
                    <span className="sr-only">Thao tác</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((restaurant) => (
                  <tr key={restaurant.id} className="border-t border-border">
                    <td className={TABLE_CELL}>
                      <span className="line-clamp-2 font-semibold wrap-anywhere" title={restaurant.name}>
                        {restaurant.name}
                      </span>
                    </td>
                    <td className={`${TABLE_CELL} text-foreground-muted`}>{restaurant.cuisines.map((cuisine) => cuisine.name).join(", ")}</td>
                    <td className={`${TABLE_CELL} text-right`}>
                      <Button asChild variant="outline">
                        <Link to={adminDishesPath({ tab: "by-restaurant", restaurant: restaurant.id, q })}>
                          <span>
                            Xem món <span className="sr-only">của {restaurant.name}</span>
                          </span>
                        </Link>
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </QueueView>
    </>
  )
}

function SearchForm({ initial, onSearch }: { initial: string; onSearch: (q: string | null) => void }) {
  const [text, setText] = useState(initial)
  const [error, setError] = useState<string | null>(null)
  const errorId = useId()

  function submit(event: FormEvent) {
    event.preventDefault()
    const keyword = normalizeKeyword(text)
    const length = keywordLength(keyword)
    if (length > 0 && length < KEYWORD_MIN) return setError("Nhập ít nhất 2 ký tự")
    if (length > KEYWORD_MAX) return setError("Từ khóa tối đa 150 ký tự")
    setError(null)
    onSearch(keyword || null)
  }

  return (
    <form role="search" onSubmit={submit} noValidate className="flex max-w-xl flex-col gap-1.5">
      <div className="flex items-center gap-3">
        <Input
          type="search"
          value={text}
          onChange={(event) => {
            setText(event.target.value)
            setError(null)
          }}
          placeholder="Tên quán"
          aria-label="Tìm theo tên quán"
          aria-invalid={error ? true : undefined}
          aria-describedby={error ? errorId : undefined}
        />
        <Button type="submit" variant="outline">
          <Search aria-hidden="true" />
          Tìm
        </Button>
      </div>
      {error ? (
        <p id={errorId} role="alert" className="text-sm leading-5 text-destructive">
          {error}
        </p>
      ) : null}
    </form>
  )
}
