import { useMutation, useQueryClient } from "@tanstack/react-query"
import { useCallback, useRef, useState } from "react"
import { addToCart } from "@/features/cart/api/cartApi"
import type { AddToCartBody, CartView } from "@/features/cart/api/types"
import { cartQueryKey } from "@/features/cart/hooks/useCart"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { menuQueryKey, restaurantQueryKey } from "@/features/restaurants/hooks/useRestaurant"
import { conflictDetailsSchema, readDetails } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"

export interface CurrentRestaurant {
  id: number
  name: string
}

export type AddResult =
  | { kind: "added"; cart: CartView }
  /** Giỏ đang có món của quán khác; `currentRestaurant` null khi `details` sai hình dạng. */
  | { kind: "conflict"; currentRestaurant: CurrentRestaurant | null }

/** Lỗi khiến hộp thoại "Thêm vào giỏ" khóa nút tới khi đóng và mở lại: bấm lại chắc chắn vẫn lỗi. */
const BLOCKING_ADD_CODES = new Set(["DISH_UNAVAILABLE", "RESTAURANT_NOT_ACCEPTING_ORDERS"])

export function blocksAddToCart(error: unknown): boolean {
  return error instanceof ApiError && error.code !== undefined && BLOCKING_ADD_CODES.has(error.code)
}

/** Lỗi khi thêm cho thấy thực đơn hoặc quán đang xem đã cũ (data-model.md mục 9). */
const STALE_MENU_CODES = new Set(["DISH_UNAVAILABLE", "DISH_NOT_FOUND", "RESTAURANT_NOT_ACCEPTING_ORDERS"])

/**
 * Thêm món vào giỏ (C2; D102, D118, FR-021, FR-022).
 * - Thành công: ghi thẳng `CartView` của server vào `["cart", userId]`.
 * - `409 CART_RESTAURANT_CONFLICT`: không ném, trả `conflict` và giữ thân để `confirmReplace` gửi lại đúng thân
 *   kèm `replaceCart: true`; `cancelReplace` bỏ, không gửi gì.
 * - Món hết, món không còn, quán nghỉ: làm mất hiệu lực quán và thực đơn đang xem rồi ném `ApiError`.
 * - Lỗi khác: ném `ApiError` để hộp thoại hiện câu của `commerceErrorMessage(…, "addToCart")`.
 */
export function useAddToCart(restaurantId: number) {
  const { userId } = useCustomer()
  const queryClient = useQueryClient()
  const { mutateAsync, isPending } = useMutation({ mutationFn: addToCart })
  const [conflict, setConflict] = useState<{ currentRestaurant: CurrentRestaurant | null } | null>(null)
  const pendingBody = useRef<AddToCartBody | null>(null)

  const send = useCallback(
    async (body: AddToCartBody): Promise<AddResult> => {
      try {
        const cart = await mutateAsync(body)
        queryClient.setQueryData(cartQueryKey(userId), cart)
        return { kind: "added", cart }
      } catch (raw) {
        const error = normalizeAxiosError(raw)
        if (error.code === "CART_RESTAURANT_CONFLICT" && !body.replaceCart) {
          const currentRestaurant = readDetails(error, conflictDetailsSchema)?.currentRestaurant ?? null
          pendingBody.current = body
          setConflict({ currentRestaurant })
          return { kind: "conflict", currentRestaurant }
        }
        if (error.code !== undefined && STALE_MENU_CODES.has(error.code)) {
          void queryClient.invalidateQueries({ queryKey: restaurantQueryKey(restaurantId) })
          void queryClient.invalidateQueries({ queryKey: menuQueryKey(restaurantId) })
        }
        throw error
      }
    },
    [mutateAsync, queryClient, userId, restaurantId]
  )

  /** Đồng ý "Xóa giỏ và thêm": gửi lại đúng thân đã bị từ chối, kèm `replaceCart: true`. */
  const confirmReplace = useCallback(async (): Promise<AddResult | undefined> => {
    const body = pendingBody.current
    if (!body) return undefined
    const result = await send({ ...body, replaceCart: true })
    pendingBody.current = null
    setConflict(null)
    return result
  }, [send])

  /** "Giữ giỏ cũ": bỏ thân đang chờ, không gửi gì. */
  const cancelReplace = useCallback(() => {
    pendingBody.current = null
    setConflict(null)
  }, [])

  return { submit: send, confirmReplace, cancelReplace, conflict, isPending }
}
