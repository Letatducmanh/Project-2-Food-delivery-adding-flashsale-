import { useQuery } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { getMyRestaurant } from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import { isWaitingForAdmin } from "@/features/merchant-restaurant/profileRules"

const WATCH_INTERVAL_MS = 15_000

export function myRestaurantQueryKey(userId: number | null) {
  return ["merchant-restaurant", userId] as const
}

export interface MyRestaurantOptions {
  /** Vào khu chủ quán thì tải lại; chỉ khung `MerchantLayout` truyền. */
  onEnter?: boolean
  /** Hỏi lại định kỳ trong lúc chờ quản trị viên duyệt; chỉ trang hồ sơ truyền. Tab ẩn thì ngừng. */
  watch?: boolean
}

/**
 * Hồ sơ quán; `data === null` là chưa nộp hồ sơ. Không tải lại khi đổi trang: chỉ tải khi tab hiện lại, khi vào khu chủ
 * quán (`onEnter`) và khi đang chờ duyệt ở trang hồ sơ (`watch`).
 */
export function useMyRestaurant({ onEnter = false, watch = false }: MyRestaurantOptions = {}) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: myRestaurantQueryKey(userId),
    queryFn: getMyRestaurant,
    enabled: isMerchant,
    staleTime: Infinity,
    refetchOnMount: (query) => (onEnter || (watch && isWaitingForAdmin(query.state.data)) ? "always" : true),
    refetchOnWindowFocus: "always",
    refetchInterval: (query) => (watch && isWaitingForAdmin(query.state.data) ? WATCH_INTERVAL_MS : false),
  })
}
