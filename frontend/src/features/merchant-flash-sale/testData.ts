import type { MerchantSession, Registration } from "@/features/merchant-flash-sale/api/types"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"

// Dữ liệu dựng test của features/merchant-flash-sale (không dùng trong mã chạy thật).

export function session(id: number, overrides: Partial<MerchantSession> = {}): MerchantSession {
  return {
    id,
    name: `Flash Sale phiên ${id}`,
    startAt: "2026-12-28T11:00:00Z",
    endAt: "2026-12-28T12:00:00Z",
    status: "SCHEDULED",
    createdAt: "2026-12-27T02:00:00Z",
    updatedAt: "2026-12-27T02:00:00Z",
    ...overrides,
  }
}

export function registration(id: number, overrides: Partial<Registration> = {}): Registration {
  return {
    id,
    sessionId: 7,
    sessionStatus: "SCHEDULED",
    restaurantId: 144,
    restaurantName: "Cơm Niêu Hương Sen",
    dishId: 900 + id,
    dishName: `Món ${900 + id}`,
    imageUrl: null,
    originalPrice: 65000,
    salePrice: 45000,
    discountPercent: 30,
    totalQuantity: 100,
    maxPerCustomer: 2,
    status: "PENDING",
    reviewNote: null,
    reviewedAt: null,
    createdAt: "2026-12-27T03:15:00Z",
    ...overrides,
  }
}

export function dish(id: number, overrides: Partial<MerchantDish> = {}): MerchantDish {
  return {
    id,
    version: 1,
    restaurantId: 144,
    name: `Món ${id}`,
    description: null,
    price: 59000,
    categoryId: null,
    categoryName: null,
    approvalStatus: "APPROVED",
    reviewNote: null,
    reviewedBy: 1,
    reviewedAt: "2026-11-25T03:15:42Z",
    available: true,
    submittedAt: "2026-11-24T09:00:00Z",
    createdAt: "2026-11-24T09:00:00Z",
    updatedAt: "2026-11-25T03:15:42Z",
    ...overrides,
  }
}
