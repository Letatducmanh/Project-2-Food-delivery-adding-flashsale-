import { CalendarClock, Tag } from "lucide-react"
import { useId, type ReactNode } from "react"
import { Navigate, useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Pagination } from "@/components/Pagination"
import { Skeleton } from "@/components/ui/skeleton"
import { useFlashSaleSessions } from "@/features/flash-sale/hooks/useFlashSaleSessions"
import { OpenSessionList } from "@/features/merchant-flash-sale/components/OpenSessionList"
import { RegistrationTable } from "@/features/merchant-flash-sale/components/RegistrationTable"
import {
  MERCHANT_FLASH_SALE_POLL_MS,
  useOpenSessions,
  useRegistrationPage,
} from "@/features/merchant-flash-sale/hooks/useMerchantFlashSale"
import { merchantFlashSalePath, parseRegistrationsPage } from "@/features/merchant-flash-sale/merchantFlashSaleParams"
import { sessionDirectory } from "@/features/merchant-flash-sale/registrationView"
import { RestaurantGate } from "@/features/merchant-restaurant/components/RestaurantGate"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

/** `/nha-hang/flash-sale` (017): phiên đang nhận đăng ký và món quán đã đăng ký. Hai khối tải và lỗi độc lập. */
export function MerchantFlashSalePage() {
  return (
    <RestaurantGate header={<PageHeader />}>
      <FlashSaleBoard />
    </RestaurantGate>
  )
}

function PageHeader() {
  return (
    <div className="flex flex-col gap-2">
      <h1 className="text-3xl leading-9 font-bold tracking-tight">Flash Sale</h1>
      <p className="text-base leading-6 text-foreground-muted">
        Đăng ký món vào phiên sắp diễn ra. Quản trị viên duyệt trước khi món được bán.
      </p>
    </div>
  )
}

function FlashSaleBoard() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const page = parseRegistrationsPage(searchParams)
  // Chưa biết quán có dùng được không thì chưa báo trống hay lỗi: thẻ trạng thái quán có thể sắp thay cả trang.
  const { isPending: restaurantPending } = useMyRestaurant()
  const sessions = useOpenSessions()
  const registrations = useRegistrationPage(page)
  // Phiên đang mở không còn trong danh sách của chủ quán: lấy tên từ API công khai.
  const published = useFlashSaleSessions(MERCHANT_FLASH_SALE_POLL_MS)

  const items = registrations.data
  const empty = items !== undefined && items.content.length === 0
  /** Trang này hết đăng ký mà danh sách còn; dữ liệu của trang trước (đang giữ tạm) thì chưa kết luận. */
  const pastEnd = empty && !registrations.isPlaceholderData && items.totalPages > 0 && page !== items.totalPages
  const refreshFailed = [sessions, registrations].some((query) => query.isError && query.data !== undefined)

  function changePage(next: number) {
    void navigate(merchantFlashSalePath(next))
  }

  return (
    <div className="flex flex-col gap-8">
      {pastEnd ? <Navigate to={merchantFlashSalePath(items.totalPages)} replace /> : null}
      <div className="flex items-end justify-between gap-4">
        <PageHeader />
        {refreshFailed ? (
          <p role="status" className="text-sm leading-5 text-foreground-muted">
            Chưa cập nhật được danh sách, sẽ tự thử lại.
          </p>
        ) : null}
      </div>

      <Block title="Phiên đang nhận đăng ký">
        {sessions.data === undefined || (sessions.data.length === 0 && restaurantPending) ? (
          <Unloaded query={sessions} restaurantPending={restaurantPending} title="Không tải được phiên" skeleton={<SessionsSkeleton />} />
        ) : sessions.data.length === 0 ? (
          <Panel>
            <EmptyState
              icon={CalendarClock}
              title="Chưa có phiên nào nhận đăng ký"
              description="Quản trị viên mở phiên mới thì phiên hiện ở đây."
            />
          </Panel>
        ) : (
          <OpenSessionList sessions={sessions.data} />
        )}
      </Block>

      <Block title="Món đã đăng ký">
        {items === undefined || (empty && (restaurantPending || registrations.isPlaceholderData || items.totalPages > 0)) ? (
          <Unloaded query={registrations} restaurantPending={restaurantPending} title="Không tải được món đã đăng ký" skeleton={<TableSkeleton />} />
        ) : empty ? (
          <Panel>
            <EmptyState icon={Tag} title="Bạn chưa đăng ký món nào" />
          </Panel>
        ) : (
          <>
            <RegistrationTable
              items={items.content}
              sessions={sessionDirectory(sessions.data, published.data?.sessions)}
              sessionsPending={sessions.isPending || published.isPending}
              busy={registrations.isPlaceholderData}
            />
            <Pagination page={page} totalPages={items.totalPages} onPageChange={changePage} className="mt-2" />
          </>
        )}
      </Block>
    </div>
  )
}

function Block({ title, children }: { title: string; children: ReactNode }) {
  const id = useId()
  return (
    <section aria-labelledby={id} className="flex flex-col gap-4">
      <h2 id={id} className="text-xl leading-7 font-semibold">
        {title}
      </h2>
      {children}
    </section>
  )
}

function Panel({ children }: { children: ReactNode }) {
  return <div className="rounded-card border border-border bg-surface">{children}</div>
}

interface UnloadedProps {
  query: { data: unknown; error: unknown; errorUpdateCount: number; refetch: () => Promise<unknown> }
  restaurantPending: boolean
  title: string
  skeleton: ReactNode
}

/** Khối chưa có dữ liệu để hiện. Đã lỗi thì giữ thẻ lỗi trong lúc nhịp hỏi lại tự chạy, không nháy về khung xương. */
function Unloaded({ query, restaurantPending, title, skeleton }: UnloadedProps) {
  if (query.data !== undefined || query.errorUpdateCount === 0 || restaurantPending) return skeleton
  const error = query.error ? normalizeAxiosError(query.error) : undefined
  return (
    <Panel>
      <ErrorState
        title={title}
        message={error ? commerceErrorMessage(error, "browse") : "Đang thử tải lại"}
        traceId={error?.traceId}
        onRetry={() => void query.refetch()}
        className="max-w-md items-center py-8 text-center"
      />
    </Panel>
  )
}

function SessionsSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải phiên" className="grid grid-cols-2 gap-6">
      {Array.from({ length: 2 }, (_, index) => (
        <div key={index} className="flex items-center justify-between gap-4 rounded-card border border-border bg-surface px-6 py-5">
          <div className="flex flex-col gap-2">
            <Skeleton className="h-7 w-56" />
            <Skeleton className="h-5 w-44" />
          </div>
          <Skeleton className="h-11 w-32" />
        </div>
      ))}
    </div>
  )
}

function TableSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải món đã đăng ký" className="flex flex-col rounded-card border border-border bg-surface px-6">
      {Array.from({ length: 3 }, (_, index) => (
        <div key={index} className="flex items-center gap-3 border-border py-4 not-first:border-t">
          <Skeleton className="size-14" />
          <Skeleton className="h-6 w-56" />
          <Skeleton className="ml-auto h-6 w-96" />
        </div>
      ))}
    </div>
  )
}
