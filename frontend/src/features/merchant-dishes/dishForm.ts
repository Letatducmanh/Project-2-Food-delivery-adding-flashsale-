import { z } from "zod"
import type { CreateDishBody, EditDishBody, MerchantDish } from "@/features/merchant-dishes/api/types"
import { formatMoney } from "@/lib/format"
import { MONEY_FORMAT_MESSAGE, parseMoneyInput } from "@/lib/moneyInput"

/** Giá trị biểu mẫu món, dùng chung cho thêm và sửa. Sửa món không dùng `price`, `categoryId` (đổi ở danh sách). */
export interface DishFormValues {
  /** Ảnh vừa chọn. */
  image: File | null
  name: string
  description: string
  /** Giữ nguyên chữ người dùng gõ. */
  price: string
  /** Giá trị của thẻ `select`; rỗng là không có danh mục. */
  categoryId: string
}

export type DishFormMode = "create" | "edit"

export const EMPTY_DISH_FORM: DishFormValues = { image: null, name: "", description: "", price: "", categoryId: "" }

const NAME_MAX = 150
export const DESCRIPTION_MAX = 1000
const MIN_PRICE = 1
const MAX_PRICE = 10_000_000

const LINE_BREAK = /\r\n?|\n/g

function withPlainBreaks(text: string): string {
  return text.replace(LINE_BREAK, "\n")
}

/** Độ dài mô tả như máy chủ đếm: điểm mã sau khi bỏ khoảng trắng hai đầu; `FormData` gửi mỗi lần xuống dòng thành hai ký tự. */
export function descriptionLength(text: string): number {
  return [...text.trim().replace(LINE_BREAK, "\r\n")].length
}

/** Lỗi của ô giá món (thêm món, đổi giá). */
export function dishPriceError(raw: string): string | undefined {
  const money = parseMoneyInput(raw)
  if (!money.ok && money.reason === "empty") return "Nhập giá món"
  if (!money.ok && money.reason === "format") return MONEY_FORMAT_MESSAGE
  if (!money.ok || money.amount < MIN_PRICE || money.amount > MAX_PRICE) {
    return `Giá món phải từ ${formatMoney(MIN_PRICE)} đến ${formatMoney(MAX_PRICE)}`
  }
  return undefined
}

function nameError(raw: string): string | undefined {
  const length = [...raw.trim()].length
  if (length === 0) return "Nhập tên món"
  return length > NAME_MAX ? `Tên món tối đa ${NAME_MAX} ký tự` : undefined
}

/** Kiểm biểu mẫu món; máy chủ vẫn kiểm lại. */
export function dishFormSchema(mode: DishFormMode): z.ZodType<DishFormValues, DishFormValues> {
  return z
    .object({
      image: z.instanceof(File).nullable(),
      name: z.string(),
      description: z.string(),
      price: z.string(),
      categoryId: z.string(),
    })
    .superRefine((values, context) => {
      const creating = mode === "create"
      const messages: Partial<Record<keyof DishFormValues, string>> = {
        image: creating && values.image === null ? "Chọn ảnh món" : undefined,
        name: nameError(values.name),
        description: descriptionLength(values.description) > DESCRIPTION_MAX ? `Mô tả tối đa ${DESCRIPTION_MAX} ký tự` : undefined,
        price: creating ? dishPriceError(values.price) : undefined,
      }
      for (const [field, message] of Object.entries(messages)) {
        if (message) context.addIssue({ code: "custom", path: [field], message })
      }
    })
}

/** Nội dung món nạp vào biểu mẫu sửa. */
export function dishFormValues(dish: MerchantDish): DishFormValues {
  return { ...EMPTY_DISH_FORM, name: dish.name, description: withPlainBreaks(dish.description ?? "") }
}

/** Có gì để gửi duyệt lại không; so sau khi chuẩn hóa như máy chủ. */
export function hasDishChanges(values: DishFormValues, dish: MerchantDish): boolean {
  const loaded = dishFormValues(dish)
  return (
    values.image !== null ||
    values.name.trim() !== loaded.name.trim() ||
    withPlainBreaks(values.description).trim() !== loaded.description.trim()
  )
}

/** Từ biểu mẫu đã kiểm. */
export function toCreateBody({ image, name, description, price, categoryId }: DishFormValues): CreateDishBody {
  const money = parseMoneyInput(price)
  if (image === null || !money.ok) throw new Error("Biểu mẫu món chưa được kiểm")
  return {
    name: name.trim(),
    description: description.trim(),
    price: money.amount,
    categoryId: categoryId === "" ? null : Number(categoryId),
    image,
  }
}

export function toEditBody({ image, name, description }: DishFormValues, version: number): EditDishBody {
  return { version, name: name.trim(), description: description.trim(), image }
}
