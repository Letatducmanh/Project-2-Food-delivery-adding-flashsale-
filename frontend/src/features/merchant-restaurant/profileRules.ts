import type { ApprovalStatus, DocumentType, DocumentView, ImageSlot, RestaurantView } from "@/features/merchant-restaurant/api/types"

// Được làm gì theo trạng thái hồ sơ và giấy tờ, như máy chủ (DocumentRules của restaurant-service).

export const DOCUMENT_TYPES = ["BUSINESS_LICENSE", "FOOD_SAFETY_CERTIFICATE"] as const satisfies readonly DocumentType[]

export const DOCUMENT_LABELS: Record<DocumentType, string> = {
  BUSINESS_LICENSE: "Giấy phép kinh doanh",
  FOOD_SAFETY_CERTIFICATE: "Giấy chứng nhận an toàn thực phẩm",
}

/** Viết thường, đứng sau động từ. */
export const IMAGE_LABELS: Record<ImageSlot, string> = { logo: "logo", cover: "ảnh bìa" }

/** Thông tin, logo, ảnh bìa, mô tả. */
export function canEditProfile(status: ApprovalStatus): boolean {
  return status !== "PENDING"
}

/** Giấy của một loại: giấy đang có hiệu lực trước, rồi mới nhất. Tối đa một giấy đã duyệt và một giấy mới. */
export function documentRows(documents: readonly DocumentView[], type: DocumentType): DocumentView[] {
  const inForce = (row: DocumentView) => Number(row.status === "APPROVED")
  return documents
    .filter((row) => row.docType === type && row.status !== "SUPERSEDED")
    .sort((a, b) => inForce(b) - inForce(a) || Date.parse(b.uploadedAt) - Date.parse(a.uploadedAt))
}

export interface DocumentAction {
  label: "Nộp giấy mới" | "Thay giấy"
  /** Giấy đã duyệt của hồ sơ bị từ chối thì không thay được. */
  locked: boolean
  replacesPending: boolean
}

/** `null`: hồ sơ đang chờ duyệt, không nộp được. */
export function documentAction({ approvalStatus, documents }: RestaurantView, type: DocumentType): DocumentAction | null {
  if (approvalStatus === "PENDING") return null
  const rows = documentRows(documents, type)
  return {
    label: approvalStatus === "APPROVED" ? "Nộp giấy mới" : "Thay giấy",
    locked: approvalStatus === "REJECTED" && rows[0]?.status === "APPROVED",
    replacesPending: rows.some((row) => row.status === "PENDING"),
  }
}

/** `documents`: còn loại giấy mà giấy hiện hành bị từ chối. */
export function resubmitState({ approvalStatus, documents }: RestaurantView): "hidden" | "documents" | "ready" {
  if (approvalStatus !== "REJECTED") return "hidden"
  return DOCUMENT_TYPES.some((type) => documentRows(documents, type)[0]?.status === "REJECTED") ? "documents" : "ready"
}

/** Quản trị viên vừa duyệt hoặc từ chối hồ sơ hay một giấy. Giấy bị thay bằng giấy khác, gửi duyệt lại là việc của chủ quán. */
export function adminReplied(before: RestaurantView, after: RestaurantView): boolean {
  if (before.approvalStatus === "PENDING" && after.approvalStatus !== "PENDING") return true
  const waiting = new Set(before.documents.filter((row) => row.status === "PENDING").map((row) => row.id))
  return after.documents.some((row) => waiting.has(row.id) && (row.status === "APPROVED" || row.status === "REJECTED"))
}

/** Đang có hồ sơ hoặc giấy chờ quản trị viên duyệt. */
export function isWaitingForAdmin(restaurant: RestaurantView | null | undefined): boolean {
  if (!restaurant) return false
  return restaurant.approvalStatus === "PENDING" || restaurant.documents.some((row) => row.status === "PENDING")
}
