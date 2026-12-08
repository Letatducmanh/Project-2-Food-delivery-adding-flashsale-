import type { PlaceOrderBody } from "@/features/orders/api/types"
import { isRetryableOrderError } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"

/**
 * Khóa chống trùng khi đặt hàng (research.md D105, data-model.md mục 5). Mô-đun thuần.
 * Khóa chỉ được dùng lại khi lần trước lỗi thử lại được (mạng, hết giờ, 503, ORDER_REQUEST_IN_PROGRESS)
 * VÀ thân yêu cầu không đổi; mọi trường hợp khác dùng khóa mới.
 */
export interface OrderAttempt {
  key: string
  fingerprint: string
}

export type AttemptOutcome = { kind: "success" } | { kind: "error"; error: ApiError }

/** JSON ổn định của thân (khóa sắp xếp), gồm `expectedTotal` và mọi trường biểu mẫu. */
export function fingerprint(body: PlaceOrderBody): string {
  const entries = Object.entries(body)
    .filter(([, value]) => value !== undefined)
    .sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0))
  return JSON.stringify(entries)
}

/** `crypto.randomUUID()`: 36 ký tự `[0-9a-f-]`, khớp `[A-Za-z0-9_-]{8,64}` của order-api.md mục 1. */
function newKey(): string {
  return crypto.randomUUID()
}

export function keyFor(prev: OrderAttempt | null, body: PlaceOrderBody): OrderAttempt {
  const fp = fingerprint(body)
  if (prev && prev.fingerprint === fp) return prev
  return { key: newKey(), fingerprint: fp }
}

export function afterResult(prev: OrderAttempt, outcome: AttemptOutcome): OrderAttempt | null {
  if (outcome.kind === "success") return null
  return isRetryableOrderError(outcome.error) ? prev : null
}
