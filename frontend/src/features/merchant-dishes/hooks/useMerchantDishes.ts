import { useQuery } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { listMerchantDishes } from "@/features/merchant-dishes/api/merchantDishesApi"
import { fetchAllPages } from "@/lib/fetchAllPages"

/** Tiền tố chung của mọi danh sách món của quán; có `userId` để đổi tài khoản không lẫn dữ liệu. */
export function merchantDishesKey(userId: number | null) {
  return ["merchant-dishes", userId] as const
}

/** Toàn bộ món của quán (tải tới trang cuối). Không hỏi định kỳ: tải khi vào trang và khi bị làm mới. */
export function useAllMerchantDishes() {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: [...merchantDishesKey(userId), "all"],
    queryFn: () => fetchAllPages(listMerchantDishes),
    enabled: isMerchant,
  })
}
