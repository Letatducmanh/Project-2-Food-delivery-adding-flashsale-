import { Button } from "@/components/ui/button"
import type { AdminDishView } from "@/features/admin-dishes/api/types"
import { canDecideDish, type DishTaskKind } from "@/features/admin-dishes/dishReviewRules"
import { dishDecisionLines } from "@/features/admin-dishes/dishReviewText"
import type { DishReview } from "@/features/admin-dishes/hooks/useDishReview"
import { REJECT_BUTTON } from "@/features/admin-shared/styles"

/** Thẻ cuối của trang chi tiết: việc làm được với món, hoặc kết quả đã có. */
export function DishDecisionCard({ dish, review }: { dish: AdminDishView; review: DishReview }) {
  const { text, reason, next } = dishDecisionLines(dish)
  const locked = review.sending !== null
  const can = (kind: DishTaskKind) => canDecideDish(kind, dish.approvalStatus)
  // Duyệt thì không hỏi lại: còn đường gỡ.
  const decide = (kind: DishTaskKind, button: HTMLElement) =>
    review.start({ kind, id: dish.id, name: dish.name, submittedAt: dish.submittedAt }, kind !== "approve", button)

  return (
    <section aria-label="Quyết định món" className="flex items-center justify-between gap-6 rounded-card border border-border bg-surface p-6">
      <div className="flex min-w-0 flex-col gap-1 text-base leading-6 text-foreground-muted">
        <p>{text}</p>
        {reason ? <p className="wrap-anywhere whitespace-pre-line text-foreground">Lý do: {reason}</p> : null}
        {next ? <p>{next}</p> : null}
      </div>
      <div className="flex shrink-0 gap-3 empty:hidden">
        {can("reject") ? (
          <Button variant="outline" className={REJECT_BUTTON} disabled={locked} onClick={(event) => decide("reject", event.currentTarget)}>
            Từ chối món
          </Button>
        ) : null}
        {can("approve") ? (
          <Button disabled={locked} loading={review.sending?.kind === "approve"} onClick={(event) => decide("approve", event.currentTarget)}>
            Duyệt món
          </Button>
        ) : null}
        {can("remove") ? (
          <Button variant="outline" className={REJECT_BUTTON} disabled={locked} onClick={(event) => decide("remove", event.currentTarget)}>
            Gỡ món
          </Button>
        ) : null}
      </div>
    </section>
  )
}
