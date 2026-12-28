import { CircleX, Hourglass } from "lucide-react"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import { resubmitState } from "@/features/merchant-restaurant/profileRules"

export interface ProfileStatusBannerProps {
  restaurant: RestaurantView
  editing: boolean
  locked: boolean
  onResubmit: () => void
}

/** Dải báo của hồ sơ chưa được duyệt; hồ sơ bị từ chối thì kèm nút gửi lại. */
export function ProfileStatusBanner({ restaurant, editing, locked, onResubmit }: ProfileStatusBannerProps) {
  if (restaurant.approvalStatus === "PENDING") {
    return (
      <Alert role="note" className="items-center gap-y-0 border-tone-warning-foreground/30 bg-tone-warning text-tone-warning-foreground">
        <Hourglass aria-hidden="true" />
        <AlertDescription>Hồ sơ đang chờ duyệt. Trong lúc chờ, bạn chưa sửa được.</AlertDescription>
      </Alert>
    )
  }
  const state = resubmitState(restaurant)
  if (state === "hidden") return null
  const blocked =
    state === "documents"
      ? "Thay giấy bị từ chối rồi mới gửi lại được."
      : editing
        ? "Lưu hoặc hủy phần đang sửa trước."
        : undefined
  return (
    <Alert role="note" variant="destructive" className="items-start gap-y-0">
      <CircleX aria-hidden="true" />
      <AlertDescription className="flex min-w-0 items-start justify-between gap-6">
        <p className="min-w-0 pt-0.5 break-words whitespace-pre-line">
          Hồ sơ bị từ chối.{restaurant.reviewNote ? ` Lý do: ${restaurant.reviewNote}` : ""}
        </p>
        <div className="flex shrink-0 flex-col items-end gap-1">
          <Button size="sm" disabled={locked || blocked !== undefined} aria-describedby={blocked ? "gui-lai-note" : undefined} onClick={onResubmit}>
            Gửi duyệt lại
          </Button>
          {blocked ? <p id="gui-lai-note">{blocked}</p> : null}
        </div>
      </AlertDescription>
    </Alert>
  )
}
