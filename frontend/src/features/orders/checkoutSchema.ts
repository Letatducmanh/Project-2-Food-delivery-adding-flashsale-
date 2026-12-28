import { z } from "zod"
import type { PlaceOrderBody } from "@/features/orders/api/types"

/** Giá trị biểu mẫu đặt hàng (data-model.md mục 7). */
export interface CheckoutValues {
  recipientName: string
  recipientPhone: string
  deliveryStreet: string
  deliveryWard: string
  deliveryProvince: string
  deliveryNote: string
}

/** Giá trị đầu: sáu chuỗi rỗng, không nhớ lần trước (spec, câu hỏi làm rõ 1). */
export const CHECKOUT_DEFAULTS: CheckoutValues = {
  recipientName: "",
  recipientPhone: "",
  deliveryStreet: "",
  deliveryWard: "",
  deliveryProvince: "",
  deliveryNote: "",
}

export const PHONE_MESSAGE = "Số điện thoại phải gồm 0 và 9 chữ số"

/** Độ dài theo điểm mã (khớp cách đếm của server, không theo đơn vị UTF-16). */
function codePoints(value: string): number {
  return [...value].length
}

/** Bỏ mọi khoảng trắng và dấu chấm: "090 123.4567" → "0901234567". */
export function normalizePhone(value: string): string {
  return value.replace(/[\s.]/g, "")
}

/** Ô chữ bắt buộc; `label` viết thường, đứng giữa câu được. */
export function requiredText(label: string, max: number) {
  return z
    .string()
    .refine((value) => value.trim().length > 0, `Nhập ${label}`)
    .refine((value) => codePoints(value.trim()) <= max, `${capitalize(label)} tối đa ${max} ký tự`)
}

function capitalize(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1)
}

/** Số điện thoại bắt buộc: 0 và 9 chữ số, cho gõ khoảng trắng và dấu chấm. */
export const phoneField = z
  .string()
  .refine((value) => normalizePhone(value).length > 0, "Nhập số điện thoại")
  .refine((value) => normalizePhone(value).length === 0 || /^0\d{9}$/.test(normalizePhone(value)), PHONE_MESSAGE)

/** Kiểm biểu mẫu đặt hàng ở giao diện (D106); server vẫn kiểm lại và lỗi của server gắn vào đúng ô. */
export const checkoutSchema = z.object({
  recipientName: requiredText("họ tên người nhận", 100),
  recipientPhone: phoneField,
  deliveryStreet: requiredText("địa chỉ", 255),
  deliveryWard: requiredText("phường / xã", 100),
  deliveryProvince: requiredText("tỉnh / thành phố", 100),
  deliveryNote: z.string().refine((value) => codePoints(value.trim()) <= 255, "Ghi chú tối đa 255 ký tự"),
})

/** Sáu trường người nhận gửi máy chủ (đặt hàng và giữ suất Flash Sale dùng chung). */
export type RecipientBody = Pick<
  PlaceOrderBody,
  "recipientName" | "recipientPhone" | "deliveryStreet" | "deliveryWard" | "deliveryProvince" | "deliveryNote"
>

/** Biểu mẫu đã kiểm → sáu trường gửi đi: trim, số điện thoại chuẩn hóa, ghi chú rỗng bỏ khỏi thân. */
export function toRecipientBody(values: CheckoutValues): RecipientBody {
  const note = values.deliveryNote.trim()
  const body: RecipientBody = {
    recipientName: values.recipientName.trim(),
    recipientPhone: normalizePhone(values.recipientPhone),
    deliveryStreet: values.deliveryStreet.trim(),
    deliveryWard: values.deliveryWard.trim(),
    deliveryProvince: values.deliveryProvince.trim(),
  }
  if (note) body.deliveryNote = note
  return body
}

/**
 * Thân `POST /orders` từ biểu mẫu đã kiểm (sáu trường người nhận theo `toRecipientBody`).
 * `expectedTotal` là tổng đang hiển thị của giỏ (server trả), giao diện không tự tính.
 * `paymentMethod` mặc định COD (như 009); trang đặt hàng truyền "VNPAY" khi khách chọn VNPay (012, FR-511).
 */
export function toPlaceOrderBody(
  values: CheckoutValues,
  expectedTotal: number,
  paymentMethod: PlaceOrderBody["paymentMethod"] = "COD"
): PlaceOrderBody {
  return { paymentMethod, expectedTotal, ...toRecipientBody(values) }
}
