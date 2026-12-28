import { useRef } from "react"
import { createDish } from "@/features/merchant-dishes/api/merchantDishesApi"
import type { CreateDishBody, MerchantDish } from "@/features/merchant-dishes/api/types"
import { useDishWriter } from "@/features/merchant-dishes/hooks/useDishWriter"
import { useAllMerchantDishes } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"

export type CreateDishResult =
  /** Kể cả khi mất phản hồi nhưng đọc lại thấy món đã được lưu. */
  | { kind: "saved" }
  /** Không biết máy chủ đã lưu hay chưa. */
  | { kind: "unknown" }
  | { kind: "failed"; error: ApiError }

interface Attempt {
  name: string
  price: number
  /** Mã các món có trước lúc gửi; `undefined` khi chưa tải được danh sách. */
  before: ReadonlySet<number> | undefined
}

/**
 * Thêm món, không tự gửi lại. API không có `Idempotency-Key` nên gửi lại sau khi mất phản hồi có thể tạo món trùng: kết quả
 * không rõ (mất mạng, hết giờ chờ, 5xx) thì đọc lại danh sách để tìm món vừa gửi.
 */
export function useCreateDish() {
  const writer = useDishWriter()
  const { data, isSuccess, isFetchedAfterMount } = useAllMerchantDishes()
  // Danh sách còn trong bộ nhớ đệm có thể cũ hơn trang này: món thêm ở tab khác sẽ bị nhận nhầm là món vừa gửi.
  const known = isSuccess && isFetchedAfterMount ? data : undefined
  /** Lần gửi trước nếu chưa rõ kết quả. */
  const unclear = useRef<Attempt | null>(null)

  async function lookUp({ name, price, before }: Attempt): Promise<"saved" | "absent" | "unknown"> {
    let dishes: MerchantDish[]
    try {
      dishes = await writer.reloadAll()
    } catch {
      return "unknown"
    }
    const twins = dishes.filter((dish) => dish.approvalStatus === "PENDING" && dish.name === name && dish.price === price)
    if (twins.length === 0) return "absent"
    if (!before) return "unknown"
    return twins.some((dish) => !before.has(dish.id)) ? "saved" : "absent"
  }

  return async function create(body: CreateDishBody): Promise<CreateDishResult> {
    const previous = unclear.current
    unclear.current = null
    // Gửi lại đúng món đó: lần trước có thể đã được lưu sau khi giao diện ngừng chờ.
    if (previous?.name === body.name && previous.price === body.price && (await lookUp(previous)) === "saved") {
      return { kind: "saved" }
    }
    const attempt: Attempt = { name: body.name, price: body.price, before: known && new Set(known.map((dish) => dish.id)) }
    try {
      await writer.save(() => createDish(body))
      return { kind: "saved" }
    } catch (raw) {
      const error = normalizeAxiosError(raw)
      if (error.kind === "http" && (error.status === undefined || error.status < 500)) return { kind: "failed", error }
      const found = await lookUp(attempt)
      if (found === "saved") return { kind: "saved" }
      unclear.current = attempt
      return found === "unknown" ? { kind: "unknown" } : { kind: "failed", error }
    }
  }
}
