import { DocumentViewer } from "@/features/admin-restaurants/components/DocumentViewer"
import type { Review } from "@/features/admin-restaurants/hooks/useReview"
import { describeTask } from "@/features/admin-restaurants/reviewText"
import { DecisionDialog } from "@/features/admin-shared/components/DecisionDialog"

const REJECT_REASON = { label: "Lý do từ chối", placeholder: "Ví dụ: ảnh mờ, không đọc được số giấy phép" }

/** Hộp thoại duy nhất của trang: hỏi lại trước khi quyết định, hoặc xem tệp. */
export function ReviewDialog({ review }: { review: Review }) {
  const { dialog, task, file } = review
  const rejecting = task?.kind === "reject-document" || task?.kind === "reject-profile"
  return (
    <>
      {task ? <DecisionDialog decision={review} text={describeTask(task)} reason={rejecting ? REJECT_REASON : undefined} /> : null}
      {file ? <DocumentViewer file={file} open={dialog === "viewer"} onClose={review.closeDialog} onCloseAutoFocus={review.restoreFocus} /> : null}
    </>
  )
}
