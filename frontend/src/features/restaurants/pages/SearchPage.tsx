import type { ReactNode } from "react"
import { Search, SearchX } from "lucide-react"
import { Link, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Pagination } from "@/components/Pagination"
import { RestaurantCard } from "@/components/RestaurantCard"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { Tabs, TabsContent, TabsList, TabsTrigger } from "@/components/ui/tabs"
import type { Page, RestaurantSummary } from "@/features/restaurants/api/types"
import { DishHitRow } from "@/features/restaurants/components/DishHitRow"
import { SearchFilters, type FilterValue } from "@/features/restaurants/components/SearchFilters"
import { useCuisineTypes } from "@/features/restaurants/hooks/useCuisineTypes"
import {
  SEARCH_DISH_PAGE_SIZE,
  SEARCH_RESTAURANT_PAGE_SIZE,
  useSearchResults,
} from "@/features/restaurants/hooks/useSearchResults"
import {
  CUISINE_PENDING,
  applySearchChange,
  parseSearchParams,
  resolveCuisine,
  toSearchSearch,
  type SearchParams,
  type SearchTab,
} from "@/features/restaurants/searchParams"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"
import { restaurantLogoUrl } from "@/lib/imageUrls"

/**
 * Trang tìm kiếm `/tim-kiem` (ảnh 02; FR-004, FR-008, FR-009, FR-015, FR-016; US1 kịch bản 6–11).
 * Không có `q` hợp lệ → lời nhắc, không gọi server. Hai tab "Quán"/"Món" có số; bộ lọc bên trái 260px.
 * Lỗi `400` tại `q` hiện dưới ô tìm kiếm ở thanh trên (SearchBox đọc từ bộ nhớ truy vấn).
 */
export function SearchPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const parsed = parseSearchParams(searchParams)
  const cuisineTypes = useCuisineTypes()
  // Danh sách loại hình lỗi → coi `loai` như không khớp (bỏ qua), để trang không đứng "chờ" mãi.
  const resolved = resolveCuisine(parsed.cuisine, cuisineTypes.isError ? [] : cuisineTypes.data)
  const pending = resolved === CUISINE_PENDING
  const params: SearchParams = { ...parsed, cuisine: pending ? null : resolved }
  const { restaurants, dishes } = useSearchResults(params, params.q !== null && !pending)

  function update(change: Partial<SearchParams>) {
    setSearchParams(toSearchSearch(applySearchChange(params, change)))
  }

  function changePage(page: number) {
    update({ page })
    window.scrollTo({ top: 0 })
  }

  if (params.q === null) {
    return (
      <section className="flex flex-col gap-4">
        <h1 className="text-3xl leading-9 font-semibold">Tìm kiếm</h1>
        <div className="rounded-card border border-border bg-surface">
          <EmptyState
            icon={Search}
            title="Nhập từ khóa để tìm quán hoặc món"
            description="Gõ ít nhất 2 ký tự vào ô tìm kiếm ở thanh trên rồi bấm “Tìm kiếm”."
          />
        </div>
      </section>
    )
  }

  const filters: FilterValue = { cuisine: params.cuisine, minPrice: params.minPrice, maxPrice: params.maxPrice }
  const hasFilters = filters.cuisine !== null || filters.minPrice !== null || filters.maxPrice !== null
  const clearFilters = () => update({ cuisine: null, minPrice: null, maxPrice: null })
  const serverErrors = {
    ...fieldErrorsOf(dishes.error),
    ...fieldErrorsOf(restaurants.error),
  }
  const restaurantCount = !pending && restaurants.data ? restaurants.data.totalElements : null
  const dishCount = !pending && dishes.data ? dishes.data.totalElements : null

  return (
    <section className="flex flex-col gap-6">
      <div>
        <h1 className="text-3xl leading-9 font-semibold break-words">Kết quả cho “{params.q}”</h1>
        <p className="mt-1 h-6 text-base leading-6 text-foreground-muted">
          {restaurantCount !== null && dishCount !== null ? `${restaurantCount} quán · ${dishCount} món` : ""}
        </p>
      </div>

      <div className="grid grid-cols-[260px_1fr] items-start gap-6">
        <SearchFilters
          types={cuisineTypes.data}
          typesError={cuisineTypes.isError && !cuisineTypes.data}
          onRetryTypes={() => void cuisineTypes.refetch()}
          value={filters}
          serverErrors={serverErrors}
          onApply={(next) => update(next)}
          onClear={clearFilters}
        />

        <Tabs value={params.tab} onValueChange={(tab) => update({ tab: tab as SearchTab })}>
          <TabsList aria-label="Loại kết quả">
            <TabsTrigger value="quan">Quán{restaurantCount !== null ? ` (${restaurantCount})` : ""}</TabsTrigger>
            <TabsTrigger value="mon">Món{dishCount !== null ? ` (${dishCount})` : ""}</TabsTrigger>
          </TabsList>

          <TabsContent value="quan">
            <ResultState
              query={restaurants}
              pending={pending}
              page={params.page}
              skeleton={<TileSkeleton />}
              empty={
                <NoResult kind="quán" q={params.q} hasFilters={hasFilters} onClearFilters={clearFilters} />
              }
              onFirstPage={() => update({ page: 1 })}
              render={(data) => (
                <>
                  <ul className="grid grid-cols-3 gap-4" aria-busy={restaurants.isPlaceholderData || undefined}>
                    {data.content.map((restaurant) => (
                      <li key={restaurant.id}>
                        <RestaurantTileLink restaurant={restaurant} />
                      </li>
                    ))}
                  </ul>
                  <Pagination page={params.page} totalPages={data.totalPages} onPageChange={changePage} className="mt-6" />
                </>
              )}
            />
          </TabsContent>

          <TabsContent value="mon">
            <ResultState
              query={dishes}
              pending={pending}
              page={params.page}
              skeleton={<RowSkeleton />}
              empty={<NoResult kind="món" q={params.q} hasFilters={hasFilters} onClearFilters={clearFilters} />}
              onFirstPage={() => update({ page: 1 })}
              render={(data) => (
                <>
                  <ul className="flex flex-col gap-2" aria-busy={dishes.isPlaceholderData || undefined}>
                    {data.content.map((dish) => (
                      <li key={dish.id}>
                        <DishHitRow dish={dish} />
                      </li>
                    ))}
                  </ul>
                  <Pagination page={params.page} totalPages={data.totalPages} onPageChange={changePage} className="mt-6" />
                </>
              )}
            />
          </TabsContent>
        </Tabs>
      </div>
    </section>
  )
}

function fieldErrorsOf(error: unknown): Record<string, string> {
  return error instanceof ApiError && error.status === 400 ? error.fieldErrors : {}
}

interface ResultQuery<T> {
  data: Page<T> | undefined
  error: unknown
  isError: boolean
  isPending: boolean
  refetch: () => unknown
}

/** Bốn trạng thái của một tab: khung xương, lỗi, rỗng (kể cả trang vượt số trang), có dữ liệu. */
function ResultState<T>({
  query,
  pending,
  page,
  skeleton,
  empty,
  onFirstPage,
  render,
}: {
  query: ResultQuery<T>
  pending: boolean
  page: number
  skeleton: ReactNode
  empty: ReactNode
  onFirstPage: () => void
  render: (data: Page<T>) => ReactNode
}) {
  if (query.isError && !query.data) {
    const error = query.error instanceof ApiError ? query.error : undefined
    if (error?.status === 400) {
      return (
        <Panel>
          <EmptyState
            icon={SearchX}
            title="Từ khóa hoặc bộ lọc chưa hợp lệ"
            description="Sửa lại theo thông báo ở ô tìm kiếm hoặc bộ lọc rồi thử lại."
          />
        </Panel>
      )
    }
    return (
      <Panel>
        <ErrorState
          title="Không tải được kết quả"
          message={error ? commerceErrorMessage(error, "browse") : "Không tải được kết quả, vui lòng thử lại"}
          traceId={error?.traceId}
          onRetry={() => void query.refetch()}
          className="max-w-md items-center py-10 text-center"
        />
      </Panel>
    )
  }
  if (pending || query.isPending || !query.data) return <>{skeleton}</>
  const data = query.data
  if (data.content.length === 0) {
    if (page > 1 && data.totalElements > 0) {
      return (
        <Panel>
          <EmptyState
            icon={SearchX}
            title="Không có trang này"
            description={`Kết quả chỉ có ${data.totalPages} trang.`}
            action={<Button onClick={onFirstPage}>Về trang 1</Button>}
          />
        </Panel>
      )
    }
    return <>{empty}</>
  }
  return <>{render(data)}</>
}

function Panel({ children }: { children: ReactNode }) {
  return <div className="rounded-card border border-border bg-surface">{children}</div>
}

function NoResult({
  kind,
  q,
  hasFilters,
  onClearFilters,
}: {
  kind: "quán" | "món"
  q: string
  hasFilters: boolean
  onClearFilters: () => void
}) {
  return (
    <Panel>
      <EmptyState
        icon={SearchX}
        title={`Không tìm thấy ${kind} nào cho “${q}”`}
        description="Thử đổi từ khóa hoặc bỏ bớt bộ lọc."
        action={
          hasFilters ? (
            <Button variant="outline" onClick={onClearFilters}>
              Xóa bộ lọc
            </Button>
          ) : undefined
        }
      />
    </Panel>
  )
}

function RestaurantTileLink({ restaurant }: { restaurant: RestaurantSummary }) {
  return (
    <Link
      to={`/quan/${restaurant.id}`}
      className="group block h-full rounded-card focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
    >
      <RestaurantCard
        variant="tile"
        name={restaurant.name}
        categories={restaurant.cuisines.map((item) => item.name)}
        rating={restaurant.ratingCount > 0 ? { score: restaurant.ratingAvg, count: restaurant.ratingCount } : null}
        deliveryFee={restaurant.deliveryFee}
        operatingStatus={restaurant.operatingStatus}
        imageUrl={restaurant.hasLogo ? restaurantLogoUrl(restaurant.id) : undefined}
        className="transition-colors group-hover:border-input"
      />
    </Link>
  )
}

function TileSkeleton() {
  return (
    <ul className="grid grid-cols-3 gap-4" aria-busy="true" aria-label="Đang tải quán">
      {Array.from({ length: SEARCH_RESTAURANT_PAGE_SIZE }, (_, index) => (
        <li key={index} className="overflow-hidden rounded-card border border-border bg-surface">
          <Skeleton className="aspect-video rounded-none" />
          <div className="flex flex-col gap-2 p-3">
            <Skeleton className="h-5 w-3/4" />
            <Skeleton className="h-4 w-1/2" />
            <Skeleton className="h-4 w-2/3" />
          </div>
        </li>
      ))}
    </ul>
  )
}

function RowSkeleton() {
  return (
    <ul className="flex flex-col gap-2" aria-busy="true" aria-label="Đang tải món">
      {Array.from({ length: SEARCH_DISH_PAGE_SIZE }, (_, index) => (
        <li key={index} className="flex items-center gap-4 rounded-card border border-border bg-surface p-3">
          <Skeleton className="size-18 shrink-0 rounded-control" />
          <div className="flex flex-1 flex-col gap-2">
            <Skeleton className="h-5 w-1/2" />
            <Skeleton className="h-4 w-1/3" />
          </div>
          <Skeleton className="h-6 w-20" />
        </li>
      ))}
    </ul>
  )
}
