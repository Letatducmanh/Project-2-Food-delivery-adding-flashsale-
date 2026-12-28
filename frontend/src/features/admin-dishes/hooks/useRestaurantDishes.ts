import { useQuery } from "@tanstack/react-query"
import { listDishesOfRestaurant } from "@/features/admin-dishes/api/adminDishesApi"
import { restaurantDishesKey } from "@/features/admin-dishes/hooks/adminDishKeys"
import { getAdminRestaurant } from "@/features/admin-restaurants/api/adminRestaurantsApi"
import { ADMIN_PAGE_SIZE, toQueueList } from "@/features/admin-shared/hooks/useQueueList"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { DishApprovalStatus } from "@/features/merchant-dishes/api/types"
import { listRestaurants } from "@/features/restaurants/api/restaurantsApi"
import { toApiPage } from "@/features/restaurants/searchParams"

// Ba lượt đọc của thẻ "Món theo quán": không hỏi lại định kỳ, chỉ tải lại khi tab hiện lại (và sau mỗi thao tác với món).

/** Quán để chọn: đường công khai, chỉ có quán đã duyệt; quán chưa duyệt chưa có món. */
export function useRestaurantPicker(q: string | null, page: number) {
  const { isAdmin } = useAdmin()
  return toQueueList(
    useQuery({
      queryKey: ["admin-restaurant-picker", q, page],
      queryFn: () => listRestaurants({ q, page: toApiPage(page), size: ADMIN_PAGE_SIZE }),
      enabled: isAdmin,
      // Đổi trang thì giữ trang cũ; đổi từ khóa thì không để kết quả của từ khóa trước dưới từ khóa mới.
      placeholderData: (previous, query) => (query?.queryKey[1] === q ? previous : undefined),
      gcTime: 0,
      refetchOnWindowFocus: true,
    })
  )
}

/** Tên của quán đang chọn. */
export function useChosenRestaurant(id: number) {
  const { userId, isAdmin } = useAdmin()
  return useQuery({
    queryKey: ["admin-chosen-restaurant", userId, id],
    queryFn: () => getAdminRestaurant(id),
    enabled: isAdmin,
    gcTime: 0,
    refetchOnWindowFocus: true,
  })
}

export function useRestaurantDishes(restaurantId: number, status: DishApprovalStatus | null, page: number) {
  const { userId, isAdmin } = useAdmin()
  const prefix = [...restaurantDishesKey(userId, restaurantId), status]
  return toQueueList(
    useQuery({
      queryKey: [...prefix, page],
      queryFn: () => listDishesOfRestaurant(restaurantId, status, toApiPage(page), ADMIN_PAGE_SIZE),
      enabled: isAdmin,
      // Chỉ giữ trang trước của cùng quán, cùng bộ lọc.
      placeholderData: (previous, query) => (prefix.every((part, index) => query?.queryKey[index] === part) ? previous : undefined),
      gcTime: 0,
      refetchOnWindowFocus: true,
    })
  )
}
