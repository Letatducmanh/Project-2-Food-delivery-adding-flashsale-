import type { DishApprovalStatus, MerchantDish } from "@/features/merchant-dishes/api/types"

// Món nhìn từ quản trị viên (specs/005-thuc-don/contracts/admin-dish-api.md mục 0).

/** `RESUBMISSION`: món đã từng có quyết định, chủ quán sửa rồi gửi lại. */
export type DishRequestType = "NEW" | "RESUBMISSION"

export interface PendingDishItem {
  id: number
  name: string
  price: number
  restaurantId: number
  restaurantName: string
  /** Lần gửi gần nhất. */
  submittedAt: string
  requestType: DishRequestType
}

export interface AdminDishView extends MerchantDish {
  requestType: DishRequestType
  restaurant: { id: number; name: string; ownerId: number; phone: string; street: string; ward: string; province: string }
}

export interface AdminRestaurantDishItem {
  id: number
  name: string
  price: number
  approvalStatus: DishApprovalStatus
  available: boolean
  updatedAt: string
}
