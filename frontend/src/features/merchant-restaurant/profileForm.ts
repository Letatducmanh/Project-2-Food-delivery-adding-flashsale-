import { z } from "zod"
import type { RestaurantInfoBody, RestaurantView, SubmitRestaurantBody } from "@/features/merchant-restaurant/api/types"
import { normalizePhone, phoneField, requiredText } from "@/features/orders/checkoutSchema"
import { formatInteger, formatMoney } from "@/lib/format"
import { MONEY_FORMAT_MESSAGE, parseMoneyInput } from "@/lib/moneyInput"

// Biểu mẫu khai hồ sơ, sửa thông tin và mô tả quán. Hàm thuần; máy chủ vẫn kiểm lại.

const MAX_DELIVERY_FEE = 1_000_000
export const MAX_CUISINES = 2
export const DESCRIPTION_MAX = 500

function deliveryFeeError(raw: string): string | undefined {
  const money = parseMoneyInput(raw)
  if (!money.ok && money.reason === "empty") return "Nhập phí giao. Miễn phí thì nhập 0."
  if (!money.ok && money.reason === "format") return MONEY_FORMAT_MESSAGE
  return !money.ok || money.amount > MAX_DELIVERY_FEE ? `Phí giao tối đa ${formatMoney(MAX_DELIVERY_FEE)}` : undefined
}

export const infoSchema = z.object({
  name: requiredText("tên quán", 150),
  phone: phoneField,
  street: requiredText("địa chỉ", 255),
  ward: requiredText("phường / xã", 100),
  province: requiredText("tỉnh / thành phố", 100),
  /** Giữ nguyên chữ người dùng gõ. */
  deliveryFee: z.string().superRefine((raw, context) => {
    const message = deliveryFeeError(raw)
    if (message) context.addIssue({ code: "custom", message })
  }),
  /** Theo thứ tự chọn: loại chính trước. */
  cuisineIds: z.array(z.number()).min(1, "Chọn 1 hoặc 2 loại hình").max(MAX_CUISINES, "Chọn 1 hoặc 2 loại hình"),
})
export type InfoValues = z.infer<typeof infoSchema>

const requiredFile = (message: string) =>
  z
    .instanceof(File)
    .nullable()
    .refine((file) => file !== null, message)

export const submitSchema = infoSchema.extend({
  businessLicense: requiredFile("Chọn giấy phép kinh doanh"),
  foodSafetyCertificate: requiredFile("Chọn giấy chứng nhận an toàn thực phẩm"),
})
/** Đang nhập: hai tệp có thể chưa chọn. */
export type SubmitValues = z.input<typeof submitSchema>
/** Đã kiểm. */
export type CheckedSubmitValues = z.output<typeof submitSchema>

export const EMPTY_SUBMIT_FORM: SubmitValues = {
  name: "",
  phone: "",
  street: "",
  ward: "",
  province: "",
  deliveryFee: "",
  cuisineIds: [],
  businessLicense: null,
  foodSafetyCertificate: null,
}

/** Bấm một loại hình: bỏ nếu đang chọn (loại còn lại thành loại chính), thêm nếu còn chỗ. */
export function toggleCuisine(ids: readonly number[], id: number): number[] {
  if (ids.includes(id)) return ids.filter((item) => item !== id)
  return ids.length < MAX_CUISINES ? [...ids, id] : [...ids]
}

/** Thông tin đang lưu, cùng hình dạng với thân gửi đi. */
export function infoOf(restaurant: RestaurantView): RestaurantInfoBody {
  const { name, phone, street, ward, province, deliveryFee, cuisines } = restaurant
  const cuisineIds = [...cuisines].sort((a, b) => a.position - b.position).map((cuisine) => cuisine.id)
  return { name, phone, street, ward, province, deliveryFee, cuisineIds }
}

export function infoValues(restaurant: RestaurantView): InfoValues {
  const info = infoOf(restaurant)
  return { ...info, deliveryFee: formatInteger(info.deliveryFee) }
}

/** Từ biểu mẫu đã kiểm. */
export function toInfoBody(values: InfoValues): RestaurantInfoBody {
  const money = parseMoneyInput(values.deliveryFee)
  if (!money.ok) throw new Error("Biểu mẫu hồ sơ chưa được kiểm")
  return {
    name: values.name.trim(),
    phone: normalizePhone(values.phone),
    street: values.street.trim(),
    ward: values.ward.trim(),
    province: values.province.trim(),
    deliveryFee: money.amount,
    cuisineIds: values.cuisineIds,
  }
}

export function toSubmitBody(values: CheckedSubmitValues): SubmitRestaurantBody {
  const { businessLicense, foodSafetyCertificate } = values
  return { ...toInfoBody(values), businessLicense, foodSafetyCertificate }
}

const same = (a: unknown, b: unknown) => JSON.stringify(a) === JSON.stringify(b)

export function sameInfo(body: RestaurantInfoBody, restaurant: RestaurantView): boolean {
  return same(body, infoOf(restaurant))
}

/** Có gì để lưu không; so sau khi chuẩn hóa như máy chủ. */
export function hasInfoChanges(values: InfoValues, restaurant: RestaurantView): boolean {
  return !parseMoneyInput(values.deliveryFee).ok || !sameInfo(toInfoBody(values), restaurant)
}

/**
 * `version` gửi kèm một lần ghi. Mọi thao tác của quán cùng tăng một `version`, nên phần đang sửa (`part`) còn nguyên thì
 * dùng bản mới nhất; phần đó đã đổi ở nơi khác thì dùng `version` lúc mở để máy chủ báo lệch.
 */
export function versionToSend(
  opened: RestaurantView,
  latest: RestaurantView | null | undefined,
  part: (restaurant: RestaurantView) => unknown
): number {
  return latest && same(part(opened), part(latest)) ? latest.version : opened.version
}

/** Mô tả như máy chủ lưu; rỗng là xóa mô tả. */
export function toDescription(text: string): string {
  return text.replace(/\r\n?/g, "\n").trim()
}

export function descriptionLength(text: string): number {
  return [...toDescription(text)].length
}

export function descriptionError(text: string): string | undefined {
  if (text.includes("\t")) return "Mô tả không được có ký tự tab."
  return descriptionLength(text) > DESCRIPTION_MAX ? `Mô tả tối đa ${DESCRIPTION_MAX} ký tự` : undefined
}

export const descriptionSchema = z.object({
  description: z.string().superRefine((text, context) => {
    const message = descriptionError(text)
    if (message) context.addIssue({ code: "custom", message })
  }),
})
export type DescriptionValues = z.infer<typeof descriptionSchema>
