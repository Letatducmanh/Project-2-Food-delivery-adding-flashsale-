import type { AdminDishView, AdminRestaurantDishItem, PendingDishItem } from "@/features/admin-dishes/api/types"
import type { TaskState } from "@/features/admin-shared/hooks/useDecision"
import type { DishApprovalStatus } from "@/features/merchant-dishes/api/types"
import type { Page } from "@/features/restaurants/api/types"

// Quản trị viên được làm gì theo trạng thái món, như máy chủ (DishRules của restaurant-service).

export type DishTaskKind = "approve" | "reject" | "remove"

/** Một quyết định trên đúng món đang hiện trên màn hình. */
export interface DishTask {
  kind: DishTaskKind
  id: number
  name: string
  /** Lần gửi đang xem; danh sách món của quán không có. Khác đi là chủ quán đã sửa món. */
  submittedAt?: string
}

const RESULT = { approve: "APPROVED", reject: "REJECTED", remove: "REMOVED" } as const satisfies Record<DishTaskKind, DishApprovalStatus>

export function canDecideDish(kind: DishTaskKind, status: DishApprovalStatus): boolean {
  return status === (kind === "remove" ? "APPROVED" : "PENDING")
}

export function dishTaskState(task: DishTask, dish: AdminDishView, adminId: number | null): TaskState {
  const sameContent = task.submittedAt === undefined || task.submittedAt === dish.submittedAt
  if (sameContent && canDecideDish(task.kind, dish.approvalStatus)) return "open"
  return dish.approvalStatus === RESULT[task.kind] && dish.reviewedBy === adminId ? "done" : "changed"
}

function without<T extends { id: number }>(page: Page<T>, id: number): Page<T> {
  const totalElements = page.totalElements - 1
  return { ...page, content: page.content.filter((row) => row.id !== id), totalElements, totalPages: Math.ceil(totalElements / page.size) }
}

/** Hàng chờ sau khi một món đã được xử lý. */
export function withoutPendingDish(page: Page<PendingDishItem>, id: number): Page<PendingDishItem> {
  return page.content.some((row) => row.id === id) ? without(page, id) : page
}

/** Danh sách món của quán (đang lọc theo `status`) sau khi một món đổi trạng thái: không còn khớp bộ lọc thì rời danh sách. */
export function withDecision(page: Page<AdminRestaurantDishItem>, status: DishApprovalStatus | null, dish: AdminDishView): Page<AdminRestaurantDishItem> {
  if (!page.content.some((row) => row.id === dish.id)) return page
  if (status !== null && status !== dish.approvalStatus) return without(page, dish.id)
  const { approvalStatus, updatedAt } = dish
  return { ...page, content: page.content.map((row) => (row.id === dish.id ? { ...row, approvalStatus, updatedAt } : row)) }
}
