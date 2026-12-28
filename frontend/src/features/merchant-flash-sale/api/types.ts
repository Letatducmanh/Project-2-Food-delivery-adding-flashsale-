// Phiên và đăng ký Flash Sale nhìn từ chủ quán (specs/013-fs-phien/contracts/common.md mục 5, 6).

export type SessionStatus = "SCHEDULED" | "ACTIVE" | "ENDED" | "CANCELLED"

export type RegistrationStatus = "PENDING" | "APPROVED" | "REJECTED" | "REMOVED"

export interface MerchantSession {
  id: number
  name: string
  startAt: string
  endAt: string
  status: SessionStatus
  createdAt: string
  updatedAt: string
}

/** `ItemView` của chủ quán: không có tên và giờ của phiên, không có số suất đã bán. */
export interface Registration {
  id: number
  sessionId: number
  sessionStatus: SessionStatus
  restaurantId: number
  restaurantName: string
  dishId: number
  dishName: string
  /** Đường ảnh tương đối (đi qua `gatewayUrl`) hoặc `null`. */
  imageUrl: string | null
  /** Giá gốc máy chủ chụp lại lúc đăng ký. */
  originalPrice: number
  salePrice: number
  /** Phần trăm giảm do máy chủ tính; giao diện không tự tính. */
  discountPercent: number
  totalQuantity: number
  maxPerCustomer: number
  status: RegistrationStatus
  reviewNote: string | null
  reviewedAt: string | null
  createdAt: string
}

export interface RegisterItemBody {
  sessionId: number
  dishId: number
  salePrice: number
  totalQuantity: number
  maxPerCustomer: number
}
