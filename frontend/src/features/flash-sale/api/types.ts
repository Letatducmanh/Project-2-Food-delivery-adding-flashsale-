// Hình dạng `GET /sessions` của flashsale-service (specs/013-fs-phien/contracts/public-api.md).

export interface FlashSaleItem {
  itemId: number
  restaurantId: number
  restaurantName: string
  dishId: number
  dishName: string
  /** Đường ảnh tương đối (đi qua `gatewayUrl`) hoặc `null`. */
  imageUrl: string | null
  originalPrice: number
  salePrice: number
  /** Phần trăm giảm do máy chủ tính; giao diện không tự tính. */
  discountPercent: number
  maxPerCustomer: number
  /** Số suất còn lại, chỉ có ở phiên `ACTIVE`; `0` là hết. */
  remaining?: number
}

export interface FlashSaleSession {
  sessionId: number
  name: string
  startAt: string
  endAt: string
  status: "ACTIVE" | "SCHEDULED"
  /** `false` khi máy chủ chưa đọc được số suất: `items` khi đó rỗng. */
  itemsAvailable: boolean
  items: FlashSaleItem[]
}

export interface SessionsResponse {
  serverTime: string
  sessions: FlashSaleSession[]
}

/** Giờ máy chủ kèm mốc `performance.now()` lúc nhận, để dữ liệu đệm đã cũ vẫn cho giờ đúng. */
export interface ServerClock {
  serverTime: string
  receivedAt: number
}

export type SessionsData = SessionsResponse & ServerClock

// Giữ suất (specs/014-fs-giu-suat/contracts/purchase-api.md) và theo dõi lượt giữ
// (specs/015-fs-don-hoan-kho/contracts/reservation-status-api.md).

export interface ReserveBody {
  itemId: number
  quantity: number
  recipientName: string
  recipientPhone: string
  deliveryStreet: string
  deliveryWard: string
  deliveryProvince: string
  deliveryNote?: string
}

export interface ReservedResponse {
  reservationId: string
  itemId: number
  quantity: number
  /** Giá sale một suất do máy chủ chốt lúc giữ. */
  unitPrice: number
  status: "RESERVED"
  expiresAt: string
  createdAt: string
}

export type ReleaseReason = "PAYMENT_TIMEOUT" | "ORDER_CANCELLED" | "ORDER_NOT_CREATED"

export interface Reservation {
  reservationId: string
  status: "RESERVED" | "ORDERED" | "COMPLETED" | "RELEASED"
  expiresAt: string
  orderId: number | null
  releaseReason: ReleaseReason | null
}
