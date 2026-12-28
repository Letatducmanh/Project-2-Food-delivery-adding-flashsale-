import { submitRestaurant } from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import type { SubmitRestaurantBody } from "@/features/merchant-restaurant/api/types"
import { useRestaurantCache } from "@/features/merchant-restaurant/hooks/useRestaurantCache"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"

export type SubmitOutcome =
  /** Hồ sơ đã có ở máy chủ và trong bản đệm, kể cả khi mất phản hồi hoặc đã nộp từ trước. */
  | { kind: "saved" }
  /** Không biết máy chủ đã lưu hay chưa. */
  | { kind: "unknown" }
  | { kind: "failed"; error: ApiError }

/** Nộp hồ sơ lần đầu, không tự gửi lại. Mỗi tài khoản một hồ sơ nên kết quả không rõ thì tải lại là biết. */
export function useSubmitRestaurant() {
  const cache = useRestaurantCache()

  return async function submit(body: SubmitRestaurantBody): Promise<SubmitOutcome> {
    await cache.cancelReads()
    try {
      await cache.put(await submitRestaurant(body))
      return { kind: "saved" }
    } catch (raw) {
      const error = normalizeAxiosError(raw)
      const unclear = error.kind !== "http" || error.status === undefined || error.status >= 500
      if (!unclear && error.code !== "RESTAURANT_ALREADY_EXISTS") return { kind: "failed", error }
      try {
        return (await cache.reload()) ? { kind: "saved" } : { kind: "failed", error }
      } catch {
        cache.refresh()
        return { kind: "unknown" }
      }
    }
  }
}
