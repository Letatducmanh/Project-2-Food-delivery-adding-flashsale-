import { useQuery } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { getMyRestaurant } from "@/features/merchant-restaurant/api/merchantRestaurantApi"

export function myRestaurantQueryKey(userId: number | null) {
  return ["merchant-restaurant", userId] as const
}

/**
 * Hồ sơ quán; `data === null` là chưa nộp hồ sơ. Không hỏi định kỳ và không tải lại khi đổi trang: chỉ tải khi tab hiện
 * lại và khi vào khu chủ quán (`onEnter`, chỉ khung `MerchantLayout` truyền).
 */
export function useMyRestaurant({ onEnter = false }: { onEnter?: boolean } = {}) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: myRestaurantQueryKey(userId),
    queryFn: getMyRestaurant,
    enabled: isMerchant,
    staleTime: Infinity,
    refetchOnMount: onEnter ? "always" : true,
    refetchOnWindowFocus: "always",
  })
}
