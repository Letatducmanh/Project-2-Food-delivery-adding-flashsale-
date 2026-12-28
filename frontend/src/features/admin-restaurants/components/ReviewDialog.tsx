import { CircleCheck, CircleX } from "lucide-react"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import { DocumentViewer } from "@/features/admin-restaurants/components/DocumentViewer"
import type { Review } from "@/features/admin-restaurants/hooks/useReview"
import { describeTask } from "@/features/admin-restaurants/reviewText"

const REASON_MAX = 500

/** Hộp thoại duy nhất của trang: hỏi lại trước khi quyết định, hoặc xem tệp. */
export function ReviewDialog({ review }: { review: Review }) {
  const { dialog, task, file } = review
  const rejecting = task?.kind === "reject-document" || task?.kind === "reject-profile"
  return (
    <>
      {task ? (
        <ConfirmDialog
          {...describeTask(task)}
          open={dialog === "confirm"}
          onOpenChange={(open) => (open ? undefined : review.closeDialog())}
          cancelLabel="Quay lại"
          destructive={rejecting}
          confirmIcon={rejecting ? <CircleX aria-hidden="true" /> : <CircleCheck aria-hidden="true" />}
          reasonMode={rejecting ? "required" : "none"}
          reasonLabel="Lý do từ chối"
          reasonMaxLength={REASON_MAX}
          reasonPlaceholder="Ví dụ: ảnh mờ, không đọc được số giấy phép"
          pending={dialog === "confirm" && review.sending !== null}
          error={review.dialogError}
          onConfirm={review.confirm}
          onCloseAutoFocus={review.restoreFocus}
        />
      ) : null}
      {file ? <DocumentViewer file={file} open={dialog === "file"} onClose={review.closeDialog} onCloseAutoFocus={review.restoreFocus} /> : null}
    </>
  )
}
