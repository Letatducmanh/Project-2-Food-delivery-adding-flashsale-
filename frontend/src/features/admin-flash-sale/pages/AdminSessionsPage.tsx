import { CalendarClock } from "lucide-react"
import { useRef } from "react"
import { useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { Button } from "@/components/ui/button"
import { adminSessionsPath, parseSessionsPlace, SESSION_STATUSES, type SessionsPlace } from "@/features/admin-flash-sale/adminFlashSaleParams"
import { SessionFormDialog } from "@/features/admin-flash-sale/components/SessionFormDialog"
import { SessionTable } from "@/features/admin-flash-sale/components/SessionTable"
import { useSessions } from "@/features/admin-flash-sale/hooks/useAdminFlashSale"
import { useSessionCancel } from "@/features/admin-flash-sale/hooks/useSessionCancel"
import { useSessionEditor } from "@/features/admin-flash-sale/hooks/useSessionEditor"
import { describeCancel } from "@/features/admin-flash-sale/sessionText"
import { DecisionDialog } from "@/features/admin-shared/components/DecisionDialog"
import { FilterTabs } from "@/features/admin-shared/components/FilterTabs"
import { PollStatus } from "@/features/admin-shared/components/PollStatus"
import { QueueView } from "@/features/admin-shared/components/QueueView"
import { getStatusInfo } from "@/lib/status"

const FILTERS = [
  { value: null, label: "Tất cả" },
  ...SESSION_STATUSES.map((value) => ({ value, label: getStatusInfo("flashSaleSession", value).label })),
]
const CANCEL_REASON = { label: "Lý do hủy", placeholder: "Ví dụ: trùng sự kiện khác", max: 255 }

/** `/quan-tri/flash-sale` (018): danh sách phiên, tạo, sửa, hủy. Bộ lọc và trang nằm trên địa chỉ. */
export function AdminSessionsPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const place = parseSessionsPlace(searchParams)
  const { status, page } = place
  const list = useSessions(place)
  const noticeRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  // Hộp hủy phiên và hộp biểu mẫu dùng chung một chỗ: mỗi lúc chỉ một hộp, một câu báo.
  const decision = useSessionCancel({ noticeRef, headingRef })
  const editor = useSessionEditor(decision)

  function go(next: Partial<SessionsPlace>) {
    decision.closeNotice()
    void navigate(adminSessionsPath(next))
    window.scrollTo({ top: 0 })
  }

  return (
    <section className="flex flex-col gap-6">
      <div className="flex items-center justify-between gap-6">
        <div className="flex flex-col gap-1">
          <h1 ref={headingRef} tabIndex={-1} className="text-3xl leading-9 font-bold tracking-tight outline-none">
            Flash Sale
          </h1>
          <p className="text-base leading-6 text-foreground-muted">
            Phiên tự mở và tự đóng theo giờ đã đặt. Chỉ sửa hoặc hủy được phiên sắp diễn ra.
          </p>
        </div>
        <div className="flex shrink-0 items-center gap-4">
          <PollStatus list={list} />
          <Button onClick={(event) => editor.create(event.currentTarget)}>Tạo phiên</Button>
        </div>
      </div>
      {decision.notice ? <NoticeAlert notice={decision.notice} onClose={decision.closeNotice} ref={noticeRef} /> : null}
      <FilterTabs options={FILTERS} value={status} onChange={(next) => go({ status: next })} />
      <QueueView
        list={list}
        page={page}
        pagePath={(next) => adminSessionsPath({ status, page: next })}
        onPageChange={(next) => go({ status, page: next })}
        empty={<EmptyState icon={CalendarClock} title={status ? "Không có phiên nào ở trạng thái này" : "Chưa có phiên nào"} />}
      >
        {(data) => (
          <SessionTable
            sessions={data.content}
            place={place}
            busy={list.isPlaceholder}
            locked={decision.sending !== null}
            onEdit={editor.edit}
            onCancel={(session, button) => decision.start({ session }, true, button)}
          />
        )}
      </QueueView>
      <SessionFormDialog editor={editor} />
      {decision.task ? <DecisionDialog decision={decision} text={describeCancel(decision.task.session)} reason={CANCEL_REASON} /> : null}
    </section>
  )
}
