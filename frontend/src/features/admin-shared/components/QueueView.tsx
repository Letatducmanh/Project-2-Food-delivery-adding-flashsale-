import type { ReactNode } from "react"
import { Navigate } from "react-router"
import { ErrorState } from "@/components/ErrorState"
import { Pagination } from "@/components/Pagination"
import { Skeleton } from "@/components/ui/skeleton"
import type { QueueList } from "@/features/admin-shared/hooks/useQueueList"
import type { Page } from "@/features/restaurants/api/types"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

export interface QueueViewProps<T> {
  list: QueueList<T>
  page: number
  /** Địa chỉ của một trang trong danh sách này. */
  pagePath: (page: number) => string
  onPageChange: (page: number) => void
  empty: ReactNode
  children: (data: Page<T>) => ReactNode
}

/** Một danh sách ở đủ trạng thái: đang tải, lỗi, trống, có dữ liệu, trang vượt quá. */
export function QueueView<T>({ list, page, pagePath, onPageChange, empty, children }: QueueViewProps<T>) {
  const { page: data, isPlaceholder } = list
  if (data === undefined) {
    return list.hasFailed ? <LoadError title="Không tải được danh sách" retrying="Đang thử tải lại danh sách" error={list.error} onRetry={list.retry} /> : <QueueSkeleton />
  }
  if (data.content.length === 0) {
    if (data.totalElements === 0) return <div className="rounded-card border border-border bg-surface">{empty}</div>
    // Trang này vừa hết mà danh sách còn: về trang cuối. Đang giữ tạm trang trước hoặc đang tải bù thì chưa kết luận.
    if (!isPlaceholder && page > data.totalPages) return <Navigate to={pagePath(data.totalPages)} replace />
    return <QueueSkeleton />
  }
  return (
    <>
      {children(data)}
      <Pagination page={page} totalPages={data.totalPages} onPageChange={onPageChange} />
    </>
  )
}

export interface LoadErrorProps {
  title: string
  /** Câu hiện trong lúc đang tự tải lại. */
  retrying: string
  error: Error | null
  onRetry: () => void
  /** Tiêu đề trang cho trình đọc màn hình, khi trang chưa có tiêu đề nào. */
  heading?: string
}

/** Khối lỗi thay cho nội dung chưa tải được. */
export function LoadError({ title, retrying, error, onRetry, heading }: LoadErrorProps) {
  const apiError = error ? normalizeAxiosError(error) : undefined
  return (
    <div className="rounded-card border border-border bg-surface">
      {heading ? <h1 className="sr-only">{heading}</h1> : null}
      <ErrorState
        title={title}
        message={apiError ? commerceErrorMessage(apiError, "browse") : retrying}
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
