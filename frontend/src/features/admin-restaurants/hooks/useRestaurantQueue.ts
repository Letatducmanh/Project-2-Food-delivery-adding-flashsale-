import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { useOutletContext } from "react-router"
import { listPendingDocuments, listPendingRestaurants } from "@/features/admin-restaurants/api/adminRestaurantsApi"
import type { PendingDocumentsItem, PendingRestaurantItem } from "@/features/admin-restaurants/api/types"
import type { AdminRestaurantsParams, AdminRestaurantsTab } from "@/features/admin-restaurants/adminRestaurantsParams"
import { adminQueueKey } from "@/features/admin-restaurants/hooks/adminRestaurantKeys"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { Page } from "@/features/restaurants/api/types"

export const ADMIN_POLL_MS = 15_000

const PAGE_SIZE = 20
/** Chỉ cần tổng số. */
const COUNT_ONLY = 1

export interface QueueList<T> {
  /** Tổng số quán trong hàng chờ; chưa biết thì `undefined`. */
  count: number | undefined
  /** Trang đang xem; `undefined` khi chưa có hoặc chỉ mới có tổng số. */
  page: Page<T> | undefined
  /** Đang giữ tạm trang trước trong lúc tải trang mới. */
  isPlaceholder: boolean
  /** Lần hỏi gần nhất bị lỗi. */
  isError: boolean
  error: Error | null
  /** Đã từng lỗi kể từ khi mở trang này; giữ khối lỗi trong lúc tự hỏi lại, không nháy về khung xương. */
  hasFailed: boolean
  retry: () => void
}

export interface RestaurantQueue {
  profiles: QueueList<PendingRestaurantItem>
  documents: QueueList<PendingDocumentsItem>
  /** Tổng việc chờ của cả hai hàng; thiếu một hàng thì `undefined`. */
  total: number | undefined
}

export interface AdminQueues {
  restaurants: RestaurantQueue
}

/**
 * Một hàng chờ. `place`: chỗ đang đứng ở trang danh sách, `null` khi ở trang khác. `gcTime: 0`: đổi trang thì giữ con số vừa
 * thấy cho tới khi có số mới, không quay về số cũ trong bản đệm.
 */
function useQueueList<T>(tab: AdminRestaurantsTab, load: (page: number, size: number) => Promise<Page<T>>, place: AdminRestaurantsParams | null): QueueList<T> {
  const { userId, isAdmin } = useAdmin()
  const page = place?.tab === tab ? place.page : 1
  const size = place ? PAGE_SIZE : COUNT_ONLY
  const query = useQuery({
    queryKey: [...adminQueueKey(userId, tab), page, size],
    queryFn: () => load(page - 1, size),
    enabled: isAdmin,
    placeholderData: keepPreviousData,
    gcTime: 0,
    refetchInterval: ADMIN_POLL_MS,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  })
  return {
    count: query.data?.totalElements,
    page: query.data?.size === PAGE_SIZE ? query.data : undefined,
    isPlaceholder: query.isPlaceholderData,
    isError: query.isError,
    error: query.error,
    hasFailed: query.errorUpdateCount > 0,
    retry: () => void query.refetch(),
  }
}

/** Hai hàng chờ của khu quản trị; chỉ `AdminLayout` gọi, trang đọc qua `useRestaurantQueueContext`. */
export function useRestaurantQueue(place: AdminRestaurantsParams | null): RestaurantQueue {
  const profiles = useQueueList("profiles", listPendingRestaurants, place)
  const documents = useQueueList("documents", listPendingDocuments, place)
  const known = profiles.count !== undefined && documents.count !== undefined
  return { profiles, documents, total: known ? profiles.count! + documents.count! : undefined }
}

export function useRestaurantQueueContext(): RestaurantQueue {
  return useOutletContext<AdminQueues>().restaurants
}
