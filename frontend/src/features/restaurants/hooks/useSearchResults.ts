import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { listRestaurants, searchDishes } from "@/features/restaurants/api/restaurantsApi"
import { toApiPage, type SearchParams } from "@/features/restaurants/searchParams"

/** Tab Quán: lưới 3 cột × 4 hàng; tab Món: 10 hàng (D111). */
export const SEARCH_RESTAURANT_PAGE_SIZE = 12
export const SEARCH_DISH_PAGE_SIZE = 10

/**
 * Kết quả tìm kiếm: hai truy vấn song song để có số cho cả hai tab (D102). `page` chỉ áp cho tab đang mở,
 * tab kia lấy trang đầu. Món chỉ gọi khi có `q` hợp lệ. `cuisine` đã qua `resolveCuisine`; trang truyền
 * `enabled: false` khi loại hình còn "chờ" hoặc chưa có từ khóa.
 */
export function useSearchResults(params: SearchParams, enabled = true) {
  const { q, cuisine, minPrice, maxPrice, tab, page } = params
  const filters = { q, cuisine, minPrice, maxPrice }
  const restaurantKey = { ...filters, page: tab === "quan" ? toApiPage(page) : 0, size: SEARCH_RESTAURANT_PAGE_SIZE }
  const dishKey = { ...filters, page: tab === "mon" ? toApiPage(page) : 0, size: SEARCH_DISH_PAGE_SIZE }

  const restaurants = useQuery({
    queryKey: ["search", "restaurants", restaurantKey],
    queryFn: () => listRestaurants(restaurantKey),
    enabled,
    placeholderData: keepPreviousData,
  })
  const dishes = useQuery({
    queryKey: ["search", "dishes", dishKey],
    queryFn: () => searchDishes({ ...dishKey, q: q ?? "" }),
    enabled: enabled && q !== null,
    placeholderData: keepPreviousData,
  })
  return { restaurants, dishes }
}
