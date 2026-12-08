import { useMutation, useQueryClient } from "@tanstack/react-query"
import { updateCartLine } from "@/features/cart/api/cartApi"
import type { UpdateCartLineBody } from "@/features/cart/api/types"
import { cartQueryKey } from "@/features/cart/hooks/useCart"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { normalizeAxiosError } from "@/lib/errors"

/** Lỗi sửa dòng cho thấy giỏ trên màn hình đã cũ: gọi lại `GET /cart` (D118). */
export const STALE_CART_CODES = new Set(["CART_LINE_NOT_FOUND", "CART_QUANTITY_EXCEEDED"])

/**
 * Sửa số lượng hoặc ghi chú của một dòng (C3). Mỗi dòng dùng một bản hook riêng nên `isPending` là của dòng đó.
 * Không cập nhật lạc quan: số hiển thị là số server trả, ghi thẳng vào `["cart", userId]`.
 */
export function useUpdateCartLine() {
  const { userId } = useCustomer()
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ lineId, body }: { lineId: string; body: UpdateCartLineBody }) => updateCartLine(lineId, body),
    onSuccess: (cart) => queryClient.setQueryData(cartQueryKey(userId), cart),
    onError: (raw) => {
      const error = normalizeAxiosError(raw)
      if (error.code !== undefined && STALE_CART_CODES.has(error.code)) {
        void queryClient.invalidateQueries({ queryKey: cartQueryKey(userId) })
      }
    },
  })
}
