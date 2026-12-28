import type { ReactNode } from "react"
import { Button } from "@/components/ui/button"
import { REJECT_BUTTON } from "@/features/admin-restaurants/components/DocumentItem"
import type { Review } from "@/features/admin-restaurants/hooks/useReview"
import { profileDecision } from "@/features/admin-restaurants/reviewRules"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import { formatDateTime } from "@/lib/format"

const PENDING_TEXT = {
  ready: "Hai giấy đã duyệt. Có thể duyệt hồ sơ.",
  waiting: "Duyệt đủ hai giấy rồi mới duyệt được hồ sơ.",
  "rejected-document": "Có giấy bị từ chối. Hãy từ chối hồ sơ để chủ quán thay giấy rồi gửi lại.",
} as const

/** Thẻ cuối của trang chi tiết: quyết định cả hồ sơ, hoặc kết quả đã có. */
export function DecisionCard({ restaurant, review }: { restaurant: RestaurantView; review: Review }) {
  const decision = profileDecision(restaurant)
  const at = restaurant.reviewedAt ? ` lúc ${formatDateTime(restaurant.reviewedAt)}` : ""

  if (decision === "approved") {
    return (
      <Frame>
        <p>Đã duyệt{at}.</p>
      </Frame>
    )
  }
  if (decision === "rejected") {
    return (
      <Frame>
        <p>Đã từ chối{at}.</p>
        {restaurant.reviewNote ? <p className="wrap-anywhere whitespace-pre-line text-foreground">Lý do: {restaurant.reviewNote}</p> : null}
        <p>Chờ chủ quán sửa và gửi lại.</p>
      </Frame>
    )
  }

  const locked = review.sending !== null
  const decide = (kind: "approve-profile" | "reject-profile", button: HTMLElement) =>
    review.start({ kind, restaurantId: restaurant.id, restaurantName: restaurant.name }, restaurant.approvalStatus, button)
  return (
    <Frame
      actions={
        <>
          <Button variant="outline" className={REJECT_BUTTON} disabled={locked} onClick={(event) => decide("reject-profile", event.currentTarget)}>
            Từ chối hồ sơ
          </Button>
          <Button
            disabled={locked || decision !== "ready"}
            aria-describedby="quyet-dinh-ho-so"
            onClick={(event) => decide("approve-profile", event.currentTarget)}
          >
            Duyệt hồ sơ
          </Button>
        </>
      }
    >
      <p id="quyet-dinh-ho-so">{PENDING_TEXT[decision]}</p>
    </Frame>
  )
}

function Frame({ actions, children }: { actions?: ReactNode; children: ReactNode }) {
  return (
    <section aria-label="Quyết định hồ sơ" className="flex items-center justify-between gap-6 rounded-card border border-border bg-surface p-6">
      <div className="flex min-w-0 flex-col gap-1 text-base leading-6 text-foreground-muted">
        <h2 className="text-xl leading-7 font-semibold text-foreground">Quyết định hồ sơ</h2>
        {children}
      </div>
      {actions ? <div className="flex shrink-0 gap-3">{actions}</div> : null}
    </section>
  )
}
