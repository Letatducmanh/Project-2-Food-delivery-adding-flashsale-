import type { PendingDocumentsItem } from "@/features/admin-restaurants/api/types"
import type { ApprovalStatus, DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { DOCUMENT_TYPES, documentRows } from "@/features/merchant-restaurant/profileRules"
import type { Page } from "@/features/restaurants/api/types"

// Quản trị viên được làm gì theo trạng thái hồ sơ và giấy, như máy chủ (AdminReviewService của restaurant-service).

/** Một quyết định trên đúng giấy hoặc hồ sơ đang hiện trên màn hình. */
export type ReviewTask = { restaurantId: number; restaurantName: string } & (
  | { kind: "approve-document" | "reject-document"; document: DocumentView }
  | { kind: "approve-profile" | "reject-profile" }
)

export function canReviewDocument(profile: ApprovalStatus, document: DocumentView["status"]): boolean {
  return document === "PENDING" && profile !== "REJECTED"
}

/** `rejected-document`: giấy bị từ chối thì chủ quán chỉ thay được sau khi hồ sơ bị từ chối. */
export type ProfileDecision = "ready" | "waiting" | "rejected-document" | "approved" | "rejected"

export function profileDecision({ approvalStatus, documents }: RestaurantView): ProfileDecision {
  if (approvalStatus === "APPROVED") return "approved"
  if (approvalStatus === "REJECTED") return "rejected"
  const current = DOCUMENT_TYPES.map((type) => documentRows(documents, type)[0]?.status)
  if (current.includes("REJECTED")) return "rejected-document"
  return current.every((status) => status === "APPROVED") ? "ready" : "waiting"
}

/** Duyệt giấy của hồ sơ đang chờ thì không hỏi lại: còn bước quyết định hồ sơ phía sau. */
export function needsConfirm(kind: ReviewTask["kind"], profile: ApprovalStatus): boolean {
  return !(kind === "approve-document" && profile === "PENDING")
}

/** `open`: còn làm được. `done`: chính quản trị viên này đã làm xong. `changed`: đã đổi theo cách khác. */
export function taskState(task: ReviewTask, restaurant: RestaurantView, adminId: number | null): "open" | "done" | "changed" {
  const approving = task.kind === "approve-document" || task.kind === "approve-profile"
  const settled = (row: { reviewedBy: number | null } | undefined, status: string | undefined) =>
    status === (approving ? "APPROVED" : "REJECTED") && row?.reviewedBy === adminId ? "done" : "changed"

  if (!("document" in task)) {
    return restaurant.approvalStatus === "PENDING" ? "open" : settled(restaurant, restaurant.approvalStatus)
  }
  const document = restaurant.documents.find((row) => row.id === task.document.id)
  if (document && canReviewDocument(restaurant.approvalStatus, document.status)) return "open"
  return settled(document, document?.status)
}

/** Trang "Giấy mới" sau khi một giấy đã được xử lý; hết giấy thì quán rời danh sách và tổng giảm theo. */
export function withoutDocument(page: Page<PendingDocumentsItem>, restaurantId: number, documentId: number): Page<PendingDocumentsItem> {
  const row = page.content.find((item) => item.id === restaurantId)
  if (!row?.pendingDocuments.some((document) => document.id === documentId)) return page
  const pendingDocuments = row.pendingDocuments.filter((document) => document.id !== documentId)
  if (pendingDocuments.length > 0) {
    return { ...page, content: page.content.map((item) => (item === row ? { ...row, pendingDocuments } : item)) }
  }
  const totalElements = page.totalElements - 1
  return { ...page, content: page.content.filter((item) => item !== row), totalElements, totalPages: Math.ceil(totalElements / page.size) }
}
