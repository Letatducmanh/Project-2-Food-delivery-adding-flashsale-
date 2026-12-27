import { CircleCheck, ClipboardList, Info, RefreshCw } from "lucide-react"
import { useState } from "react"
import { Link, Navigate, useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Pagination } from "@/components/Pagination"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Skeleton } from "@/components/ui/skeleton"
import type { ActionNotice } from "@/features/merchant-orders/actionNotice"
import { ActionNoticeAlert } from "@/features/merchant-orders/components/ActionNoticeAlert"
import { InProgressOrderCard } from "@/features/merchant-orders/components/InProgressOrderCard"
import { PendingOrderCard } from "@/features/merchant-orders/components/PendingOrderCard"
import { useMerchantOrderList } from "@/features/merchant-orders/hooks/useMerchantOrders"
import {
  merchantOrderPath,
  merchantOrdersPath,
  parseMerchantOrdersParams,
  type MerchantOrdersTab,
} from "@/features/merchant-orders/merchantOrdersParams"
import { RestaurantStatusCard } from "@/features/merchant-restaurant/components/RestaurantStatusCard"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"
import { cn } from "@/lib/utils"

/**
 * `/nha-hang/don-hang` (017): đơn chờ xác nhận và đơn đang xử lý. Thẻ và trang nằm trên địa chỉ.
 * Quán chưa dùng được thì thay danh sách bằng thẻ trạng thái; tải hồ sơ lỗi thì vẫn hiện đơn.
 */
export function MerchantOrdersPage() {
  const { data: restaurant, isPending } = useMyRestaurant()
  const unusable = restaurant === null || (restaurant !== undefined && restaurant.approvalStatus !== "APPROVED")
  if (unusable) {
    return (
      <section className="flex flex-col gap-6">
        <PageTitle />
        <RestaurantStatusCard restaurant={restaurant} />
      </section>
    )
  }
  return <OrdersBoard restaurantPending={isPending} paused={restaurant?.operatingStatus === "PAUSED"} />
}

function PageTitle() {
  return <h1 className="text-3xl leading-9 font-bold tracking-tight">Đơn hàng</h1>
}

type BoardNotice = { kind: "done"; id: number; orderCode: string } | { kind: "failed"; orderCode: string; notice: ActionNotice }

/** Một dòng, không cao hơn nút thẻ. */
const NOTICE_CLASS = "w-auto min-w-0 gap-y-0 py-2"

const EMPTY_TEXT: Record<MerchantOrdersTab, string> = {
  pending: "Chưa có đơn nào chờ xác nhận",
  "in-progress": "Không có đơn nào đang xử lý",
}

function OrdersBoard({ restaurantPending, paused }: { restaurantPending: boolean; paused: boolean }) {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { tab, page } = parseMerchantOrdersParams(searchParams)
  // Hỏi cả hai danh sách để có số đếm trên hai nút; danh sách của thẻ đang ẩn dùng trang đầu.
  const pending = useMerchantOrderList("pending", tab === "pending" ? page : 1)
  const inProgress = useMerchantOrderList("in-progress", tab === "in-progress" ? page : 1)
  const active = tab === "pending" ? pending : inProgress
  const data = active.data
  const [notice, setNotice] = useState<BoardNotice | null>(null)

  const refreshFailed = [pending, inProgress].some((list) => list.isError && list.data !== undefined)
  // Lỗi khi chưa có dữ liệu: giữ khối lỗi trong lúc nhịp 5 giây tự hỏi lại, không nháy về khung xương.
  const loadFailed = data === undefined && active.errorUpdateCount > 0
  const empty = data !== undefined && data.content.length === 0
  /** Trang này hết đơn mà danh sách còn: dữ liệu của trang trước đó (đang giữ tạm) thì chưa kết luận. */
  const pastEnd = empty && !active.isPlaceholderData && data.totalPages > 0 && page !== data.totalPages
  const loading = data === undefined || (empty && (restaurantPending || active.isPlaceholderData || data.totalPages > 0))

  function openTab(next: MerchantOrdersTab) {
    setNotice(null)
    void navigate(merchantOrdersPath(next))
  }

  function changePage(next: number) {
    void navigate(merchantOrdersPath(tab, next))
    window.scrollTo({ top: 0 })
  }

  return (
    <section className="flex flex-col gap-6">
      {pastEnd ? <Navigate to={merchantOrdersPath(tab, data.totalPages)} replace /> : null}
      <div className="flex items-center justify-between gap-4">
        <PageTitle />
        <p role="status" className="inline-flex items-center gap-1.5 text-sm leading-5 text-foreground-muted">
          <RefreshCw className="size-4" aria-hidden="true" />
          {refreshFailed ? "Chưa cập nhật được danh sách, sẽ tự thử lại." : "Tự cập nhật mỗi 5 giây"}
        </p>
      </div>

      {paused ? (
        <Alert>
          <Info aria-hidden="true" />
          <AlertDescription>Quán đang tạm ngưng nhận đơn. Đơn đã có vẫn cần xử lý.</AlertDescription>
        </Alert>
      ) : null}

      {/* Thông báo nằm cùng hàng với hai nút thẻ: hiện ra hay mất đi không xê dịch danh sách, khỏi bấm nhầm nút của đơn khác. */}
      <div className="flex min-h-10 items-center justify-between gap-6">
        <ul className="flex shrink-0 gap-3" aria-label="Nhóm đơn">
          <li>
            <TabButton label="Chờ xác nhận" count={pending.data?.totalElements} active={tab === "pending"} onClick={() => openTab("pending")} />
          </li>
          <li>
            <TabButton label="Đang xử lý" count={inProgress.data?.totalElements} active={tab === "in-progress"} onClick={() => openTab("in-progress")} />
          </li>
        </ul>
        {notice?.kind === "done" ? (
          <Alert variant="success" className={NOTICE_CLASS}>
            <CircleCheck aria-hidden="true" />
            <AlertDescription>
              <span>Đã hoàn tất đơn {notice.orderCode}</span>
              {" · "}
              <Link to={merchantOrderPath(notice.id)} className="font-medium">
                Xem đơn
              </Link>
            </AlertDescription>
          </Alert>
        ) : notice ? (
          <ActionNoticeAlert notice={notice.notice} orderCode={notice.orderCode} className={NOTICE_CLASS} />
        ) : null}
      </div>

      <div className="flex flex-col gap-4">
        {tab === "pending" ? (
          <p className="text-sm leading-5 text-foreground-muted">
            Đơn sắp hết hạn nằm trên cùng. Quá hạn mà chưa xác nhận, đơn sẽ tự hủy.
          </p>
        ) : null}

        {loadFailed ? (
          <div className="rounded-card border border-border bg-surface">
            <LoadError error={active.error} onRetry={() => void active.refetch()} />
          </div>
        ) : loading ? (
          <OrdersSkeleton />
        ) : empty ? (
          <div className="rounded-card border border-border bg-surface">
            <EmptyState icon={ClipboardList} title={EMPTY_TEXT[tab]} />
          </div>
        ) : (
          <>
            <ul className="flex flex-col gap-4" aria-busy={active.isPlaceholderData || undefined}>
              {data.content.map((order) => (
                <li key={order.id}>
                  {tab === "pending" ? (
                    <PendingOrderCard order={order} receivedAt={data.receivedAt} />
                  ) : (
                    <InProgressOrderCard
                      order={order}
                      onStart={() => setNotice(null)}
                      onDone={(updated) => {
                        if (updated.status === "COMPLETED") setNotice({ kind: "done", id: updated.id, orderCode: updated.orderCode })
                      }}
                      onNotice={(failed, result) => setNotice({ kind: "failed", orderCode: failed.orderCode, notice: result })}
                    />
                  )}
                </li>
              ))}
            </ul>
            <Pagination page={page} totalPages={data.totalPages} onPageChange={changePage} className="mt-2" />
          </>
        )}
      </div>
    </section>
  )
}

function LoadError({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  const apiError = error ? normalizeAxiosError(error) : undefined
  return (
    <ErrorState
      title="Không tải được đơn"
      message={apiError ? commerceErrorMessage(apiError, "browse") : "Đang thử tải lại danh sách đơn"}
      traceId={apiError?.traceId}
      onRetry={onRetry}
      className="max-w-md items-center py-10 text-center"
    />
  )
}

function TabButton({ label, count, active, onClick }: { label: string; count?: number; active: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        "flex h-10 items-center rounded-full border px-4 text-base leading-6 font-medium whitespace-nowrap tabular-nums transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring",
        active ? "border-action bg-action text-on-action" : "border-border bg-surface text-foreground hover:bg-background"
      )}
    >
      {count === undefined ? label : `${label} (${count})`}
    </button>
  )
}

function OrdersSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải đơn" className="flex flex-col gap-4">
      {Array.from({ length: 3 }, (_, index) => (
        <div key={index} className="flex items-center justify-between gap-6 rounded-card border border-border bg-surface px-6 py-5">
          <div className="flex flex-col gap-2">
            <Skeleton className="h-8 w-48" />
            <Skeleton className="h-5 w-64" />
          </div>
          <Skeleton className="h-11 w-44" />
        </div>
      ))}
    </div>
  )
}
