import { ClipboardCheck, FileCheck } from "lucide-react"
import { useRef, type ReactNode } from "react"
import { Navigate, useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { Pagination } from "@/components/Pagination"
import { TabButton } from "@/components/TabButton"
import { Skeleton } from "@/components/ui/skeleton"
import { adminRestaurantsPath, parseAdminRestaurantsParams, type AdminRestaurantsTab } from "@/features/admin-restaurants/adminRestaurantsParams"
import { DocumentQueueList } from "@/features/admin-restaurants/components/DocumentQueueList"
import { ProfileQueueTable } from "@/features/admin-restaurants/components/ProfileQueueTable"
import { ReviewDialog } from "@/features/admin-restaurants/components/ReviewDialog"
import { useRestaurantQueueContext, type QueueList } from "@/features/admin-restaurants/hooks/useRestaurantQueue"
import { useReview } from "@/features/admin-restaurants/hooks/useReview"
import type { Page } from "@/features/restaurants/api/types"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

const INTRO: Record<AdminRestaurantsTab, string> = {
  profiles: "Hồ sơ khai trước nằm trên cùng.",
  documents: "Các quán này vẫn đang bán. Duyệt thì giấy mới thay giấy cũ.",
}

/** `/quan-tri/nha-hang` (018): hồ sơ chờ duyệt và giấy mới của quán đã duyệt. Thẻ và trang nằm trên địa chỉ. */
export function AdminRestaurantsPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { tab, page } = parseAdminRestaurantsParams(searchParams)
  const { profiles, documents } = useRestaurantQueueContext()
  const noticeRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const review = useReview({ noticeRef, headingRef })
  const refreshFailed = [profiles, documents].some((list) => list.isError && list.count !== undefined)

  function go(nextTab: AdminRestaurantsTab, nextPage = 1) {
    review.closeNotice()
    void navigate(adminRestaurantsPath(nextTab, nextPage))
    window.scrollTo({ top: 0 })
  }

  return (
    <section className="flex flex-col gap-6">
      <div className="flex items-start justify-between gap-6">
        <div className="flex flex-col gap-1">
          <h1 ref={headingRef} tabIndex={-1} className="text-3xl leading-9 font-bold tracking-tight outline-none">
            Nhà hàng
          </h1>
          <p className="text-base leading-6 text-foreground-muted">{INTRO[tab]}</p>
        </div>
        <p role="status" className="pt-2 text-sm leading-5 text-foreground-muted">
          {refreshFailed ? "Chưa cập nhật được danh sách, sẽ tự thử lại." : null}
        </p>
      </div>
      {review.notice ? <NoticeAlert notice={review.notice} onClose={review.closeNotice} ref={noticeRef} /> : null}
      <ul className="flex gap-3" aria-label="Nhóm việc">
        <li>
          <TabButton label="Hồ sơ mới" count={profiles.count} active={tab === "profiles"} onClick={() => go("profiles")} />
        </li>
        <li>
          <TabButton label="Giấy mới" count={documents.count} active={tab === "documents"} onClick={() => go("documents")} />
        </li>
      </ul>
      {tab === "profiles" ? (
        <QueueView
          list={profiles}
          tab={tab}
          page={page}
          onPageChange={(next) => go(tab, next)}
          empty={<EmptyState icon={ClipboardCheck} title="Không có hồ sơ nào chờ duyệt" />}
        >
          {(data) => <ProfileQueueTable items={data.content} page={page} busy={profiles.isPlaceholder} />}
        </QueueView>
      ) : (
        <QueueView
          list={documents}
          tab={tab}
          page={page}
          onPageChange={(next) => go(tab, next)}
          empty={<EmptyState icon={FileCheck} title="Không có giấy nào chờ xem" />}
        >
          {(data) => <DocumentQueueList items={data.content} page={page} busy={documents.isPlaceholder} review={review} />}
        </QueueView>
      )}
      <ReviewDialog review={review} />
    </section>
  )
}

interface QueueViewProps<T> {
  list: QueueList<T>
  tab: AdminRestaurantsTab
  page: number
  onPageChange: (page: number) => void
  empty: ReactNode
  children: (data: Page<T>) => ReactNode
}

/** Một hàng chờ ở đủ trạng thái: đang tải, lỗi, trống, có dữ liệu, trang vượt quá. */
function QueueView<T>({ list, tab, page, onPageChange, empty, children }: QueueViewProps<T>) {
  const { page: data, isPlaceholder } = list
  if (data === undefined) return list.hasFailed ? <LoadError error={list.error} onRetry={list.retry} /> : <QueueSkeleton />
  if (data.content.length === 0) {
    if (data.totalElements === 0) return <div className="rounded-card border border-border bg-surface">{empty}</div>
    // Trang này vừa hết mà hàng chờ còn: về trang cuối. Đang giữ tạm trang trước hoặc đang tải bù thì chưa kết luận.
    if (!isPlaceholder && page > data.totalPages) return <Navigate to={adminRestaurantsPath(tab, data.totalPages)} replace />
    return <QueueSkeleton />
  }
  return (
    <>
      {children(data)}
      <Pagination page={page} totalPages={data.totalPages} onPageChange={onPageChange} />
    </>
  )
}

function LoadError({ error, onRetry }: { error: Error | null; onRetry: () => void }) {
  const apiError = error ? normalizeAxiosError(error) : undefined
  return (
    <div className="rounded-card border border-border bg-surface">
      <ErrorState
        title="Không tải được danh sách"
        message={apiError ? commerceErrorMessage(apiError, "browse") : "Đang thử tải lại danh sách"}
        traceId={apiError?.traceId}
        onRetry={onRetry}
        className="max-w-md items-center py-10 text-center"
      />
    </div>
  )
}

function QueueSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải danh sách" className="divide-y divide-border rounded-card border border-border bg-surface">
      {Array.from({ length: 4 }, (_, index) => (
        <div key={index} className="flex items-center justify-between gap-6 px-6 py-5">
          <Skeleton className="h-6 w-56" />
          <Skeleton className="h-6 w-40" />
          <Skeleton className="h-11 w-28" />
        </div>
      ))}
    </div>
  )
}
