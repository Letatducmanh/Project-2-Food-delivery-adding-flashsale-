import { z } from "zod"
import type { RegisterItemBody } from "@/features/merchant-flash-sale/api/types"
import { formatMoney } from "@/lib/format"
import { MONEY_FORMAT_MESSAGE, parseMoneyInput } from "@/lib/moneyInput"

/** Giá trị biểu mẫu đăng ký: ba ô giữ nguyên chữ người dùng gõ. */
export interface RegistrationValues {
  dishId: number | null
  salePrice: string
  totalQuantity: string
  maxPerCustomer: string
}

export const REGISTRATION_DEFAULTS: RegistrationValues = { dishId: null, salePrice: "", totalQuantity: "", maxPerCustomer: "1" }

const MAX_PER_CUSTOMER = 99

/** Tổng số suất: số nguyên từ 1, tối đa 9 chữ số, nhận "1.000" như ô tiền vì trang hiện số kiểu đó; sai → `null`. */
function readTotalQuantity(raw: string): number | null {
  const count = parseMoneyInput(raw)
  return count.ok && count.amount >= 1 ? count.amount : null
}

/** Số suất tối đa mỗi khách, từ 1 đến 99; sai → `null`. */
function readMaxPerCustomer(raw: string): number | null {
  const text = raw.trim()
  const max = /^\d{1,9}$/.test(text) ? Number(text) : 0
  return max >= 1 && max <= MAX_PER_CUSTOMER ? max : null
}

function dishError(price: number | undefined): string | undefined {
  return price === undefined ? "Chọn một món" : undefined
}

function salePriceError(raw: string, originalPrice: number | undefined): string | undefined {
  const money = parseMoneyInput(raw)
  if (!money.ok) {
    if (money.reason === "empty") return "Nhập giá sale"
    return money.reason === "too-long" ? "Giá sale tối đa 9 chữ số" : MONEY_FORMAT_MESSAGE
  }
  if (money.amount < 1) return `Giá sale phải từ ${formatMoney(1)}`
  if (originalPrice !== undefined && money.amount >= originalPrice) {
    return `Giá sale phải thấp hơn giá gốc ${formatMoney(originalPrice)}`
  }
  return undefined
}

function totalQuantityError(raw: string): string | undefined {
  if (raw.trim() === "") return "Nhập tổng số suất"
  return readTotalQuantity(raw) === null ? "Nhập số nguyên từ 1, tối đa 9 chữ số" : undefined
}

function maxPerCustomerError(raw: string, totalQuantity: number | null): string | undefined {
  if (raw.trim() === "") return "Nhập số suất tối đa mỗi khách"
  const max = readMaxPerCustomer(raw)
  if (max === null) return `Nhập số nguyên từ 1 đến ${MAX_PER_CUSTOMER}`
  return totalQuantity !== null && max > totalQuantity ? "Không được vượt tổng số suất" : undefined
}

/**
 * Kiểm biểu mẫu đăng ký; máy chủ vẫn kiểm lại. `priceOf` trả giá gốc của món còn chọn được, `undefined` khi món không chọn
 * được (nữa).
 */
export function registrationSchema(priceOf: (dishId: number) => number | undefined): z.ZodType<RegistrationValues, RegistrationValues> {
  return z
    .object({ dishId: z.number().nullable(), salePrice: z.string(), totalQuantity: z.string(), maxPerCustomer: z.string() })
    .superRefine((values, context) => {
      const price = values.dishId === null ? undefined : priceOf(values.dishId)
      const messages: Record<keyof RegistrationValues, string | undefined> = {
        dishId: dishError(price),
        salePrice: salePriceError(values.salePrice, price),
        totalQuantity: totalQuantityError(values.totalQuantity),
        maxPerCustomer: maxPerCustomerError(values.maxPerCustomer, readTotalQuantity(values.totalQuantity)),
      }
      for (const [field, message] of Object.entries(messages)) {
        if (message) context.addIssue({ code: "custom", path: [field], message })
      }
    })
}

/** Thân `POST /merchant/items` từ biểu mẫu đã kiểm. */
export function toRegisterBody(sessionId: number, values: RegistrationValues): RegisterItemBody {
  const price = parseMoneyInput(values.salePrice)
  const totalQuantity = readTotalQuantity(values.totalQuantity)
  if (values.dishId === null || !price.ok || totalQuantity === null) throw new Error("Biểu mẫu đăng ký chưa được kiểm")
  return {
    sessionId,
    dishId: values.dishId,
    salePrice: price.amount,
    totalQuantity,
    maxPerCustomer: Number(values.maxPerCustomer),
  }
}
