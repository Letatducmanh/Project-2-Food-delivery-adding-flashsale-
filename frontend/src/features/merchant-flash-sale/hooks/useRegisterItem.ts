import { useMutation, useQueryClient } from "@tanstack/react-query"
import { useRef } from "react"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { merchantDishesKey } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import { registerItem } from "@/features/merchant-flash-sale/api/merchantFlashSaleApi"
import type { RegisterItemBody, Registration } from "@/features/merchant-flash-sale/api/types"
import { registrationsKey, sessionRegistrationsKey } from "@/features/merchant-flash-sale/hooks/useMerchantFlashSale"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"

export type RegisterResult =
  | { kind: "registered" }
  /** Máy chủ đã ghi nhận từ một lần gửi mà giao diện không biết kết quả. */
  | { kind: "recorded" }
  | { kind: "failed"; error: ApiError }

/** Không biết máy chủ đã lưu hay chưa: mất mạng, hết giờ chờ, 5xx. */
function isUnclear(error: ApiError): boolean {
  return error.kind !== "http" || (error.status !== undefined && error.status >= 500)
}

/**
 * Gửi đăng ký một món, không tự gửi lại. API không có `Idempotency-Key`, nên khi kết quả không rõ thì đọc lại đăng ký của
 * phiên để biết món đã được ghi nhận chưa. Sau mỗi lần gửi tải lại món (giá gốc có thể vừa đổi) và đăng ký.
 */
export function useRegisterItem(sessionId: number) {
  const { userId } = useMerchant()
  const queryClient = useQueryClient()
  const sessionKey = sessionRegistrationsKey(userId, sessionId)
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  /** Món của lần gửi ngay trước nếu lần đó kết thúc không rõ. */
  const unclearDish = useRef<number | null>(null)

  async function send(body: RegisterItemBody): Promise<RegisterResult> {
    const previousUnclear = unclearDish.current === body.dishId
    unclearDish.current = null
    let created: Registration | undefined
    let error: ApiError | undefined
    try {
      created = await registerItem(body)
    } catch (raw) {
      error = normalizeAxiosError(raw)
    }

    if (created) {
      const item = created
      // Khóa món ngay bằng phản hồi, không chờ lượt tải lại; lượt đang chạy bị hủy để không ghi đè.
      await queryClient.cancelQueries({ queryKey: sessionKey })
      queryClient.setQueryData<Registration[]>(sessionKey, (items) => items && [item, ...items])
    }
    void queryClient.invalidateQueries({ queryKey: merchantDishesKey(userId) })
    const reloaded = queryClient.invalidateQueries({ queryKey: registrationsKey(userId) })
    if (!error) return { kind: "registered" }

    if (error.code === "ITEM_ALREADY_REGISTERED" && previousUnclear) return { kind: "recorded" }
    if (isUnclear(error)) {
      await reloaded
      const saved = queryClient.getQueryData<Registration[]>(sessionKey)?.some((item) => item.dishId === body.dishId)
      if (saved) return { kind: "recorded" }
      unclearDish.current = body.dishId
    }
    return { kind: "failed", error }
  }

  const mutation = useMutation({ mutationFn: send })

  return {
    /** `null` khi một lần gửi khác chưa xong. */
    async register(body: RegisterItemBody): Promise<RegisterResult | null> {
      if (busy.current) return null
      busy.current = true
      try {
        return await mutation.mutateAsync(body)
      } finally {
        busy.current = false
      }
    },
    pending: mutation.isPending,
  }
}
