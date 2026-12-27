import { useCallback, useRef, useState } from "react"
import { reserve } from "@/features/flash-sale/api/flashSaleApi"
import type { ReserveBody, ReservedResponse } from "@/features/flash-sale/api/types"
import { isUnclear, reserveFailure, type ReserveFailure } from "@/features/flash-sale/purchaseView"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"

export type ReserveResult =
  | { kind: "reserved"; reservation: ReservedResponse }
  /** `quantity` là số của lần gửi không rõ kết quả; `null` khi các lần đó chọn số khác nhau nên không biết số nào được giữ. */
  | { kind: "recovered"; reservationId: string; quantity: number | null }
  | (Exclude<ReserveFailure, { kind: "recovered" }> & { error: ApiError })

/**
 * Giữ suất. Không ném lỗi và không bao giờ tự gửi lại. Đang gửi mà gọi thêm thì trả `null`, không gửi yêu cầu thứ hai.
 * Nhớ lần gửi ngay trước có rõ kết quả không, để nhận ra `ALREADY_RESERVED` do chính lần đó.
 */
export function useReserve() {
  const inflight = useRef(false)
  const unclear = useRef<{ quantity: number | null } | null>(null)
  const [isPending, setPending] = useState(false)

  const send = useCallback(async (body: ReserveBody): Promise<ReserveResult | null> => {
    if (inflight.current) return null
    inflight.current = true
    setPending(true)
    const previous = unclear.current
    unclear.current = null
    try {
      return { kind: "reserved", reservation: await reserve(body) }
    } catch (raw) {
      const error = normalizeAxiosError(raw)
      if (isUnclear(error)) {
        unclear.current = { quantity: previous && previous.quantity !== body.quantity ? null : body.quantity }
      }
      const failure = reserveFailure(error, previous !== null)
      return failure.kind === "recovered" ? { ...failure, quantity: previous?.quantity ?? null } : { ...failure, error }
    } finally {
      inflight.current = false
      setPending(false)
    }
  }, [])

  return { send, isPending }
}
