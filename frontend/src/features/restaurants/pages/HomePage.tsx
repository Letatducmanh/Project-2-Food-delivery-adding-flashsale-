import { useRef } from "react"
import { Store } from "lucide-react"
import { Link, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Pagination } from "@/components/Pagination"
import { RestaurantCard } from "@/components/RestaurantCard"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { FlashSaleStrip } from "@/features/flash-sale/components/FlashSaleStrip"
import type { RestaurantSummary } from "@/features/restaurants/api/types"
import { CuisineChips } from "@/features/restaurants/components/CuisineChips"
import { SearchBox } from "@/features/restaurants/components/SearchBox"
import { useCuisineTypes } from "@/features/restaurants/hooks/useCuisineTypes"
import { HOME_PAGE_SIZE, useRestaurants } from "@/features/restaurants/hooks/useRestaurants"
import {
  CUISINE_PENDING,
  applyHomeChange,
  parseHomeParams,
  resolveCuisine,
  toHomeSearch,
  type HomeParams,
} from "@/features/restaurants/searchParams"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"
import { restaurantLogoUrl } from "@/lib/imageUrls"

/**
 * Trang chủ `/` (ảnh 01, D111, D112; FR-004, FR-006, FR-008, FR-009, FR-013, FR-014, FR-038).
 * Phần đầu có ô tìm kiếm lớn (không ảnh trang trí), chip loại hình, lưới 4 cột quán, phân trang.
 * `loai` trên URL đi qua `resolveCuisine`: lạ → tất cả; danh sách loại hình chưa tải → chưa gọi danh sách quán.
 */
export function HomePage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const params = parseHomeParams(searchParams)
  const cuisineTypes = useCuisineTypes()
  // Danh sách loại hình lỗi → coi `loai` như không khớp (bỏ qua), để trang không đứng "chờ" mãi.
  const resolved = resolveCuisine(params.cuisine, cuisineTypes.isError ? [] : cuisineTypes.data)
  const pending = resolved === CUISINE_PENDING
  const cuisine = pending ? null : resolved
  const restaurants = useRestaurants({ cuisine, page: params.page }, !pending)
  const listRef = useRef<HTMLElement>(null)

  function update(change: Partial<HomeParams>) {
    setSearchParams(toHomeSearch(applyHomeChange({ cuisine, page: params.page }, change)))
  }

  function changePage(page: number) {
    update({ page })
    listRef.current?.scrollIntoView({ block: "start" })
  }

  const data = restaurants.data
  const showSkeleton = pending || (restaurants.isPending && !restaurants.isError)

  return (
    <div className="flex flex-col gap-8">
      <section className="rounded-card border border-border bg-surface px-8 py-10">
        {/* Cỡ lớn nhất của thang chữ trong styles/theme.css là text-3xl. */}
        <h1 className="text-3xl leading-9 font-bold tracking-tight">Hôm nay bạn muốn ăn gì?</h1>
        <p className="mt-2 text-base leading-6 text-foreground-muted">
          Chọn quán, thêm món vào giỏ và đặt hàng. Thanh toán khi nhận hàng hoặc qua VNPay.
        </p>
        <SearchBox size="hero" className="mt-6 max-w-xl" />
      </section>

      <FlashSaleStrip />

      <section aria-labelledby="loai-hinh" className="flex flex-col gap-3">
        <h2 id="loai-hinh" className="text-xl leading-7 font-semibold">
          Loại hình
        </h2>
        <CuisineChips
          types={cuisineTypes.data}
          isLoading={cuisineTypes.isPending}
          isError={cuisineTypes.isError}
          onRetry={() => void cuisineTypes.refetch()}
          selected={cuisine}
          onSelect={(slug) => update({ cuisine: slug })}
        />
      </section>

      <section ref={listRef} aria-labelledby="danh-sach-quan" className="flex scroll-mt-4 flex-col gap-4">
        <div className="flex items-baseline justify-between gap-4">
          <h2 id="danh-sach-quan" className="text-xl leading-7 font-semibold">
            Quán trên DishDy{data && !showSkeleton ? ` · ${data.totalElements} quán` : ""}
          </h2>
          <p className="text-sm leading-5 text-foreground-muted">Quán đang mở xếp trước, rồi theo điểm đánh giá</p>
        </div>

        {restaurants.isError && !data ? (
          <div className="rounded-card border border-border bg-surface">
            <ErrorState
              title="Không tải được danh sách quán"
              message={
                restaurants.error instanceof ApiError
                  ? commerceErrorMessage(restaurants.error, "browse")
                  : "Không tải được danh sách quán, vui lòng thử lại"
              }
              traceId={restaurants.error instanceof ApiError ? restaurants.error.traceId : undefined}
              onRetry={() => void restaurants.refetch()}
              className="max-w-md items-center py-10 text-center"
            />
          </div>
        ) : showSkeleton || !data ? (
          <TileGridSkeleton />
        ) : data.content.length === 0 ? (
          <div className="rounded-card border border-border bg-surface">
            {params.page > 1 && data.totalElements > 0 ? (
              <EmptyState
                icon={Store}
                title="Không có trang này"
                description={`Danh sách chỉ có ${data.totalPages} trang.`}
                action={<Button onClick={() => update({ page: 1 })}>Về trang 1</Button>}
              />
            ) : cuisine ? (
              <EmptyState
                icon={Store}
                title="Chưa có quán nào thuộc loại hình này"
                action={<Button onClick={() => update({ cuisine: null })}>Xem tất cả</Button>}
              />
            ) : (
              <EmptyState icon={Store} title="Chưa có quán nào" />
            )}
          </div>
        ) : (
          <>
            <ul className="grid grid-cols-4 gap-4" aria-busy={restaurants.isPlaceholderData || undefined}>
              {data.content.map((restaurant) => (
                <li key={restaurant.id}>
                  <RestaurantTileLink restaurant={restaurant} />
                </li>
              ))}
            </ul>
            <Pagination page={params.page} totalPages={data.totalPages} onPageChange={changePage} className="mt-2" />
          </>
        )}
      </section>
    </div>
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

function TileGridSkeleton() {
  return (
    <ul className="grid grid-cols-4 gap-4" aria-busy="true" aria-label="Đang tải danh sách quán">
      {Array.from({ length: HOME_PAGE_SIZE }, (_, index) => (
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
