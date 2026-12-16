import { useQueryClient } from "@tanstack/react-query"
import { useCallback, useRef, useState } from "react"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { cartViewSchema, EMPTY_CART, type CartView } from "@/features/cart/api/types"
import { cartQueryKey } from "@/features/cart/hooks/useCart"
import { placeOrder } from "@/features/orders/api/ordersApi"
import { removedLinesSchema, type PlaceOrderBody, type RemovedLine } from "@/features/orders/api/types"
import { afterResult, keyFor, type OrderAttempt } from "@/features/orders/orderAttempt"
import { isRetryableOrderError, readDetails } from "@/lib/commerceErrors"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"
import { z } from "zod"

export type PlaceOrderResult =
  | { kind: "placed"; id: number }
  /** Tổng đổi: `cart` là giỏ mới từ `details.cart` (null khi sai hình dạng); `previousTotal` là tổng đã gửi. */
  | { kind: "priceChanged"; previousTotal: number; cart: CartView | null }
  /** Có món bị bỏ khỏi giỏ; `cart` là giỏ còn lại. */
  | { kind: "dishUnavailable"; removedLines: RemovedLine[]; cart: CartView | null }
  /** Lỗi khác; `retryable` theo D105 (mạng, hết giờ, 503, `ORDER_REQUEST_IN_PROGRESS`). */
  | { kind: "error"; error: ApiError; retryable: boolean }

const cartDetailsSchema = z.object({ cart: cartViewSchema })
const removedDetailsSchema = z.object({ removedLines: removedLinesSchema })

/**
 * Đặt hàng COD hoặc VNPay (O1; D105, D119, FR-010, FR-028, FR-029; 012 FR-511: hành vi không đổi, chỉ thêm VNPAY ở thân).
 * Không ném lỗi: trả `PlaceOrderResult`.
 * - Khóa `Idempotency-Key` giữ trong `useRef` theo `orderAttempt` (dùng lại chỉ khi lỗi thử lại được và thân không đổi).
 * - Đang chờ: lời gọi thứ hai nhận lại đúng lời hứa đang chạy, không gửi thêm yêu cầu.
 * - `201`/`200`: giỏ thành `EMPTY_CART`, ghi đơn vào `["order", userId, id]`, làm mất hiệu lực `["orders", userId]`.
 * - `PRICE_CHANGED`, `DISH_UNAVAILABLE`: ghi `details.cart` vào `["cart", userId]`.
 * - `retry()` gửi lại thân của lần trước (cùng khóa nếu lần trước thử lại được).
 */
export function usePlaceOrder() {
  const { userId } = useCustomer()
  const queryClient = useQueryClient()
  const attempt = useRef<OrderAttempt | null>(null)
  const lastBody = useRef<PlaceOrderBody | null>(null)
  const inflight = useRef<Promise<PlaceOrderResult> | null>(null)
  const [isPending, setPending] = useState(false)

  const run = useCallback(
    async (body: PlaceOrderBody): Promise<PlaceOrderResult> => {
      const current = keyFor(attempt.current, body)
      attempt.current = current
      lastBody.current = body
      try {
        const order = await placeOrder(body, current.key)
        attempt.current = afterResult(current, { kind: "success" })
        queryClient.setQueryData(cartQueryKey(userId), EMPTY_CART)
        queryClient.setQueryData(["order", userId, order.id], order)
        void queryClient.invalidateQueries({ queryKey: ["orders", userId] })
        return { kind: "placed", id: order.id }
      } catch (raw) {
        const error = normalizeAxiosError(raw)
        attempt.current = afterResult(current, { kind: "error", error })
        const cart = error.code === "PRICE_CHANGED" || error.code === "DISH_UNAVAILABLE"
          ? (readDetails(error, cartDetailsSchema)?.cart ?? null)
          : null
        if (cart) queryClient.setQueryData(cartQueryKey(userId), cart)
        if (error.code === "PRICE_CHANGED") {
          return { kind: "priceChanged", previousTotal: body.expectedTotal, cart }
        }
        if (error.code === "DISH_UNAVAILABLE") {
          const removedLines = readDetails(error, removedDetailsSchema)?.removedLines ?? []
          return { kind: "dishUnavailable", removedLines, cart }
        }
        return { kind: "error", error, retryable: isRetryableOrderError(error) }
      }
    },
    [queryClient, userId]
  )

  const place = useCallback(
    (body: PlaceOrderBody): Promise<PlaceOrderResult> => {
      if (inflight.current) return inflight.current
      setPending(true)
      const promise = run(body).finally(() => {
        inflight.current = null
        setPending(false)
      })
      inflight.current = promise
      return promise
    },
    [run]
  )

  const retry = useCallback((): Promise<PlaceOrderResult> | undefined => {
    return lastBody.current ? place(lastBody.current) : undefined
  }, [place])

  return { place, retry, isPending }
}
