import { describeDishTask } from "@/features/admin-dishes/dishReviewText"
import type { DishReview } from "@/features/admin-dishes/hooks/useDishReview"
import { DecisionDialog } from "@/features/admin-shared/components/DecisionDialog"

const REASONS = {
  reject: { label: "Lý do từ chối", placeholder: "Ví dụ: ảnh không đúng món" },
  remove: { label: "Lý do gỡ", placeholder: "Ví dụ: món không đúng quy định" },
}

/** Hộp thoại duy nhất của trang; duyệt món không qua đây. */
export function DishReviewDialog({ review }: { review: DishReview }) {
  const { task } = review
  if (!task || task.kind === "approve") return null
  return <DecisionDialog decision={review} text={describeDishTask(task)} reason={REASONS[task.kind]} />
}
