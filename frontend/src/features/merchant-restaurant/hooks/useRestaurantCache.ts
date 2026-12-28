import { useQueryClient } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { getMyRestaurant } from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import type { RestaurantView } from "@/features/merchant-restaurant/api/types"
import { myRestaurantQueryKey } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { cacheDelivered } from "@/lib/queryClient"

/**
 * Mọi lần ghi có gửi hoặc làm tăng `version` của quán chạy lần lượt (`scope` của TanStack Query), kể cả công tắc nhận đơn:
 * hai lần ghi cùng lúc thì lần sau mang `version` cũ và tự nhận `STALE_VERSION`.
 */
export const RESTAURANT_WRITES = { id: "merchant-restaurant" }

/** Bản đệm hồ sơ quán. Ghi vào thì hủy lượt đọc đang chạy, để phản hồi cũ về muộn không ghi đè. */
export function useRestaurantCache() {
  const { userId } = useMerchant()
  const queryClient = useQueryClient()
  const queryKey = myRestaurantQueryKey(userId)
  const cancelReads = () => queryClient.cancelQueries({ queryKey })

  async function put(restaurant: RestaurantView | null) {
    await cancelReads()
    queryClient.setQueryData(queryKey, restaurant)
    await cacheDelivered()
  }

  return {
    cancelReads,
    put,
    latest: () => queryClient.getQueryData<RestaurantView | null>(queryKey),
    /** Gọi thẳng, không dùng lượt đọc đang chạy: lượt đó có thể đã đọc trước khi máy chủ lưu. */
    async reload(): Promise<RestaurantView | null> {
      const restaurant = await getMyRestaurant()
      await put(restaurant)
      return restaurant
    },
    /** Tải lại mà không chờ. */
    refresh: () => void queryClient.invalidateQueries({ queryKey }),
  }
}
