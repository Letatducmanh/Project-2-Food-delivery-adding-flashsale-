import { Trash2 } from "lucide-react"
import { useState, type ReactNode } from "react"
import {
  AlertDialog,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Label } from "@/components/ui/label"
import { Textarea } from "@/components/ui/textarea"
import { cn } from "@/lib/utils"

export interface ConfirmDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  title: string
  description: string
  confirmLabel: string
  cancelLabel?: string
  /** Bắt buộc nhập lý do: nút xác nhận khóa tới khi có chữ. Giữ cho 003; tương đương `reasonMode="required"`. */
  reasonRequired?: boolean
  /**
   * Ô lý do: `none` không có ô, `optional` có ô không bắt buộc (trống → `onConfirm(undefined)`), `required` như
   * `reasonRequired`. Không truyền → theo `reasonRequired` (hành vi cũ).
   */
  reasonMode?: "none" | "optional" | "required"
  /** Nhãn ô lý do; mặc định "Lý do (bắt buộc)" hoặc "Lý do (không bắt buộc)". */
  reasonLabel?: string
  /** Độ dài tối đa (đếm theo điểm mã), kèm bộ đếm `n/{max}`; vượt thì khóa nút xác nhận. */
  reasonMaxLength?: number
  /** Gợi ý trong ô lý do; mặc định giữ câu cũ của 003. */
  reasonPlaceholder?: string
  /** Đang gửi: nút xác nhận hiện "Đang xử lý…", không đóng được hộp thoại. */
  pending?: boolean
  /** Lỗi từ máy chủ, hiện trong hộp thoại. */
  error?: string
  /** Hành động không hoàn tác (từ chối, gỡ, khóa): nút xác nhận màu nguy hiểm, kèm biểu tượng và nhãn cụ thể. */
  destructive?: boolean
  /** Biểu tượng của nút xác nhận; mặc định khi `destructive` bật là thùng rác. */
  confirmIcon?: ReactNode
  /** Hộp thoại đã đóng; gọi `preventDefault()` để tự đặt con trỏ thay vì trả về chỗ cũ. */
  onCloseAutoFocus?: (event: Event) => void
  onConfirm: (reason?: string) => void
}

/** Hộp thoại xác nhận dùng cho thao tác không hoàn tác; có ô lý do bắt buộc khi nghiệp vụ yêu cầu. */
export function ConfirmDialog(props: ConfirmDialogProps) {
  const { open, onOpenChange, pending = false } = props
  return (
    <AlertDialog open={open} onOpenChange={(next) => (pending ? undefined : onOpenChange(next))}>
      <AlertDialogContent onCloseAutoFocus={props.onCloseAutoFocus}>
        {/* Nội dung được dựng lại mỗi lần mở nên ô lý do luôn trống. */}
        <ConfirmDialogBody {...props} />
      </AlertDialogContent>
    </AlertDialog>
  )
}

function ConfirmDialogBody({
  title,
  description,
  confirmLabel,
  cancelLabel = "Hủy",
  reasonRequired = false,
  reasonMode,
  reasonLabel,
  reasonMaxLength,
  reasonPlaceholder = "Nhập lý do để người nhận biết",
  pending = false,
  error,
  destructive = false,
  confirmIcon,
  onConfirm,
}: ConfirmDialogProps) {
  const [reason, setReason] = useState("")
  const mode = reasonMode ?? (reasonRequired ? "required" : "none")
  const trimmed = reason.trim()
  const length = Array.from(reason).length
  const tooLong = reasonMaxLength !== undefined && length > reasonMaxLength
  const blocked = (mode === "required" && trimmed.length === 0) || (mode !== "none" && tooLong)
  const label = reasonLabel ?? (mode === "required" ? "Lý do (bắt buộc)" : "Lý do (không bắt buộc)")

  return (
    <>
      <AlertDialogHeader>
        <AlertDialogTitle className="wrap-anywhere">{title}</AlertDialogTitle>
        <AlertDialogDescription className="wrap-anywhere">{description}</AlertDialogDescription>
      </AlertDialogHeader>
      {mode !== "none" ? (
        <div className="flex flex-col gap-2">
          <Label htmlFor="confirm-reason">{label}</Label>
          <Textarea
            id="confirm-reason"
            value={reason}
            disabled={pending}
            onChange={(event) => setReason(event.target.value)}
            placeholder={reasonPlaceholder}
            aria-invalid={tooLong || undefined}
            aria-describedby={reasonMaxLength !== undefined ? "confirm-reason-count" : undefined}
          />
          {reasonMaxLength !== undefined ? (
            <p
              id="confirm-reason-count"
              className={cn("self-end text-xs leading-4 tabular-nums", tooLong ? "text-destructive" : "text-foreground-muted")}
            >
              {length}/{reasonMaxLength}
            </p>
          ) : null}
        </div>
      ) : null}
      {error ? (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      ) : null}
      <AlertDialogFooter>
        <AlertDialogCancel disabled={pending}>{cancelLabel}</AlertDialogCancel>
        <Button
          variant={destructive ? "destructive" : "default"}
          loading={pending}
          disabled={blocked}
          onClick={() => onConfirm(mode === "none" ? undefined : mode === "required" ? trimmed : trimmed || undefined)}
        >
          {confirmIcon ?? (destructive ? <Trash2 aria-hidden="true" /> : null)}
          {confirmLabel}
        </Button>
      </AlertDialogFooter>
    </>
  )
}
