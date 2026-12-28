import { ChevronLeft, SearchX } from "lucide-react"
import { useRef, type ReactNode } from "react"
import { Link, useParams, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { StatusBadge } from "@/components/StatusBadge"
import { Skeleton } from "@/components/ui/skeleton"
import { adminRestaurantsPath, parseAdminRestaurantId, parseAdminRestaurantsParams } from "@/features/admin-restaurants/adminRestaurantsParams"
import { DecisionCard } from "@/features/admin-restaurants/components/DecisionCard"
import { DocumentItem } from "@/features/admin-restaurants/components/DocumentItem"
import { ReviewDialog } from "@/features/admin-restaurants/components/ReviewDialog"
import { useAdminRestaurant } from "@/features/admin-restaurants/hooks/useAdminRestaurant"
import { useReview } from "@/features/admin-restaurants/hooks/useReview"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import { DOCUMENT_TYPES, documentRows } from "@/features/merchant-restaurant/profileRules"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"
import { formatDateTime, formatMoney } from "@/lib/format"

/** `/quan-tri/nha-hang/:id` (018): giấy tờ, thông tin và quyết định của một hồ sơ, xem được ở mọi trạng thái. */
export function AdminRestaurantPage() {
  const { id: rawId } = useParams()
  const id = parseAdminRestaurantId(rawId)
  const [searchParams] = useSearchParams()
  const { tab, page } = parseAdminRestaurantsParams(searchParams)
  const query = useAdminRestaurant(id)
  const missing = id === null || (query.error instanceof ApiError && query.error.status === 404)

  return (
    <section className="flex flex-col gap-6">
      <Link
        to={adminRestaurantsPath(tab, page)}
        className="inline-flex items-center gap-1.5 self-start text-base leading-6 text-foreground-muted hover:text-foreground hover:underline"
      >
        <ChevronLeft className="size-5" aria-hidden="true" />
        Quay lại Nhà hàng
      </Link>
      {missing ? (
        <div className="rounded-card border border-border bg-surface">
          <h1 className="sr-only">Không tìm thấy quán</h1>
          <EmptyState icon={SearchX} title="Không tìm thấy quán này" />
        </div>
      ) : query.data ? (
        <RestaurantReview key={query.data.id} restaurant={query.data} refreshFailed={query.isError} />
      ) : query.errorUpdateCount > 0 ? (
        <LoadError error={query.error} onRetry={() => void query.refetch()} />
      ) : (
        <ReviewSkeleton />
      )}
    </section>
  )
}

function RestaurantReview({ restaurant, refreshFailed }: { restaurant: RestaurantView; refreshFailed: boolean }) {
  const noticeRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const review = useReview({ restaurant, noticeRef, headingRef })
  return (
    <>
      <div className="flex items-start justify-between gap-6">
        <div className="flex min-w-0 flex-col gap-1">
          <div className="flex min-w-0 flex-wrap items-center gap-3">
            <h1 ref={headingRef} tabIndex={-1} className="text-3xl leading-9 font-bold tracking-tight wrap-anywhere outline-none">
              {restaurant.name}
            </h1>
            <StatusBadge domain="approval" value={restaurant.approvalStatus} />
          </div>
          <p className="text-base leading-6 text-foreground-muted tabular-nums">Khai hồ sơ lúc {formatDateTime(restaurant.submittedAt)}</p>
        </div>
        <p role="status" className="shrink-0 pt-2 text-sm leading-5 text-foreground-muted">
          {refreshFailed ? "Chưa cập nhật được hồ sơ, sẽ tự thử lại." : null}
        </p>
      </div>
      {review.notice ? <NoticeAlert notice={review.notice} onClose={review.closeNotice} ref={noticeRef} /> : null}
      <div className="grid grid-cols-[minmax(0,2fr)_minmax(0,1fr)] gap-6">
        <section aria-label="Giấy tờ" className="rounded-card border border-border bg-surface">
          <h2 className="border-b border-border px-6 py-5 text-xl leading-7 font-semibold">Giấy tờ</h2>
          <ul className="divide-y divide-border px-6">
            {DOCUMENT_TYPES.flatMap((type) => documentRows(restaurant.documents, type)).map((document) => (
              <li key={document.id} className="py-6">
                <DocumentItem restaurant={restaurant} document={document} review={review} detailed />
              </li>
            ))}
          </ul>
        </section>
        <InfoCard restaurant={restaurant} />
      </div>
      <DecisionCard restaurant={restaurant} review={review} />
      <ReviewDialog review={review} />
    </>
  )
}

function InfoCard({ restaurant }: { restaurant: RestaurantView }) {
  const cuisines = [...restaurant.cuisines].sort((a, b) => a.position - b.position).map((cuisine) => cuisine.name)
  return (
    <section aria-label="Thông tin quán" className="flex flex-col gap-5 rounded-card border border-border bg-surface px-6 pt-5 pb-6">
      <h2 className="text-xl leading-7 font-semibold">Thông tin quán</h2>
      <dl className="flex flex-col gap-4">
        <Info label="Số điện thoại">{restaurant.phone}</Info>
        <Info label="Địa chỉ">{[restaurant.street, restaurant.ward, restaurant.province].join(", ")}</Info>
        <Info label="Phí giao">{formatMoney(restaurant.deliveryFee)}</Info>
        <Info label="Loại hình">{cuisines.join(", ")}</Info>
        <Info label="Mô tả">
          {restaurant.description ? (
            <span className="whitespace-pre-line">{restaurant.description}</span>
          ) : (
            <span className="text-foreground-muted">Chưa có mô tả</span>
          )}
        </Info>
      </dl>
    </section>
  )
}

function Info({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-0.5 text-base leading-6">
      <dt className="text-sm leading-5 text-foreground-muted">{label}</dt>
      <dd className="wrap-anywhere">{children}</dd>
    </div>
  )
}

function LoadError({ error, onRetry }: { error: Error | null; onRetry: () => void }) {
  const apiError = error ? normalizeAxiosError(error) : undefined
  return (
    <div className="rounded-card border border-border bg-surface">
      <h1 className="sr-only">Hồ sơ quán</h1>
      <ErrorState
        title="Không tải được hồ sơ"
        message={apiError ? commerceErrorMessage(apiError, "browse") : "Đang thử tải lại hồ sơ"}
        traceId={apiError?.traceId}
        onRetry={onRetry}
        className="max-w-md items-center py-10 text-center"
      />
    </div>
  )
}

function ReviewSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải hồ sơ" className="flex flex-col gap-6">
      <div className="flex flex-col gap-2">
        <Skeleton className="h-9 w-80" />
        <Skeleton className="h-6 w-56" />
      </div>
      <div className="grid grid-cols-[minmax(0,2fr)_minmax(0,1fr)] items-start gap-6">
        <Skeleton className="h-96 rounded-card" />
        <Skeleton className="h-96 rounded-card" />
      </div>
      <Skeleton className="h-28 rounded-card" />
    </div>
  )
}
