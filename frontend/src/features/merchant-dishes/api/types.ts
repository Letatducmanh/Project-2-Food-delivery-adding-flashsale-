// Món nhìn từ chủ quán: `DishView` (specs/005-thuc-don/contracts/menu-api.md mục 0).

export type DishApprovalStatus = "PENDING" | "APPROVED" | "REJECTED" | "REMOVED"

/** Không có đường ảnh trong phản hồi: ảnh lấy theo mã món (`dishImageUrl`). */
export interface MerchantDish {
  id: number
  /** Khóa lạc quan: gửi lại nguyên giá trị khi sửa món. */
  version: number
  restaurantId: number
  name: string
  description: string | null
  price: number
  categoryId: number | null
  categoryName: string | null
  approvalStatus: DishApprovalStatus
  reviewNote: string | null
  reviewedBy: number | null
  reviewedAt: string | null
  available: boolean
  submittedAt: string
  createdAt: string
  updatedAt: string
}

export interface CreateDishBody {
  name: string
  /** Rỗng là không có mô tả. */
  description: string
  price: number
  categoryId: number | null
  image: File
}

export interface EditDishBody {
  version: number
  name: string
  description: string
  /** `null`: giữ ảnh cũ. */
  image: File | null
}
