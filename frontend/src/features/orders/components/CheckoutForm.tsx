import { zodResolver } from "@hookform/resolvers/zod"
import { CircleAlert } from "lucide-react"
import { useState } from "react"
import { useForm, useWatch } from "react-hook-form"
import { FieldFrame, FormField } from "@/components/FormField"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Textarea } from "@/components/ui/textarea"
import { applyServerError } from "@/features/auth/formErrors"
import { CHECKOUT_DEFAULTS, checkoutSchema, type CheckoutValues } from "@/features/orders/checkoutSchema"
import type { ApiError } from "@/lib/errors"
import type { PaymentMethod } from "@/features/orders/api/types"
import { PAYMENT_METHOD_LABELS } from "@/lib/status"
import { cn } from "@/lib/utils"

const FIELDS = [
  "recipientName",
  "recipientPhone",
  "deliveryStreet",
  "deliveryWard",
  "deliveryProvince",
  "deliveryNote",
] as const

const DELIVERY_NOTE_MAX = 255

export interface CheckoutFormProps {
  /** `id` của thẻ `form`: nút "Đặt hàng" ở cột phải gắn vào bằng thuộc tính `form`. */
  formId: string
  /** Khóa mọi ô khi đang gửi hoặc giỏ chưa đặt được. */
  disabled: boolean
  /**
   * Gọi khi biểu mẫu hợp lệ. Trả `ApiError` khi server báo lỗi theo trường (`VALIDATION_ERROR`) để biểu mẫu
   * gắn vào đúng ô; các lỗi khác trang tự hiện (D119), trả `null`.
   */
  onPlace: (values: CheckoutValues) => Promise<ApiError | null>
  /** Phương thức đang chọn; `CheckoutPage` giữ trạng thái này (012, FR-511) nên đổi qua lại không làm mất nội dung biểu mẫu. */
  paymentMethod: PaymentMethod
  onPaymentMethodChange: (method: PaymentMethod) => void
}

/**
 * Biểu mẫu đặt hàng (ảnh 06; D106, FR-027, FR-029; US2 kịch bản 17, 18): "Thông tin nhận hàng" và
 * "Phương thức thanh toán" (COD hoặc VNPay, 012). Giá trị đầu sáu chuỗi rỗng; không lưu gì ở trình duyệt.
 */
export function CheckoutForm({ formId, disabled, onPlace, paymentMethod, onPaymentMethodChange }: CheckoutFormProps) {
  const [formError, setFormError] = useState<string | null>(null)
  const form = useForm<CheckoutValues>({
    resolver: zodResolver(checkoutSchema),
    mode: "onTouched",
    defaultValues: CHECKOUT_DEFAULTS,
  })
  const { register, handleSubmit, formState, control } = form
  const { errors } = formState
  const note = useWatch({ control, name: "deliveryNote" }) ?? ""
  const noteCount = [...note].length

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null)
    const error = await onPlace(values)
    if (error) setFormError(applyServerError(error, form, FIELDS).formError)
  })

  return (
    <form id={formId} onSubmit={onSubmit} noValidate className="flex flex-col gap-6">
      <fieldset disabled={disabled} className="flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
        <legend className="float-left mb-1 w-full text-xl leading-7 font-semibold">Thông tin nhận hàng</legend>
        {formError ? (
          <Alert variant="destructive">
            <CircleAlert aria-hidden="true" />
            <AlertDescription>{formError}</AlertDescription>
          </Alert>
        ) : null}
        <FormField
          id="checkout-recipientName"
          label="Họ tên người nhận"
          autoComplete="name"
          placeholder="Họ và tên người nhận"
          error={errors.recipientName?.message}
          {...register("recipientName")}
        />
        <FormField
          id="checkout-recipientPhone"
          label="Số điện thoại"
          type="tel"
          inputMode="tel"
          autoComplete="tel"
          placeholder="Ví dụ: 0901 234 567"
          error={errors.recipientPhone?.message}
          {...register("recipientPhone")}
        />
        <FormField
          id="checkout-deliveryStreet"
          label="Địa chỉ (số nhà, đường)"
          autoComplete="address-line1"
          placeholder="Số nhà, tên đường"
          error={errors.deliveryStreet?.message}
          {...register("deliveryStreet")}
        />
        <div className="grid grid-cols-2 items-start gap-4">
          <FormField
            id="checkout-deliveryWard"
            label="Phường / Xã"
            autoComplete="address-level3"
            placeholder="Phường hoặc xã"
            error={errors.deliveryWard?.message}
            {...register("deliveryWard")}
          />
          <FormField
            id="checkout-deliveryProvince"
            label="Tỉnh / Thành phố"
            autoComplete="address-level1"
            placeholder="Tỉnh hoặc thành phố"
            error={errors.deliveryProvince?.message}
            {...register("deliveryProvince")}
          />
        </div>
        <FieldFrame
          id="checkout-deliveryNote"
          label="Ghi chú giao hàng (không bắt buộc)"
          error={errors.deliveryNote?.message}
        >
          {(aria) => (
            <div className="flex flex-col gap-1">
              <Textarea {...aria} placeholder="Ví dụ: gọi trước khi đến" className="min-h-20" {...register("deliveryNote")} />
              <span
                className={cn(
                  "self-end text-xs leading-4 tabular-nums",
                  noteCount > DELIVERY_NOTE_MAX ? "text-destructive" : "text-foreground-muted"
                )}
              >
                {noteCount}/{DELIVERY_NOTE_MAX}
              </span>
            </div>
          )}
        </FieldFrame>
      </fieldset>

      <fieldset disabled={disabled} className="flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
        <legend className="float-left mb-1 w-full text-xl leading-7 font-semibold">Phương thức thanh toán</legend>
        <PaymentOption
          method="COD"
          checked={paymentMethod === "COD"}
          title={PAYMENT_METHOD_LABELS.COD}
          description="Trả tiền mặt cho người giao hàng"
          onSelect={onPaymentMethodChange}
        />
        <PaymentOption
          method="VNPAY"
          checked={paymentMethod === "VNPAY"}
          title="Thanh toán qua VNPay"
          // Không nêu số phút: hạn thanh toán thuộc server (FR-507); chỉ hiện khi đang chọn VNPay.
          description={
            paymentMethod === "VNPAY"
              ? "Bạn sẽ được chuyển sang cổng VNPay để trả. Đơn chỉ được gửi tới quán sau khi thanh toán thành công."
              : undefined
          }
          onSelect={onPaymentMethodChange}
        />
      </fieldset>
    </form>
  )
}

interface PaymentOptionProps {
  method: PaymentMethod
  checked: boolean
  title: string
  description?: string
  onSelect: (method: PaymentMethod) => void
}

/** Một lựa chọn phương thức thanh toán (nút radio có nhãn); lựa chọn đang chọn có viền và nền màu chính nhạt. */
function PaymentOption({ method, checked, title, description, onSelect }: PaymentOptionProps) {
  return (
    <label
      className={cn(
        "flex cursor-pointer items-start gap-3 rounded-control border p-4 has-disabled:cursor-default",
        checked ? "border-action bg-action-tint" : "border-border bg-surface"
      )}
    >
      <input
        type="radio"
        name="paymentMethod"
        value={method}
        checked={checked}
        onChange={() => onSelect(method)}
        className="mt-1 size-4 accent-action"
      />
      <span className="flex flex-col gap-0.5">
        <span className="text-base leading-6 font-medium">{title}</span>
        {description ? <span className="text-sm leading-5 text-foreground-muted">{description}</span> : null}
      </span>
    </label>
  )
}
