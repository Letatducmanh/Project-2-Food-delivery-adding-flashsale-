import { CircleCheck } from "lucide-react"
import { useRef } from "react"
import { useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { adminRefundsPath, parseRefundsPlace, REFUND_STATUSES, type RefundsPlace } from "@/features/admin-refunds/adminRefundsParams"
import { RefundTable } from "@/features/admin-refunds/components/RefundTable"
import { useRefundRetry } from "@/features/admin-refunds/hooks/useRefundRetry"
import { useOtherRefunds } from "@/features/admin-refunds/hooks/useRefunds"
import { describeRetry, emptyRefundsText } from "@/features/admin-refunds/refundRules"
import { DecisionDialog } from "@/features/admin-shared/components/DecisionDialog"
import { FilterTabs } from "@/features/admin-shared/components/FilterTabs"
import { PollStatus } from "@/features/admin-shared/components/PollStatus"
import { QueueView } from "@/features/admin-shared/components/QueueView"
import { useAdminQueues } from "@/features/admin-shared/hooks/useAdminQueues"
import { getStatusInfo } from "@/lib/status"

const FILTERS = REFUND_STATUSES.map((value) => ({ value, label: getStatusInfo("refund", value).label }))

/** `/quan-tri/hoan-tien` (018): lệnh hoàn tiền, chạy lại lệnh chưa hoàn được. Bộ lọc và trang nằm trên địa chỉ. */
export function AdminRefundsPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const place = parseRefundsPlace(searchParams)
  const { status, page } = place
  // "Chưa hoàn được" do khung hỏi, để số ở thanh trên và danh sách luôn cùng một dữ liệu.
  const { refunds } = useAdminQueues()
  const others = useOtherRefunds(place)
  const list = status === "FAILED" ? refunds : others
  const noticeRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const retry = useRefundRetry({ noticeRef, headingRef })

  function go(next: Partial<RefundsPlace>) {
    retry.closeNotice()
    void navigate(adminRefundsPath(next))
    window.scrollTo({ top: 0 })
  }

  return (
    <section className="flex flex-col gap-6">
      <div className="flex items-start justify-between gap-6">
        <div className="flex flex-col gap-1">
          <h1 ref={headingRef} tabIndex={-1} className="text-3xl leading-9 font-bold tracking-tight outline-none">
            Hoàn tiền
          </h1>
          <p className="text-base leading-6 text-foreground-muted">
            Hệ thống tự hoàn tiền cho đơn VNPay bị hủy. Lệnh thử đủ số lần mà vẫn lỗi thì nằm ở đây để chạy lại.
          </p>
        </div>
        <PollStatus list={list} />
      </div>
      {retry.notice ? <NoticeAlert notice={retry.notice} onClose={retry.closeNotice} ref={noticeRef} /> : null}
      <FilterTabs options={FILTERS} value={status} onChange={(next) => go({ status: next })} />
      <QueueView
        list={list}
        page={page}
        pagePath={(next) => adminRefundsPath({ status, page: next })}
        onPageChange={(next) => go({ status, page: next })}
        empty={<EmptyState icon={CircleCheck} title={emptyRefundsText(status)} />}
      >
        {(data) => (
          <RefundTable
            refunds={data.content}
            status={status}
            busy={list.isPlaceholder}
            locked={retry.sending !== null}
            onRetry={(refund, button) => retry.start(refund, true, button)}
          />
        )}
      </QueueView>
      {retry.task ? <DecisionDialog decision={retry} text={describeRetry(retry.task)} /> : null}
    </section>
  )
}
