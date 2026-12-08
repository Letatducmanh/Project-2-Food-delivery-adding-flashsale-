import { useMutation, useQueryClient } from "@tanstack/react-query"
import { removeCartLine } from "@/features/cart/api/cartApi"
import { cartQueryKey } from "@/features/cart/hooks/useCart"
import { STALE_CART_CODES } from "@/features/cart/hooks/useUpdateCartLine"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { normalizeAxiosError } from "@/lib/errors"

/** Xóa một dòng (C4), không hỏi xác nhận (D118). Ghi `CartView` của server; dòng đã mất → gọi lại `GET /cart`. */
export function useRemoveCartLine() {
  const { userId } = useCustomer()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: (lineId: string) => removeCartLine(lineId),
    onSuccess: (cart) => queryClient.setQueryData(cartQueryKey(userId), cart),
    onError: (raw) => {
      const error = normalizeAxiosError(raw)
      if (error.code !== undefined && STALE_CART_CODES.has(error.code)) {
        void queryClient.invalidateQueries({ queryKey: cartQueryKey(userId) })
      }
    },
  })
}
