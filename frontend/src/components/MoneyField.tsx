import type { ComponentProps } from "react"
import { FormField, type FormFieldProps } from "@/components/FormField"
import { formatMoneyInput } from "@/lib/moneyInput"

export interface MoneyFieldProps
  extends Pick<FormFieldProps, "id" | "label" | "error" | "hint" | "note" | "placeholder" | "disabled" | "wrapperClassName"> {
  /** Chữ đang có trong ô, đúng như người dùng gõ; đọc thành số bằng `parseMoneyInput`. */
  value: string
  onValueChange: (value: string) => void
  onBlur?: () => void
  ref?: ComponentProps<"input">["ref"]
}

/** Ô nhập tiền (đồng). Đang gõ thì không đổi chữ nên con trỏ không nhảy; rời ô mới định dạng `39.000`. */
export function MoneyField({ value, onValueChange, onBlur, ...props }: MoneyFieldProps) {
  return (
    <FormField
      {...props}
      type="text"
      inputMode="numeric"
      autoComplete="off"
      value={value}
      onChange={(event) => onValueChange(event.target.value)}
      onBlur={() => {
        const formatted = formatMoneyInput(value)
        if (formatted !== value) onValueChange(formatted)
        onBlur?.()
      }}
    />
  )
}
