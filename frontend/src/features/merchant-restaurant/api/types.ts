import type { CuisineRef, OperatingStatus } from "@/features/restaurants/api/types"

// Hồ sơ quán nhìn từ chủ quán (specs/004-nha-hang/contracts/restaurant-api.md mục 0, specs/007-anh-mo-ta-quan).

export type ApprovalStatus = "PENDING" | "APPROVED" | "REJECTED"

export type DocumentType = "BUSINESS_LICENSE" | "FOOD_SAFETY_CERTIFICATE"

export interface DocumentView {
  id: number
  docType: DocumentType
  fileName: string
  contentType: string
  fileSizeBytes: number
  status: ApprovalStatus | "SUPERSEDED"
  reviewNote: string | null
  reviewedBy: number | null
  reviewedAt: string | null
  uploadedAt: string
}

export interface RestaurantView {
  id: number
  /** Khóa lạc quan: gửi lại nguyên giá trị khi sửa hồ sơ. Đổi ảnh, mô tả, nhận đơn cũng làm tăng; nộp giấy thì không. */
  version: number
  ownerId: number
  name: string
  phone: string
  street: string
  ward: string
  province: string
  deliveryFee: number
  approvalStatus: ApprovalStatus
  reviewNote: string | null
  reviewedBy: number | null
  reviewedAt: string | null
  operatingStatus: OperatingStatus
  submittedAt: string
  cuisines: Array<CuisineRef & { icon: string; position: number }>
  documents: DocumentView[]
  description: string | null
  hasLogo: boolean
  hasCover: boolean
}

export type ImageSlot = "logo" | "cover"

/** Thông tin quán gửi đi; mã loại hình đầu tiên là loại chính. */
export interface RestaurantInfoBody {
  name: string
  phone: string
  street: string
  ward: string
  province: string
  deliveryFee: number
  cuisineIds: number[]
}

export interface SubmitRestaurantBody extends RestaurantInfoBody {
  businessLicense: File
  foodSafetyCertificate: File
}
