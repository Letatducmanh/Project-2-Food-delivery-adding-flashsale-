import { Link } from "react-router"
import type { PendingDocumentsItem } from "@/features/admin-restaurants/api/types"
import { adminRestaurantPath } from "@/features/admin-restaurants/adminRestaurantsParams"
import { DocumentItem } from "@/features/admin-restaurants/components/DocumentItem"
import type { Review } from "@/features/admin-restaurants/hooks/useReview"

export interface DocumentQueueListProps {
  items: PendingDocumentsItem[]
  /** Trang đang đứng, để trang chi tiết quay về đúng chỗ. */
  page: number
  busy: boolean
  review: Review
}

/** Giấy mới của các quán đã duyệt, mỗi quán một thẻ; xử lý được ngay tại đây. */
export function DocumentQueueList({ items, page, busy, review }: DocumentQueueListProps) {
  return (
    <ul className="flex flex-col gap-6" aria-busy={busy || undefined}>
      {items.map((item) => (
        <li key={item.id} className="rounded-card border border-border bg-surface">
          <div className="flex items-center justify-between gap-6 border-b border-border px-6 py-5">
            <h2 className="line-clamp-2 min-w-0 text-xl leading-7 font-semibold wrap-anywhere" title={item.name}>
              {item.name}
            </h2>
            <Link
              to={adminRestaurantPath(item.id, "documents", page)}
              className="shrink-0 font-semibold text-action underline-offset-4 hover:text-action-hover hover:underline"
            >
              Xem hồ sơ <span className="sr-only">{item.name}</span>
            </Link>
          </div>
          <ul className="divide-y divide-border px-6">
            {item.pendingDocuments.map((document) => (
              <li key={document.id} className="py-5">
                <DocumentItem restaurant={{ id: item.id, name: item.name, approvalStatus: "APPROVED" }} document={document} review={review} />
              </li>
            ))}
          </ul>
        </li>
      ))}
    </ul>
  )
}
