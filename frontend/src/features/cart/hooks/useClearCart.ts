import { useMutation, useQueryClient } from "@tanstack/react-query"
import { clearCart } from "@/features/cart/api/cartApi"
import { EMPTY_CART } from "@/features/cart/api/types"
import { cartQueryKey } from "@/features/cart/hooks/useCart"
import { useCustomer } from "@/features/auth/hooks/useCustomer"

/** Xóa cả giỏ (C5, `204`): ghi giỏ rỗng chuẩn `EMPTY_CART` vào `["cart", userId]`. */
export function useClearCart() {
  const { userId } = useCustomer()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: clearCart,
    onSuccess: () => queryClient.setQueryData(cartQueryKey(userId), EMPTY_CART),
  })
}
