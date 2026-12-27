import { CalendarClock } from "lucide-react"
import type { ReactNode } from "react"
import { Link } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { SessionBlock } from "@/features/flash-sale/components/SessionBlock"
import { SESSIONS_POLL_MS, useFlashSaleSessions } from "@/features/flash-sale/hooks/useFlashSaleSessions"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"

/** `/flash-sale` (công khai): phiên đang mở rồi tới phiên sắp mở, theo thứ tự máy chủ. */
export function FlashSalePage() {
  const { data, error, refetch } = useFlashSaleSessions(SESSIONS_POLL_MS)

  return (
    <div className="flex flex-col gap-6 py-2">
      <div className="flex flex-col gap-2">
        <h1 className="text-3xl leading-9 font-bold tracking-tight">Flash Sale</h1>
        <p className="text-base leading-6 text-foreground-muted">
          Mỗi món chỉ mua được một lần trong phiên. Thanh toán qua VNPay.
        </p>
      </div>

      {data ? (
        data.sessions.length > 0 ? (
          data.sessions.map((session) => <SessionBlock key={session.sessionId} session={session} clock={data} />)
        ) : (
          <Panel>
            <EmptyState
              icon={CalendarClock}
              title="Chưa có phiên Flash Sale nào"
              description="Khi có phiên mới, lịch sẽ hiện ở đây."
              action={
                <Button asChild variant="outline">
                  <Link to="/">Về trang chủ</Link>
                </Button>
              }
            />
          </Panel>
        )
      ) : error ? (
        <Panel>
          <ErrorState
            title="Không tải được Flash Sale"
            message={
              error instanceof ApiError
                ? commerceErrorMessage(error, "browse")
                : "Không tải được danh sách phiên, vui lòng thử lại"
            }
            traceId={error instanceof ApiError ? error.traceId : undefined}
            onRetry={() => void refetch()}
            className="max-w-md items-center py-10 text-center"
          />
        </Panel>
      ) : (
        <SessionsSkeleton />
      )}
    </div>
  )
}

function Panel({ children }: { children: ReactNode }) {
  return <div className="rounded-card border border-border bg-surface">{children}</div>
}

function SessionsSkeleton() {
  return (
    <div
      role="status"
      aria-busy="true"
      aria-label="Đang tải phiên Flash Sale"
      className="flex flex-col gap-5 rounded-card border border-border bg-surface p-5"
    >
      <div className="flex items-center justify-between">
        <Skeleton className="h-7 w-96" />
        <Skeleton className="h-9 w-44 rounded-full" />
      </div>
      <div className="grid grid-cols-4 gap-4">
        {Array.from({ length: 4 }, (_, index) => (
          <div key={index} className="overflow-hidden rounded-card border border-border">
            <Skeleton className="aspect-3/2 w-full rounded-none" />
            <div className="flex flex-col gap-3 p-4">
              <Skeleton className="h-5 w-4/5" />
              <Skeleton className="h-4 w-1/2" />
              <Skeleton className="h-6 w-3/4" />
              <Skeleton className="h-11 w-full" />
            </div>
          </div>
        ))}
      </div>
    </div>
  )
}
