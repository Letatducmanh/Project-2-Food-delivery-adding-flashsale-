import type { FlashSaleItem, FlashSaleSession, SessionsResponse } from "@/features/flash-sale/api/types"

// Dữ liệu mẫu cho test của tính năng 016 (chỉ tệp *.test.* được dùng).

export function item(over: Partial<FlashSaleItem> = {}): FlashSaleItem {
  return {
    itemId: 31,
    restaurantId: 144,
    restaurantName: "Cơm Niêu Hương Sen",
    dishId: 901,
    dishName: "Cơm niêu cá kho tộ",
    imageUrl: "/api/restaurant-service/dishes/901/image",
    originalPrice: 65000,
    salePrice: 45000,
    discountPercent: 30,
    maxPerCustomer: 2,
    remaining: 87,
    ...over,
  }
}

export function active(over: Partial<FlashSaleSession> = {}): FlashSaleSession {
  return {
    sessionId: 7,
    name: "Flash Sale đợt 1",
    startAt: "2026-12-27T05:00:00Z",
    endAt: "2026-12-27T06:00:00Z",
    status: "ACTIVE",
    itemsAvailable: true,
    items: [item()],
    ...over,
  }
}

export function scheduled(over: Partial<FlashSaleSession> = {}): FlashSaleSession {
  const { remaining: _remaining, ...upcoming } = item({ itemId: 35, dishName: "Phở gà ta", restaurantName: "Phở Bát Đá Ông Tư" })
  return {
    sessionId: 8,
    name: "Flash Sale đợt 2",
    startAt: "2026-12-27T11:00:00Z",
    endAt: "2026-12-27T12:00:00Z",
    status: "SCHEDULED",
    itemsAvailable: true,
    items: [upcoming],
    ...over,
  }
}

/** Giờ máy chủ mặc định: 12:35:25 giờ Việt Nam, phiên mẫu còn 24 phút 35 giây. */
export function response(sessions: FlashSaleSession[], serverTime = "2026-12-27T05:35:25Z"): SessionsResponse {
  return { serverTime, sessions }
}
