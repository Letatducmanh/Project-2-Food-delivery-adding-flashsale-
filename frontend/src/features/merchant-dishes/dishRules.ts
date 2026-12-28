import type { DishApprovalStatus } from "@/features/merchant-dishes/api/types"

/** Thao tác của chủ quán phụ thuộc trạng thái duyệt. Xóa không có ở đây: xóa được ở mọi trạng thái. */
export type DishAction = "edit" | "price" | "category" | "availability"

/** `now`: có hiệu lực ngay, giữ trạng thái duyệt. `review`: món quay về chờ duyệt. `locked`: máy chủ từ chối. */
export type DishEffect = "locked" | "now" | "review"

const EFFECTS: Record<"APPROVED" | "REJECTED", Record<DishAction, DishEffect>> = {
  APPROVED: { edit: "review", price: "now", category: "now", availability: "now" },
  REJECTED: { edit: "review", price: "review", category: "now", availability: "now" },
}

/** Ma trận thao tác theo trạng thái (specs/005-thuc-don/contracts/menu-api.md mục 10); máy chủ vẫn kiểm lại. */
export function dishEffect(action: DishAction, status: DishApprovalStatus): DishEffect {
  return status === "PENDING" || status === "REMOVED" ? "locked" : EFFECTS[status][action]
}
