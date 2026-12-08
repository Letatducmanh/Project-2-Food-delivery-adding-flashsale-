import { useQuery } from "@tanstack/react-query"
import { getCuisineTypes } from "@/features/restaurants/api/restaurantsApi"

const TEN_MINUTES = 10 * 60 * 1000

/** Loại hình ít đổi: giữ 10 phút (data-model.md mục 9, D102). */
export function useCuisineTypes() {
  return useQuery({ queryKey: ["cuisine-types"], queryFn: getCuisineTypes, staleTime: TEN_MINUTES })
}
