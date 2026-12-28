import { useOutletContext } from "react-router"
import type { PendingDishItem } from "@/features/admin-dishes/api/types"
import type { RefundView } from "@/features/admin-refunds/api/types"
import type { RestaurantQueue } from "@/features/admin-restaurants/hooks/useRestaurantQueue"
import type { QueueList } from "@/features/admin-shared/hooks/useQueueList"

/** Các hàng chờ mà `AdminLayout` hỏi rồi đưa xuống trang. */
export interface AdminQueues {
  restaurants: RestaurantQueue
  dishes: QueueList<PendingDishItem>
  /** Lệnh hoàn tiền chưa hoàn được. */
  refunds: QueueList<RefundView>
}

export function useAdminQueues(): AdminQueues {
  return useOutletContext<AdminQueues>()
}
