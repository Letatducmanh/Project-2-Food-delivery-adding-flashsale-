import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { listRestaurants } from "@/features/restaurants/api/restaurantsApi"
import { toApiPage } from "@/features/restaurants/searchParams"

/** Quán mỗi trang ở trang chủ: lưới 4 cột × 3 hàng (D111). */
export const HOME_PAGE_SIZE = 12

/**
 * Danh sách quán ở trang chủ. `cuisine` đã qua `resolveCuisine`; `enabled: false` khi loại hình còn "chờ"
 * danh sách (D107). Giữ dữ liệu trang trước khi chuyển trang để lưới không nhấp nháy.
 */
export function useRestaurants({ cuisine, page }: { cuisine: string | null; page: number }, enabled = true) {
  const key = { cuisine, page: toApiPage(page), size: HOME_PAGE_SIZE }
  return useQuery({
    queryKey: ["restaurants", key],
    queryFn: () => listRestaurants(key),
    enabled,
    placeholderData: keepPreviousData,
  })
}
