import * as React from "react"
import { Eye, EyeOff } from "lucide-react"
import { FieldFrame } from "@/components/FormField"
import { Button } from "@/components/ui/button"
import { Input } from "@/components/ui/input"
import { cn } from "@/lib/utils"

export type PasswordFieldProps = Omit<React.ComponentProps<typeof Input>, "id" | "type"> & {
  id: string
  label: string
  error?: string
  hint?: string
  note?: string
  wrapperClassName?: string
}

/** Ô mật khẩu che ký tự, có nút hiện/ẩn (44×44px, thao tác bằng bàn phím, có nhãn). */
export function PasswordField({
  id,
  label,
  error,
  hint,
  note,
  wrapperClassName,
  className,
  ...inputProps
}: PasswordFieldProps) {
  const [visible, setVisible] = React.useState(false)
  return (
    <FieldFrame id={id} label={label} error={error} hint={hint} note={note} className={wrapperClassName}>
      {(aria) => (
        <div className="relative">
          <Input
            {...aria}
            {...inputProps}
            type={visible ? "text" : "password"}
            className={cn("pr-12", className)}
          />
          <Button
            type="button"
            variant="ghost"
            size="icon"
            className="absolute top-0 right-0"
            aria-pressed={visible}
            aria-label={visible ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
            disabled={inputProps.disabled}
            onClick={() => setVisible((v) => !v)}
          >
            {visible ? <EyeOff aria-hidden="true" /> : <Eye aria-hidden="true" />}
          </Button>
        </div>
      )}
    </FieldFrame>
  )
}
