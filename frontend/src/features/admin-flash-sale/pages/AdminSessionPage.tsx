import { SearchX, Tag } from "lucide-react"
import { useRef } from "react"
import { useNavigate, useParams, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { StatusBadge } from "@/components/StatusBadge"
import { Skeleton } from "@/components/ui/skeleton"
import {
  adminSessionPath,
  adminSessionsPath,
  parseRegistrationsPlace,
  parseSessionsOrigin,
  REVIEW_FILTERS,
  type RegistrationsPlace,
} from "@/features/admin-flash-sale/adminFlashSaleParams"
import type { AdminSession } from "@/features/admin-flash-sale/api/types"
import { ReviewTable } from "@/features/admin-flash-sale/components/ReviewTable"
import { useAllSessions, useSessionItems } from "@/features/admin-flash-sale/hooks/useAdminFlashSale"
import { useItemReview } from "@/features/admin-flash-sale/hooks/useItemReview"
import { isEditable, latestSessionStatus } from "@/features/admin-flash-sale/sessionRules"
import { describeReview, sessionHint } from "@/features/admin-flash-sale/sessionText"
import { parseAdminId } from "@/features/admin-shared/adminParams"
import { DecisionDialog } from "@/features/admin-shared/components/DecisionDialog"
import { BackLink } from "@/features/admin-shared/components/DetailParts"
import { FilterTabs } from "@/features/admin-shared/components/FilterTabs"
import { PollStatus } from "@/features/admin-shared/components/PollStatus"
import { LoadError, QueueView } from "@/features/admin-shared/components/QueueView"
import { sessionWindow } from "@/features/flash-sale/sessionView"
import { getStatusInfo } from "@/lib/status"

const FILTERS = [{ value: null, label: "Tất cả" }, ...REVIEW_FILTERS.map((value) => ({ value, label: getStatusInfo("flashSaleItem", value).label }))]
const REJECT_REASON = { label: "Lý do từ chối", placeholder: "Ví dụ: mức giảm quá thấp" }

/** `/quan-tri/flash-sale/:id` (018): duyệt đăng ký của một phiên. Bộ lọc và trang nằm trên địa chỉ. */
export function AdminSessionPage() {
  const id = parseAdminId(useParams().id)
  const [searchParams] = useSearchParams()
  const { data, error, errorUpdateCount, refetch } = useAllSessions(id !== null, (sessions) =>
    sessions.some((row) => row.id === id && isEditable(row.status))
  )
  const session = data?.find((row) => row.id === id)

  return (
    <section className="flex flex-col gap-6">
      <BackLink to={adminSessionsPath(parseSessionsOrigin(searchParams))}>Quay lại Flash Sale</BackLink>
      {session ? (
        <SessionReview key={session.id} session={session} />
      ) : id === null || data ? (
        <div className="rounded-card border border-border bg-surface">
          <h1 className="sr-only">Duyệt đăng ký</h1>
          <EmptyState icon={SearchX} title="Không tìm thấy phiên này" />
        </div>
      ) : errorUpdateCount > 0 ? (
        <LoadError heading="Duyệt đăng ký" title="Không tải được phiên" retrying="Đang thử tải lại phiên" error={error} onRetry={() => void refetch()} />
      ) : (
        <div role="status" aria-busy="true" aria-label="Đang tải phiên" className="flex flex-col gap-3">
          <Skeleton className="h-9 w-80" />
          <Skeleton className="h-6 w-96" />
        </div>
      )}
    </section>
  )
}

function SessionReview({ session }: { session: AdminSession }) {
  const { id, name, startAt, endAt } = session
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const origin = parseSessionsOrigin(searchParams)
  const place = parseRegistrationsPlace(searchParams)
  const { status: filter, page } = place
  const list = useSessionItems(id, place, isEditable(session.status))
  const noticeRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const review = useItemReview(id, { noticeRef, headingRef })
  // Phiên tự mở theo giờ: phiên và đăng ký được đọc ở hai lúc, lấy bên mới hơn.
  const status = latestSessionStatus(session.status, list.page?.content[0]?.sessionStatus)

  function go(next: Partial<RegistrationsPlace>) {
    review.closeNotice()
    void navigate(adminSessionPath(id, origin, next))
    window.scrollTo({ top: 0 })
  }

  return (
    <>
      <div className="flex items-start justify-between gap-6">
        <div className="flex min-w-0 flex-col gap-2">
          <div className="flex flex-wrap items-center gap-x-4 gap-y-2">
            <h1 ref={headingRef} tabIndex={-1} className="min-w-0 text-3xl leading-9 font-bold tracking-tight wrap-anywhere outline-none">
              {name}
            </h1>
            <StatusBadge domain="flashSaleSession" value={status} />
          </div>
          <p className="text-base leading-6 text-foreground-muted tabular-nums">
            {sessionWindow(startAt, endAt)} · {sessionHint(status)}
          </p>
        </div>
        <PollStatus list={list} />
      </div>
      {review.notice ? <NoticeAlert notice={review.notice} onClose={review.closeNotice} ref={noticeRef} /> : null}
      <FilterTabs options={FILTERS} value={filter} onChange={(next) => go({ status: next })} />
      <QueueView
        list={list}
        page={page}
        pagePath={(next) => adminSessionPath(id, origin, { status: filter, page: next })}
        onPageChange={(next) => go({ status: filter, page: next })}
        empty={<EmptyState icon={Tag} title={filter ? "Không có đăng ký nào ở trạng thái này" : "Chưa có món nào đăng ký"} />}
      >
        {(data) => (
          <ReviewTable
            items={data.content}
            sessionStatus={status}
            busy={list.isPlaceholder}
            locked={review.sending !== null}
            onDecide={(task, button) => review.start(task, true, button)}
          />
        )}
      </QueueView>
      {review.task ? (
        <DecisionDialog decision={review} text={describeReview(review.task)} reason={review.task.kind === "reject" ? REJECT_REASON : undefined} />
      ) : null}
    </>
  )
}
