import type { AdminDishView } from "@/features/admin-dishes/api/types"
import type { AdminRegistration, AdminSession } from "@/features/admin-flash-sale/api/types"
import type { RefundView } from "@/features/admin-refunds/api/types"

/** Món đang chờ duyệt của quán 7; dữ liệu dựng test. */
export function adminDish(id: number, overrides: Partial<AdminDishView> = {}): AdminDishView {
  return {
    id,
    version: 0,
    restaurantId: overrides.restaurant?.id ?? 7,
    name: `Món ${id}`,
    description: null,
    price: 69_000,
    categoryId: null,
    categoryName: null,
    approvalStatus: "PENDING",
    reviewNote: null,
    reviewedBy: null,
    reviewedAt: null,
    available: true,
    submittedAt: "2026-12-28T01:12:00Z",
    createdAt: "2026-12-28T01:12:00Z",
    updatedAt: "2026-12-28T01:12:00Z",
    requestType: "NEW",
    restaurant: {
      id: 7,
      name: "Quán 7",
      ownerId: 42,
      phone: "0900000000",
      street: "12 Nguyễn Trãi",
      ward: "Phường Bến Thành",
      province: "TP. Hồ Chí Minh",
    },
    ...overrides,
  }
}

/** Phiên 18:00 – 19:00, 28/12/2026 giờ Việt Nam, chưa mở. */
export function adminSession(id: number, overrides: Partial<AdminSession> = {}): AdminSession {
  return {
    id,
    name: `Phiên ${id}`,
    startAt: "2026-12-28T11:00:00Z",
    endAt: "2026-12-28T12:00:00Z",
    status: "SCHEDULED",
    cancelReason: null,
    version: 0,
    createdAt: "2026-12-27T02:00:00Z",
    updatedAt: "2026-12-27T02:00:00Z",
    ...overrides,
  }
}

/** Đăng ký đang chờ duyệt của phiên 7. */
export function adminRegistration(id: number, overrides: Partial<AdminRegistration> = {}): AdminRegistration {
  return {
    id,
    sessionId: 7,
    sessionStatus: "SCHEDULED",
    restaurantId: 144,
    restaurantName: "Cơm Niêu Hương Sen",
    merchantId: 42,
    dishId: 900 + id,
    dishName: `Món ${id}`,
    imageUrl: null,
    originalPrice: 65_000,
    salePrice: 45_000,
    discountPercent: 30,
    totalQuantity: 100,
    maxPerCustomer: 2,
    status: "PENDING",
    reviewNote: null,
    reviewedBy: null,
    reviewedAt: null,
    createdAt: "2026-12-27T03:15:00Z",
    ...overrides,
  }
}

/** Lệnh hoàn tiền đã thử đủ số lần mà vẫn lỗi. */
export function refund(id: number, overrides: Partial<RefundView> = {}): RefundView {
  return {
    refundId: id,
    paymentId: 300 + id,
    orderId: 800 + id,
    orderCode: `DH26122700${id}`,
    customerId: 5,
    amount: 190_000,
    reason: "RESTAURANT_REJECTED",
    status: "FAILED",
    retryCount: 5,
    lastError: "vnp_ResponseCode 99",
    vnpResponseCode: "99",
    requestedAt: "2026-12-27T12:42:00Z",
    completedAt: null,
    ...overrides,
  }
}
