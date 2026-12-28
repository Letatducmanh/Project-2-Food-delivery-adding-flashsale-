import { FileText } from "lucide-react"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import type { Review } from "@/features/admin-restaurants/hooks/useReview"
import { canReviewDocument } from "@/features/admin-restaurants/reviewRules"
import type { ApprovalStatus, DocumentView } from "@/features/merchant-restaurant/api/types"
import { DOCUMENT_LABELS } from "@/features/merchant-restaurant/profileRules"
import { formatDateTime } from "@/lib/format"
import { formatFileSize } from "@/lib/uploadFile"
import { cn } from "@/lib/utils"

export const REJECT_BUTTON = "border-destructive text-destructive hover:bg-tone-danger"

export interface DocumentItemProps {
  restaurant: { id: number; name: string; approvalStatus: ApprovalStatus }
  document: DocumentView
  review: Review
  /** Trang chi tiết: có trạng thái và lý do, nút nằm dưới. Danh sách "Giấy mới": nút nằm bên phải. */
  detailed?: boolean
}

/** Một giấy và các nút của nó. */
export function DocumentItem({ restaurant, document, review, detailed = false }: DocumentItemProps) {
  const label = DOCUMENT_LABELS[document.docType]
  const reviewable = canReviewDocument(restaurant.approvalStatus, document.status) && !review.handled.has(document.id)
  const { sending } = review
  const approving = sending?.kind === "approve-document" && sending.document.id === document.id
  /** Nhiều nút cùng chữ trên một trang: trình đọc màn hình cần biết nút của giấy nào. */
  const about = <span className="sr-only">{detailed ? `${label}, ${document.fileName}` : `${label}, ${restaurant.name}`}</span>

  function decide(kind: "approve-document" | "reject-document", button: HTMLElement) {
    review.start({ kind, restaurantId: restaurant.id, restaurantName: restaurant.name, document }, restaurant.approvalStatus, button)
  }

  return (
    <div className={cn("flex gap-4", detailed ? "items-start" : "items-center")}>
      <FileText className={cn("size-6 shrink-0 text-foreground-muted", detailed && "mt-1")} aria-hidden="true" strokeWidth={1.75} />
      <div className={cn("flex min-w-0 flex-1", detailed ? "flex-col gap-4" : "items-center justify-between gap-6")}>
        <div className="flex min-w-0 flex-col gap-1">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h3 className="text-base leading-6 font-semibold">{label}</h3>
            {detailed ? <StatusBadge domain="approval" value={document.status} /> : null}
          </div>
          <p className="text-sm leading-5 text-foreground-muted tabular-nums">
            <span className="wrap-anywhere">{document.fileName}</span> · {formatFileSize(document.fileSizeBytes)} · Nộp{" "}
            {formatDateTime(document.uploadedAt)}
          </p>
          {detailed && document.status === "REJECTED" && document.reviewNote ? (
            <p className="text-sm leading-5 wrap-anywhere whitespace-pre-line text-destructive">Lý do: {document.reviewNote}</p>
          ) : null}
        </div>
        <div className="flex shrink-0 gap-3">
          <Button variant="outline" onClick={(event) => review.view({ restaurantId: restaurant.id, document }, event.currentTarget)}>
            <span>Xem tệp {about}</span>
          </Button>
          {reviewable ? (
            <>
              <Button variant="outline" className={REJECT_BUTTON} disabled={sending !== null} onClick={(event) => decide("reject-document", event.currentTarget)}>
                <span>
                  {detailed ? "Từ chối giấy" : "Từ chối"}{" "}
                  {about}
                </span>
              </Button>
              <Button disabled={sending !== null} loading={approving && !review.dialog} onClick={(event) => decide("approve-document", event.currentTarget)}>
                <span>
                  {detailed ? "Duyệt giấy" : "Duyệt"}{" "}
                  {about}
                </span>
              </Button>
            </>
          ) : null}
        </div>
      </div>
    </div>
  )
}
