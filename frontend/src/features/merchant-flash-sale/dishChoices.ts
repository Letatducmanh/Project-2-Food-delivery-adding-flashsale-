import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import type { Registration } from "@/features/merchant-flash-sale/api/types"

export interface DishChoice {
  dish: MerchantDish
  /** Nhãn của món không chọn được nữa vì đã có đăng ký trong phiên; `null` là chọn được. */
  lock: "Đã đăng ký" | "Đã bị từ chối" | null
}

/** Món đã duyệt của quán: chọn được đứng trước, trong mỗi nhóm giữ thứ tự máy chủ. Đăng ký bị từ chối cũng không gửi lại được. */
export function dishChoices(dishes: MerchantDish[], registrations: Registration[]): DishChoice[] {
  const statusOf = new Map(registrations.map((item) => [item.dishId, item.status]))
  const choices = dishes
    .filter((dish) => dish.approvalStatus === "APPROVED")
    .map((dish): DishChoice => {
      const status = statusOf.get(dish.id)
      return { dish, lock: status === undefined ? null : status === "REJECTED" ? "Đã bị từ chối" : "Đã đăng ký" }
    })
  return [...choices.filter((choice) => choice.lock === null), ...choices.filter((choice) => choice.lock !== null)]
}
