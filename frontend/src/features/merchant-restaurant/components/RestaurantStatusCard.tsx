import { CircleX, Hourglass, Store } from "lucide-react"
import { Link } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { Button } from "@/components/ui/button"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"

const toProfile = (
  <Button asChild>
    <Link to="/nha-hang/ho-so">Tới Hồ sơ quán</Link>
  </Button>
)

/** Thẻ thay nội dung khi quán chưa dùng được: chưa có hồ sơ (`null`), đang chờ duyệt, bị từ chối. */
export function RestaurantStatusCard({ restaurant }: { restaurant: RestaurantView | null }) {
  return (
    <div className="rounded-card border border-border bg-surface">
      {restaurant === null ? (
        <EmptyState
          icon={Store}
          title="Bạn chưa khai hồ sơ quán"
          description="Khai hồ sơ và được duyệt thì quán mới bán được."
          action={toProfile}
        />
      ) : restaurant.approvalStatus === "PENDING" ? (
        <EmptyState
          icon={Hourglass}
          title="Hồ sơ đang chờ duyệt"
          description="Quản trị viên duyệt xong thì quán mới bán được."
          action={toProfile}
        />
      ) : (
        <EmptyState
          icon={CircleX}
          title="Hồ sơ bị từ chối"
          description={restaurant.reviewNote ? `Lý do: ${restaurant.reviewNote}` : undefined}
          action={toProfile}
        />
      )}
    </div>
  )
}
