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
