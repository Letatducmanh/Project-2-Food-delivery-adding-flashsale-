import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { getMerchantDish, getMerchantDishImage, listMerchantDishes } from "@/features/merchant-dishes/api/merchantDishesApi"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { fetchAllPages } from "@/lib/fetchAllPages"

/** Nhịp hỏi lại danh sách: kết quả duyệt do quản trị viên đổi. */
export const MERCHANT_DISHES_POLL_MS = 15_000

/** Nhỏ vì mỗi món chưa duyệt là một lượt tải ảnh có đăng nhập, tính vào giới hạn 10 yêu cầu/giây của Gateway. */
export const DISHES_PAGE_SIZE = 10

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

/** Một trang của bảng món, `page` tính từ 1. */
export function useMerchantDishPage(page: number) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: [...merchantDishesKey(userId), "page", page],
    queryFn: () => listMerchantDishes(page - 1, DISHES_PAGE_SIZE),
    enabled: isMerchant,
    placeholderData: keepPreviousData,
    // Tab ẩn thì ngừng hỏi, tab hiện lại thì hỏi ngay.
    refetchInterval: MERCHANT_DISHES_POLL_MS,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: "always",
  })
}

/** Một món để sửa. Không hỏi định kỳ. */
export function useMerchantDish(id: number) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: [...merchantDishesKey(userId), "dish", id],
    queryFn: () => getMerchantDish(id),
    enabled: isMerchant,
  })
}

/**
 * Ảnh có đăng nhập, chỉ cho món chưa được duyệt (khách chưa xem được nên không có đường công khai). Khóa riêng để ghi món
 * không tải lại ảnh; đổi ảnh thì món được gửi duyệt lại nên `submittedAt` đổi theo.
 */
export function useMerchantDishImage({ id, submittedAt, approvalStatus }: MerchantDish) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: ["merchant-dish-image", userId, id, submittedAt],
    queryFn: () => getMerchantDishImage(id),
    enabled: isMerchant && approvalStatus !== "APPROVED",
    staleTime: Infinity,
  })
}
