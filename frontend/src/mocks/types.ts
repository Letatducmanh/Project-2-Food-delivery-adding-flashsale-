// Dữ liệu mẫu có kiểu cho trang dev. Chỉ được import từ src/dev/.

export interface MockRestaurant {
  id: string
  name: string
  /** 1–2 loại hình. */
  categories: string[]
  /** null: quán chưa có đánh giá. */
  rating: { score: number; count: number } | null
  /** Phí giao (đồng). */
  deliveryFee: number
  /** false: quán tạm ngưng nhận đơn. */
  open: boolean
}

export interface MockDish {
  id: string
  restaurantId: string
  name: string
  description: string
  /** Giá bán (đồng, bội số của 1.000). */
  price: number
  /** Giá gốc khi đang giảm giá. */
  originalPrice?: number
  soldOut?: boolean
}
