import type { MerchantSession, Registration, SessionStatus } from "@/features/merchant-flash-sale/api/types"

// Phiên và đăng ký Flash Sale nhìn từ quản trị viên (specs/013-fs-phien/contracts/common.md mục 6).

export interface AdminSession extends MerchantSession {
  /** Chỉ có khi phiên đã hủy. */
  cancelReason: string | null
  /** Gửi kèm khi sửa và hủy, để máy chủ phát hiện phiên đã đổi ở nơi khác. */
  version: number
}

export interface AdminRegistration extends Registration {
  merchantId: number
  reviewedBy: number | null
}

/** Nội dung của một phiên; giờ là ISO-8601 có múi giờ. */
export interface SessionDraft {
  name: string
  startAt: string
  endAt: string
}

export type { SessionStatus }
