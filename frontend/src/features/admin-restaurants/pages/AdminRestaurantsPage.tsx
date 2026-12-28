import { ClipboardCheck, FileCheck } from "lucide-react"
import { useRef } from "react"
import { useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { TabButton } from "@/components/TabButton"
import { adminRestaurantsPath, parseAdminRestaurantsParams, type AdminRestaurantsTab } from "@/features/admin-restaurants/adminRestaurantsParams"
import { DocumentQueueList } from "@/features/admin-restaurants/components/DocumentQueueList"
import { ProfileQueueTable } from "@/features/admin-restaurants/components/ProfileQueueTable"
import { ReviewDialog } from "@/features/admin-restaurants/components/ReviewDialog"
import { useReview } from "@/features/admin-restaurants/hooks/useReview"
import { QueueView } from "@/features/admin-shared/components/QueueView"
import { useAdminQueues } from "@/features/admin-shared/hooks/useAdminQueues"

const INTRO: Record<AdminRestaurantsTab, string> = {
  profiles: "Hồ sơ khai trước nằm trên cùng.",
  documents: "Các quán này vẫn đang bán. Duyệt thì giấy mới thay giấy cũ.",
}

/** `/quan-tri/nha-hang` (018): hồ sơ chờ duyệt và giấy mới của quán đã duyệt. Thẻ và trang nằm trên địa chỉ. */
export function AdminRestaurantsPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const { tab, page } = parseAdminRestaurantsParams(searchParams)
  const { profiles, documents } = useAdminQueues().restaurants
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
          page={page}
          pagePath={(next) => adminRestaurantsPath(tab, next)}
          onPageChange={(next) => go(tab, next)}
          empty={<EmptyState icon={ClipboardCheck} title="Không có hồ sơ nào chờ duyệt" />}
        >
          {(data) => <ProfileQueueTable items={data.content} page={page} busy={profiles.isPlaceholder} />}
        </QueueView>
      ) : (
        <QueueView
          list={documents}
          page={page}
          pagePath={(next) => adminRestaurantsPath(tab, next)}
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
