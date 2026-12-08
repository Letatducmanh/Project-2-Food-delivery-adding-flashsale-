import { useQuery } from "@tanstack/react-query"
import { getMenu, getRestaurant } from "@/features/restaurants/api/restaurantsApi"

/** Khóa theo data-model.md mục 9; P2 làm mới hai khóa này sau lỗi thêm món (D102). */
export function restaurantQueryKey(id: number | null) {
  return ["restaurant", id] as const
}

export function menuQueryKey(id: number | null) {
  return ["menu", id] as const
}

/** Chi tiết quán; `id` null (mã trên URL sai) → không gọi server. */
export function useRestaurant(id: number | null) {
  return useQuery({
    queryKey: restaurantQueryKey(id),
    queryFn: () => getRestaurant(id as number),
    enabled: id !== null,
  })
}

/** Thực đơn công khai; `id` null → không gọi server. */
export function useMenu(id: number | null) {
  return useQuery({
    queryKey: menuQueryKey(id),
    queryFn: () => getMenu(id as number),
    enabled: id !== null,
  })
}
