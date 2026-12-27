import { z } from "zod"

const heldItemSchema = z.object({
  itemId: z.number().int().positive(),
  dishName: z.string(),
  restaurantName: z.string(),
  imageUrl: z.string().nullable(),
  quantity: z.number().int().positive(),
  unitPrice: z.number().int().nonnegative(),
})

/** Món vừa giữ, trang mua gửi qua `state` khi chuyển trang. Không bao giờ có thông tin người nhận. */
export type HeldItem = z.infer<typeof heldItemSchema>

/** `state` của trình duyệt không đáng tin (tải lại, mở từ liên kết khác): sai hình dạng thì coi như không có. */
export function readHeldItem(state: unknown): HeldItem | undefined {
  const parsed = heldItemSchema.safeParse(state)
  return parsed.success ? parsed.data : undefined
}
