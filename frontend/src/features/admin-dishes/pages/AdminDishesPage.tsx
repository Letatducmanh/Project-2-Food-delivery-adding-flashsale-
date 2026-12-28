import { ClipboardCheck } from "lucide-react"
import { useRef } from "react"
import { useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { NoticeAlert } from "@/components/NoticeAlert"
import { TabButton } from "@/components/TabButton"
import { adminDishesPath, parseAdminDishesParams, type AdminDishesParams, type AdminDishesTab } from "@/features/admin-dishes/adminDishesParams"
import { DishReviewDialog } from "@/features/admin-dishes/components/DishReviewDialog"
import { PendingDishTable } from "@/features/admin-dishes/components/PendingDishTable"
import { RestaurantDishes, RestaurantMissing } from "@/features/admin-dishes/components/RestaurantDishes"
import { RestaurantPicker } from "@/features/admin-dishes/components/RestaurantPicker"
import { useDishReview } from "@/features/admin-dishes/hooks/useDishReview"
import { QueueView } from "@/features/admin-shared/components/QueueView"
import { useAdminQueues } from "@/features/admin-shared/hooks/useAdminQueues"

const INTRO: Record<AdminDishesTab, string> = {
  pending: "Món gửi trước nằm trên cùng. Khách chỉ thấy món đã duyệt.",
  "by-restaurant": "Tìm quán để xem món và gỡ món vi phạm.",
}

/** `/quan-tri/mon-an` (018): món chờ duyệt, và món của từng quán. Thẻ, quán, bộ lọc, từ khóa và trang nằm trên địa chỉ. */
export function AdminDishesPage() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const place = parseAdminDishesParams(searchParams)
  const { tab, restaurant, q, page } = place
  const { dishes } = useAdminQueues()
  const noticeRef = useRef<HTMLDivElement>(null)
  const headingRef = useRef<HTMLHeadingElement>(null)
  const review = useDishReview({ noticeRef, headingRef })

  function go(next: Partial<AdminDishesParams>) {
    review.closeNotice()
    void navigate(adminDishesPath(next))
    window.scrollTo({ top: 0 })
  }

  return (
    <section className="flex flex-col gap-6">
      <div className="flex items-start justify-between gap-6">
        <div className="flex flex-col gap-1">
          <h1 ref={headingRef} tabIndex={-1} className="text-3xl leading-9 font-bold tracking-tight outline-none">
            Món ăn
          </h1>
          <p className="text-base leading-6 text-foreground-muted">{INTRO[tab]}</p>
        </div>
        <p role="status" className="pt-2 text-sm leading-5 text-foreground-muted">
          {tab === "pending" && dishes.isError && dishes.count !== undefined ? "Chưa cập nhật được danh sách, sẽ tự thử lại." : null}
        </p>
      </div>
      {review.notice ? <NoticeAlert notice={review.notice} onClose={review.closeNotice} ref={noticeRef} /> : null}
      <ul className="flex gap-3" aria-label="Nhóm việc">
        <li>
          <TabButton label="Chờ duyệt" count={dishes.count} active={tab === "pending"} onClick={() => go({})} />
        </li>
        <li>
          <TabButton label="Món theo quán" active={tab === "by-restaurant"} onClick={() => go({ tab: "by-restaurant" })} />
        </li>
      </ul>
      {tab === "pending" ? (
        <QueueView
          list={dishes}
          page={page}
          pagePath={(next) => adminDishesPath({ page: next })}
          onPageChange={(next) => go({ page: next })}
          empty={<EmptyState icon={ClipboardCheck} title="Không có món nào chờ duyệt" />}
        >
          {(data) => <PendingDishTable items={data.content} page={page} busy={dishes.isPlaceholder} />}
        </QueueView>
      ) : restaurant === null ? (
        <RestaurantPicker q={q} page={page} onSearch={(next) => go({ tab, q: next })} onPageChange={(next) => go({ tab, q, page: next })} />
      ) : restaurant === "invalid" ? (
        <RestaurantMissing onChooseAnother={() => go({ tab, q })} />
      ) : (
        <RestaurantDishes restaurantId={restaurant} place={place} review={review} onMove={go} />
      )}
      <DishReviewDialog review={review} />
    </section>
  )
}
