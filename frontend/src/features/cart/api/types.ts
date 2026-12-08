import { z } from "zod"

// Kiểu giỏ hàng (specs/009-giao-dien-dat-hang-cod/data-model.md mục 2; specs/008-order-service/contracts/cart-api.md mục 1).
// Giao diện không tính tiền: mọi số tiền lấy nguyên từ server.

export interface CartLine {
  lineId: string
  dishId: number
  /** `null` khi món không còn tìm thấy. */
  name: string | null
  /** Đường tương đối qua Gateway hoặc `null`. */
  imageUrl: string | null
  note: string | null
  quantity: number
  /** `null` khi `available = false`. */
  unitPrice: number | null
  /** `null` khi `available = false`. */
  lineTotal: number | null
  available: boolean
}

export interface CartView {
  restaurant: { id: number; name: string; acceptingOrders: boolean; deliveryFee: number } | null
  items: CartLine[]
  lineCount: number
  subtotal: number
  shippingFee: number
  total: number
  expiresAt: string | null
}

export interface AddToCartBody {
  dishId: number
  quantity: number
  note?: string
  replaceCart?: boolean
}

export type UpdateCartLineBody = { quantity: number } | { note: string }

/** Giỏ trống đúng hình dạng server trả (cart-api.md mục 1). */
export const EMPTY_CART: CartView = {
  restaurant: null,
  items: [],
  lineCount: 0,
  subtotal: 0,
  shippingFee: 0,
  total: 0,
  expiresAt: null,
}

// Schema zod CHỈ dùng để kiểm `details` của lỗi (data-model.md mục 6), vì nó quyết định luồng.

const cartLineSchema = z.object({
  lineId: z.string(),
  dishId: z.number(),
  name: z.string().nullable(),
  imageUrl: z.string().nullable(),
  note: z.string().nullable(),
  quantity: z.number(),
  unitPrice: z.number().nullable(),
  lineTotal: z.number().nullable(),
  available: z.boolean(),
})

/** `details.cart` của `PRICE_CHANGED`, `DISH_UNAVAILABLE`. */
export const cartViewSchema = z.object({
  restaurant: z
    .object({ id: z.number(), name: z.string(), acceptingOrders: z.boolean(), deliveryFee: z.number() })
    .nullable(),
  items: z.array(cartLineSchema),
  lineCount: z.number(),
  subtotal: z.number(),
  shippingFee: z.number(),
  total: z.number(),
  expiresAt: z.string().nullable(),
})

/** `details.currentRestaurant` của `CART_RESTAURANT_CONFLICT`. */
export const currentRestaurantSchema = z.object({ id: z.number(), name: z.string() })
