import type { CartView } from "@/features/cart/api/types"

/** Trạng thái giỏ suy ra cho trang giỏ và trang đặt hàng (data-model.md mục 2). */
export type CartReadiness = "empty" | "restaurantClosed" | "hasUnavailable" | "ready"

/**
 * Hàm thuần, thứ tự ưu tiên: trống → quán nghỉ → có món hết → sẵn sàng.
 * KHÔNG đọc hay tính số tiền (FR-026): mọi số tiền hiển thị lấy nguyên từ server.
 */
export function cartReadiness(cart: CartView): CartReadiness {
  if (cart.restaurant === null || cart.items.length === 0) return "empty"
  if (!cart.restaurant.acceptingOrders) return "restaurantClosed"
  if (cart.items.some((item) => !item.available)) return "hasUnavailable"
  return "ready"
}

/** Câu chặn đặt hàng theo `cartReadiness`, dùng chung trang giỏ và trang đặt hàng (US2 kịch bản 13, 14). */
export const READINESS_ALERTS: Record<Exclude<CartReadiness, "empty" | "ready">, string> = {
  hasUnavailable: "Có món đã hết, hãy xóa món đó để đặt hàng",
  restaurantClosed: "Quán đang tạm nghỉ, chưa đặt được",
}
