import { SearchX } from "lucide-react"
import { useRef } from "react"
import { useParams, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { StatusBadge } from "@/components/StatusBadge"
import { Skeleton } from "@/components/ui/skeleton"
import { adminDishesPath, parseAdminDishesParams } from "@/features/admin-dishes/adminDishesParams"
import type { AdminDishView } from "@/features/admin-dishes/api/types"
import { DishDecisionCard } from "@/features/admin-dishes/components/DishDecisionCard"
import { DishImage } from "@/features/admin-dishes/components/DishImage"
import { DishReviewDialog } from "@/features/admin-dishes/components/DishReviewDialog"
import { RequestBadge } from "@/features/admin-dishes/components/RequestBadge"
import { RestaurantDishesLink } from "@/features/admin-dishes/components/RestaurantDishesLink"
import { useAdminDish } from "@/features/admin-dishes/hooks/useAdminDish"
import { useDishReview } from "@/features/admin-dishes/hooks/useDishReview"
import { parseAdminId } from "@/features/admin-shared/adminParams"
import { BackLink, Info } from "@/features/admin-shared/components/DetailParts"
import { LoadError } from "@/features/admin-shared/components/QueueView"
import { ApiError } from "@/lib/errors"
import { formatDateTime, formatMoney } from "@/lib/format"

const COLUMNS = "grid grid-cols-[minmax(0,2fr)_minmax(0,3fr)] items-start gap-6"
const CARD = "rounded-card border border-border bg-surface"
const CARD_TITLE = "border-b border-border px-6 py-4 text-xl leading-7 font-semibold"

/** `/quan-tri/mon-an/:id` (018): ảnh, thông tin và quyết định của một món, xem được ở mọi trạng thái. */
export function AdminDishPage() {
  const id = parseAdminId(useParams().id)
  const [searchParams] = useSearchParams()
  const query = useAdminDish(id)
  const missing = id === null || (query.error instanceof ApiError && query.error.status === 404)

  return (
    <section className="flex flex-col gap-6">
      <BackLink to={adminDishesPath(parseAdminDishesParams(searchParams))}>Quay lại Món ăn</BackLink>
      {missing ? (
        <div className={CARD}>
          <h1 className="sr-only">Không tìm thấy món</h1>
          <EmptyState icon={SearchX} title="Không tìm thấy món này" description="Món có thể đã bị chủ quán xóa." />
        </div>
      ) : query.data ? (
        <DishDetail key={query.data.id} dish={query.data} refreshFailed={query.isError} />
      ) : query.errorUpdateCount > 0 ? (
        <LoadError heading="Món ăn" title="Không tải được món" retrying="Đang thử tải lại món" error={query.error} onRetry={() => void query.refetch()} />
      ) : (
        <DetailSkeleton />
      )}
    </section>
  )
}

function DishDetail({ dish, refreshFailed }: { dish: AdminDishView; refreshFailed: boolean }) {
  const noticeRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const review = useDishReview({ dish, noticeRef, headingRef })
  const { restaurant } = dish
  return (
    <>
      <div className="flex items-start justify-between gap-6">
        <div className="flex min-w-0 flex-col gap-2">
          <h1 ref={headingRef} tabIndex={-1} className="text-3xl leading-9 font-bold tracking-tight wrap-anywhere outline-none">
            {dish.name}
          </h1>
          <div className="flex flex-wrap items-center gap-3">
            <StatusBadge domain="approval" value={dish.approvalStatus} />
            <RequestBadge type={dish.requestType} />
            <p className="text-base leading-6 text-foreground-muted tabular-nums">Gửi lúc {formatDateTime(dish.submittedAt)}</p>
          </div>
        </div>
        <p role="status" className="shrink-0 pt-2 text-sm leading-5 text-foreground-muted">
          {refreshFailed ? "Chưa cập nhật được món, sẽ tự thử lại." : null}
        </p>
      </div>
      {review.notice ? <NoticeAlert notice={review.notice} onClose={review.closeNotice} ref={noticeRef} /> : null}
      <div className={COLUMNS}>
        <section aria-label="Ảnh món" className={CARD}>
          <h2 className={CARD_TITLE}>Ảnh món</h2>
          <div className="p-6">
            <DishImage dish={dish} />
          </div>
        </section>
        <div className="flex flex-col gap-6">
          <section aria-label="Thông tin món" className={CARD}>
            <h2 className={CARD_TITLE}>Thông tin món</h2>
            <dl className="flex flex-col gap-4 px-6 py-5">
              <Info label="Giá">
                <span className="text-xl leading-7 font-semibold tabular-nums">{formatMoney(dish.price)}</span>
              </Info>
              <Info label="Danh mục">{dish.categoryName ?? <span className="text-foreground-muted">Chưa có danh mục</span>}</Info>
              <Info label="Mô tả">
                {dish.description ? (
                  <span className="whitespace-pre-line">{dish.description}</span>
                ) : (
                  <span className="text-foreground-muted">Chưa có mô tả</span>
                )}
              </Info>
            </dl>
          </section>
          <section aria-label="Quán" className={CARD}>
            <h2 className={CARD_TITLE}>Quán</h2>
            <div className="flex flex-col gap-4 px-6 py-5">
              <p className="text-lg leading-7 font-semibold wrap-anywhere">{restaurant.name}</p>
              <dl className="flex flex-col gap-4">
                <Info label="Số điện thoại">{restaurant.phone}</Info>
                <Info label="Địa chỉ">{[restaurant.street, restaurant.ward, restaurant.province].join(", ")}</Info>
              </dl>
              <RestaurantDishesLink restaurantId={restaurant.id} />
            </div>
          </section>
        </div>
      </div>
      <DishDecisionCard dish={dish} review={review} />
      <DishReviewDialog review={review} />
    </>
  )
}

function DetailSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải món" className="flex flex-col gap-6">
      <div className="flex flex-col gap-2">
        <Skeleton className="h-9 w-80" />
        <Skeleton className="h-6 w-64" />
      </div>
      <div className={COLUMNS}>
        <Skeleton className="h-96 rounded-card" />
        <Skeleton className="h-96 rounded-card" />
      </div>
      <Skeleton className="h-24 rounded-card" />
    </div>
  )
}
