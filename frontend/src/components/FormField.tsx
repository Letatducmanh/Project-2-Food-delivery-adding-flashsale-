import * as React from "react"
import { Input } from "@/components/ui/input"
import { Label } from "@/components/ui/label"
import { cn } from "@/lib/utils"

export interface FieldFrameProps {
  id: string
  label: string
  /** Thông báo lỗi hiện dưới đúng ô (role="alert"). */
  error?: string
  /** Gợi ý quy tắc, hiện dưới ô. */
  hint?: string
  /** Dòng nhắc nhỏ (không phải lỗi), hiện dưới ô, dưới cả lỗi nếu có. */
  note?: string
  className?: string
  children: (aria: {
    id: string
    "aria-invalid": true | undefined
    "aria-describedby": string | undefined
  }) => React.ReactNode
}

/** Khung chung của một ô: nhãn (14px, 500) cách ô 8px, ô, gợi ý, lỗi dưới ô. */
export function FieldFrame({ id, label, error, hint, note, className, children }: FieldFrameProps) {
  const hintId = `${id}-hint`
  const errorId = `${id}-error`
  const noteId = `${id}-note`
  // Có lỗi thì chỉ hiện lỗi: gợi ý và lỗi thường nói cùng một quy tắc, để cả hai thành hai khối chữ liền nhau.
  const showHint = Boolean(hint) && !error && !note
  const describedBy = [error ? errorId : null, note ? noteId : null, showHint ? hintId : null].filter(Boolean).join(" ")
  return (
    <div className={cn("flex flex-col gap-2", className)}>
      <Label htmlFor={id}>{label}</Label>
      {children({
        id,
        "aria-invalid": error ? true : undefined,
        "aria-describedby": describedBy || undefined,
      })}
      {showHint ? (
        <p id={hintId} className="text-sm leading-5 text-foreground-muted">
          {hint}
        </p>
      ) : null}
      {error ? (
        <p id={errorId} role="alert" className="text-sm leading-5 text-destructive">
          {error}
        </p>
      ) : null}
      {note ? (
        <p id={noteId} className="text-sm leading-5 text-foreground-muted">
          {note}
        </p>
      ) : null}
    </div>
  )
}

export type FormFieldProps = Omit<React.ComponentProps<typeof Input>, "id"> & {
  id: string
  label: string
  error?: string
  hint?: string
  note?: string
  wrapperClassName?: string
}

/** Ô nhập có nhãn, gợi ý và lỗi theo ô. Dùng với react-hook-form: `<FormField {...register("email")} />`. */
export function FormField({ id, label, error, hint, note, wrapperClassName, ...inputProps }: FormFieldProps) {
  return (
    <FieldFrame id={id} label={label} error={error} hint={hint} note={note} className={wrapperClassName}>
      {(aria) => <Input {...aria} {...inputProps} />}
    </FieldFrame>
  )
}
