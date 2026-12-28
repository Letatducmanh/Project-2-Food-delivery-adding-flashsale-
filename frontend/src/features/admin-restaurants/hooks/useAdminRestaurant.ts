import { useQuery } from "@tanstack/react-query"
import { getAdminRestaurant } from "@/features/admin-restaurants/api/adminRestaurantsApi"
import { adminRestaurantKey } from "@/features/admin-restaurants/hooks/adminRestaurantKeys"
import { ADMIN_POLL_MS } from "@/features/admin-restaurants/hooks/useRestaurantQueue"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import { isWaitingForAdmin } from "@/features/merchant-restaurant/profileRules"

/**
 * Hồ sơ của một quán; `id` null → không gọi API. Hỏi lại định kỳ khi còn việc chờ hoặc lần hỏi trước bị lỗi, tab ẩn thì ngừng.
 * `gcTime: 0`: mở lại thì đọc mới, không quyết định trên bản cũ.
 */
export function useAdminRestaurant(id: number | null) {
  const { userId, isAdmin } = useAdmin()
  return useQuery({
    queryKey: adminRestaurantKey(userId, id),
    queryFn: () => getAdminRestaurant(id as number),
    enabled: isAdmin && id !== null,
    gcTime: 0,
    refetchInterval: ({ state }) => (isWaitingForAdmin(state.data) || (state.data && state.status === "error") ? ADMIN_POLL_MS : false),
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  })
}
