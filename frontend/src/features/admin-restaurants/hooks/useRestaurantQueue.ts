import { listPendingDocuments, listPendingRestaurants } from "@/features/admin-restaurants/api/adminRestaurantsApi"
import type { PendingDocumentsItem, PendingRestaurantItem } from "@/features/admin-restaurants/api/types"
import type { AdminRestaurantsParams, AdminRestaurantsTab } from "@/features/admin-restaurants/adminRestaurantsParams"
import { adminQueueKey } from "@/features/admin-restaurants/hooks/adminRestaurantKeys"
import { useQueueList, type QueueList } from "@/features/admin-shared/hooks/useQueueList"
import { useAdmin } from "@/features/auth/hooks/useAdmin"

export interface RestaurantQueue {
  profiles: QueueList<PendingRestaurantItem>
  documents: QueueList<PendingDocumentsItem>
  /** Tổng việc chờ của cả hai hàng; thiếu một hàng thì `undefined`. */
  total: number | undefined
}

/**
 * Hai hàng chờ của khu duyệt nhà hàng; chỉ `AdminLayout` gọi, trang đọc qua `useAdminQueues`. `place`: chỗ đang đứng ở trang
 * danh sách, `null` khi ở trang khác.
 */
export function useRestaurantQueue(place: AdminRestaurantsParams | null): RestaurantQueue {
  const { userId } = useAdmin()
  const pageOf = (tab: AdminRestaurantsTab) => place && (place.tab === tab ? place.page : 1)
  const profiles = useQueueList(adminQueueKey(userId, "profiles"), listPendingRestaurants, pageOf("profiles"))
  const documents = useQueueList(adminQueueKey(userId, "documents"), listPendingDocuments, pageOf("documents"))
  const known = profiles.count !== undefined && documents.count !== undefined
  return { profiles, documents, total: known ? profiles.count! + documents.count! : undefined }
}
