import type { AdminDishesParams } from "@/features/admin-dishes/adminDishesParams"
import { listPendingDishes } from "@/features/admin-dishes/api/adminDishesApi"
import type { PendingDishItem } from "@/features/admin-dishes/api/types"
import { adminDishQueueKey } from "@/features/admin-dishes/hooks/adminDishKeys"
import { useQueueList, type QueueList } from "@/features/admin-shared/hooks/useQueueList"
import { useAdmin } from "@/features/auth/hooks/useAdmin"

/** Món chờ duyệt; chỉ `AdminLayout` gọi. `place`: chỗ đang đứng ở trang danh sách, `null` khi ở trang khác. */
export function useDishQueue(place: AdminDishesParams | null): QueueList<PendingDishItem> {
  const { userId } = useAdmin()
  return useQueueList(adminDishQueueKey(userId), listPendingDishes, place?.tab === "pending" ? place.page : null)
}
