import { useQuery } from "@tanstack/react-query"
import { getCart } from "@/features/cart/api/cartApi"
import { useCustomer } from "@/features/auth/hooks/useCustomer"

/** Khóa truy vấn giỏ: có `userId` để đổi tài khoản không lẫn dữ liệu (data-model.md mục 9, D102). */
export function cartQueryKey(userId: number | null) {
  return ["cart", userId] as const
}

/**
 * Giỏ của khách hàng đang đăng nhập. Chỉ gọi khi là khách hàng (không gọi lúc đang khôi phục phiên, D101);
 * làm mới khi tab hiện lại vì giỏ có thể đổi ở tab khác (FR-023).
 */
export function useCart() {
  const { userId, isCustomer } = useCustomer()
  return useQuery({
    queryKey: cartQueryKey(userId),
    queryFn: getCart,
    enabled: isCustomer,
    refetchOnWindowFocus: true,
  })
}
