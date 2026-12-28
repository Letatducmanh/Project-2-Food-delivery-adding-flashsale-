import { useMutation, useQueryClient } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { setOperatingStatus } from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import { myRestaurantQueryKey } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { RESTAURANT_WRITES } from "@/features/merchant-restaurant/hooks/useRestaurantCache"

/**
 * Bật hoặc tạm ngưng nhận đơn. Không đổi lạc quan. Thành công ghi cả `RestaurantView` vì `version` đã đổi; lỗi thì tải
 * lại hồ sơ để giao diện khớp máy chủ. Lượt tải đang chạy bị hủy để phản hồi cũ không ghi đè. Trang hồ sơ đang ghi thì chờ
 * tới lượt.
 */
export function useSetOperatingStatus() {
  const { userId } = useMerchant()
  const queryClient = useQueryClient()
  const queryKey = myRestaurantQueryKey(userId)
  return useMutation({
    scope: RESTAURANT_WRITES,
    mutationFn: setOperatingStatus,
    onMutate: () => queryClient.cancelQueries({ queryKey }),
    onSuccess: async (restaurant) => {
      await queryClient.cancelQueries({ queryKey })
      queryClient.setQueryData(queryKey, restaurant)
    },
    onError: () => {
      void queryClient.invalidateQueries({ queryKey })
    },
  })
}
