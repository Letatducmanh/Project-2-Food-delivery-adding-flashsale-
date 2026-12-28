import type { AdminDishView } from "@/features/admin-dishes/api/types"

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
