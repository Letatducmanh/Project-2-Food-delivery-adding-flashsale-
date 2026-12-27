import { CircleAlert } from "lucide-react"
import { useWatch, type UseFormReturn } from "react-hook-form"
import { FieldFrame, FormField } from "@/components/FormField"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Textarea } from "@/components/ui/textarea"
import type { CheckoutValues } from "@/features/orders/checkoutSchema"
import { cn } from "@/lib/utils"

const DELIVERY_NOTE_MAX = 255

export interface RecipientFieldsProps {
  form: UseFormReturn<CheckoutValues>
  /** Lỗi chung của biểu mẫu, hiện ở đầu khối. */
  formError: string | null
  disabled: boolean
}

/** Khối "Thông tin nhận hàng", dùng chung cho trang đặt hàng và trang mua Flash Sale. */
export function RecipientFields({ form, formError, disabled }: RecipientFieldsProps) {
  const { register, formState, control } = form
  const { errors } = formState
  const note = useWatch({ control, name: "deliveryNote" }) ?? ""
  const noteCount = [...note].length

  return (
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
  )
}
