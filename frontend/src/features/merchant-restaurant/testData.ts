import type { DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"

// Dữ liệu dựng test (không dùng trong mã chạy thật).
export function restaurantView(overrides: Partial<RestaurantView> = {}): RestaurantView {
  return {
    id: 144,
    version: 3,
    ownerId: 42,
    name: "Cơm Niêu Hương Sen",
    phone: "0900000000",
    street: "12 Nguyễn Trãi",
    ward: "Phường Bến Thành",
    province: "TP. Hồ Chí Minh",
    deliveryFee: 15000,
    approvalStatus: "APPROVED",
    reviewNote: null,
    reviewedBy: 1,
    reviewedAt: "2026-11-22T03:15:42Z",
    operatingStatus: "OPEN",
    submittedAt: "2026-11-21T09:00:00Z",
    cuisines: [],
    documents: [],
    description: null,
    hasLogo: false,
    hasCover: false,
    ...overrides,
  }
}

/** Giấy phép kinh doanh đã duyệt. */
export function documentView(id: number, overrides: Partial<DocumentView> = {}): DocumentView {
  return {
    id,
    docType: "BUSINESS_LICENSE",
    fileName: `giay-${id}.pdf`,
    contentType: "application/pdf",
    fileSizeBytes: 348_160,
    status: "APPROVED",
    reviewNote: null,
    reviewedBy: null,
    reviewedAt: null,
    uploadedAt: "2026-11-21T09:00:00Z",
    ...overrides,
  }
}
