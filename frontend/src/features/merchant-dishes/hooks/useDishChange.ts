import { useRef, useState } from "react"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { dishEffect, type DishAction } from "@/features/merchant-dishes/dishRules"
import { useDishWriter } from "@/features/merchant-dishes/hooks/useDishWriter"
import { commerceErrorMessage, DISH_LOCK_MESSAGES } from "@/lib/commerceErrors"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"

export interface UseDishChangeOptions {
  /** Món lúc mở hộp thoại. */
  initial: MerchantDish
  action: DishAction
  /** Xong, hoặc không làm tiếp được nữa: `problem` là câu báo ở đầu trang. */
  onClose: (problem?: string) => void
  /** Lỗi còn sửa được trong hộp thoại. */
  onError?: (error: ApiError) => void
}

/**
 * Một lần đổi giá hoặc danh mục trong hộp thoại. Giữ bản món lúc mở để máy chủ phát hiện được món vừa đổi ở nơi khác; khi
 * đó nạp bản mới, giữ hộp thoại, lần bấm sau dùng `version` mới.
 */
export function useDishChange({ initial, action, onClose, onError }: UseDishChangeOptions) {
  const writer = useDishWriter()
  const [dish, setDish] = useState(initial)
  const [error, setError] = useState<string | undefined>(undefined)
  const [pending, setPending] = useState(false)
  /** Khóa tức thì; xong thì khóa luôn vì nút còn bấm được lúc hộp thoại đang mờ dần. */
  const busy = useRef(false)

  /** Trả câu báo nếu phải đóng hộp thoại. */
  async function handle(failure: ApiError): Promise<string | undefined> {
    const text = commerceErrorMessage(failure, "merchantDish")
    if (failure.code === "DISH_LOCKED" || failure.code === "DISH_REMOVED" || failure.code === "DISH_NOT_FOUND") return text
    if (failure.code === "STALE_VERSION") {
      try {
        const fresh = await writer.reload(dish.id)
        const status = fresh.approvalStatus
        if (dishEffect(action, status) === "locked" && (status === "PENDING" || status === "REMOVED")) return DISH_LOCK_MESSAGES[status]
        setDish(fresh)
      } catch (raw) {
        const reloadError = normalizeAxiosError(raw)
        if (reloadError.code === "DISH_NOT_FOUND") return commerceErrorMessage(reloadError, "merchantDish")
      }
    }
    setError(text)
    onError?.(failure)
    return undefined
  }

  async function submit(request: (id: number, version: number) => Promise<MerchantDish>) {
    if (busy.current) return
    busy.current = true
    setPending(true)
    setError(undefined)
    try {
      await writer.save(() => request(dish.id, dish.version))
      onClose()
    } catch (raw) {
      const problem = await handle(normalizeAxiosError(raw))
      if (problem) onClose(problem)
      else busy.current = false
    }
    setPending(false)
  }

  return { dish, error, pending, submit }
}
