import type { ReactNode } from "react"
import { RestaurantStatusCard } from "@/features/merchant-restaurant/components/RestaurantStatusCard"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"

/**
 * Quán chưa dùng được (chưa có hồ sơ, chờ duyệt, bị từ chối) thì thay nội dung trang bằng thẻ trạng thái dưới `header`.
 * Đang tải hồ sơ hoặc tải lỗi thì vẫn hiện trang.
 */
export function RestaurantGate({ header, children }: { header: ReactNode; children: ReactNode }) {
  const { data: restaurant } = useMyRestaurant()
  if (restaurant === undefined || restaurant?.approvalStatus === "APPROVED") return children
  return (
    <section className="flex flex-col gap-6">
      {header}
      <RestaurantStatusCard restaurant={restaurant} />
    </section>
  )
}
