import { useQuery, useQueryClient } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { getRestaurantImage } from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import type { ImageSlot } from "@/features/merchant-restaurant/api/types"

/** Khóa riêng, không chung gốc với hồ sơ và không có `version`: tải lại hồ sơ hay gạt công tắc thì không tải lại ảnh. */
const imageKey = (userId: number | null, slot: ImageSlot) => ["merchant-restaurant-image", userId, slot] as const

/** Logo hoặc ảnh bìa, tải kèm token. Chỉ gọi khi quán có ảnh; mỗi lần vào trang tải lại một lần. */
export function useRestaurantImage(slot: ImageSlot, present: boolean) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: imageKey(userId, slot),
    queryFn: () => getRestaurantImage(slot),
    enabled: isMerchant && present,
    staleTime: Infinity,
    refetchOnMount: "always",
  })
}

export function useRestaurantImageCache() {
  const { userId } = useMerchant()
  const queryClient = useQueryClient()
  return {
    /** Ảnh vừa tải lên, khỏi tải về lại. */
    async put(slot: ImageSlot, file: File) {
      await queryClient.cancelQueries({ queryKey: imageKey(userId, slot) })
      queryClient.setQueryData<Blob>(imageKey(userId, slot), file)
    },
    remove: (slot: ImageSlot) => queryClient.removeQueries({ queryKey: imageKey(userId, slot) }),
  }
}
