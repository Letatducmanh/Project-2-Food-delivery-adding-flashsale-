import type { DocumentView } from "@/features/merchant-restaurant/api/types"

// Hàng chờ của quản trị viên (specs/004-nha-hang/contracts/restaurant-api.md mục 9 và 10).

export interface PendingRestaurantItem {
  id: number
  name: string
  ownerId: number
  province: string
  /** Lúc khai lần đầu; gửi duyệt lại không đổi. */
  submittedAt: string
  documentCounts: { pending: number; approved: number; rejected: number }
}

/** Quán đã duyệt có giấy mới chờ xem. */
export interface PendingDocumentsItem {
  id: number
  name: string
  ownerId: number
  oldestPendingAt: string
  pendingDocuments: DocumentView[]
}
