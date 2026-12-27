import { zodResolver } from "@hookform/resolvers/zod"
import { useState } from "react"
import { useForm } from "react-hook-form"
import { applyServerError } from "@/features/auth/formErrors"
import { CHECKOUT_DEFAULTS, checkoutSchema, type CheckoutValues } from "@/features/orders/checkoutSchema"
import type { ApiError } from "@/lib/errors"

const FIELDS = [
  "recipientName",
  "recipientPhone",
  "deliveryStreet",
  "deliveryWard",
  "deliveryProvince",
  "deliveryNote",
] as const

/**
 * Biểu mẫu người nhận: giá trị đầu sáu chuỗi rỗng, không nhớ lần trước. `onPlace` chạy khi biểu mẫu hợp lệ; trả `ApiError`
 * có lỗi theo trường thì lỗi được gắn vào đúng ô, các lỗi khác trang tự hiện và trả `null`.
 */
export function useRecipientForm(onPlace: (values: CheckoutValues) => Promise<ApiError | null>) {
  const [formError, setFormError] = useState<string | null>(null)
  const form = useForm<CheckoutValues>({
    resolver: zodResolver(checkoutSchema),
    mode: "onTouched",
    defaultValues: CHECKOUT_DEFAULTS,
  })

  const onSubmit = form.handleSubmit(async (values) => {
    setFormError(null)
    const error = await onPlace(values)
    if (error) setFormError(applyServerError(error, form, FIELDS).formError)
  })

  return { form, formError, onSubmit }
}
