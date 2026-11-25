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

export interface ConfirmDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  title: string
  description: string
  confirmLabel: string
  cancelLabel?: string
  /** Bắt buộc nhập lý do: nút xác nhận khóa tới khi có chữ. */
  reasonRequired?: boolean
  /** Đang gửi: nút xác nhận hiện "Đang xử lý…", không đóng được hộp thoại. */
  pending?: boolean
  /** Lỗi từ máy chủ, hiện trong hộp thoại. */
  error?: string
  /** Hành động không hoàn tác (từ chối, gỡ, khóa): nút xác nhận màu nguy hiểm, kèm biểu tượng và nhãn cụ thể. */
  destructive?: boolean
  /** Biểu tượng của nút xác nhận; mặc định khi `destructive` bật là thùng rác. */
  confirmIcon?: ReactNode
  onConfirm: (reason?: string) => void
}

/** Hộp thoại xác nhận dùng cho thao tác không hoàn tác; có ô lý do bắt buộc khi nghiệp vụ yêu cầu. */
export function ConfirmDialog(props: ConfirmDialogProps) {
  const { open, onOpenChange, pending = false } = props
  return (
    <AlertDialog open={open} onOpenChange={(next) => (pending ? undefined : onOpenChange(next))}>
      <AlertDialogContent>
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
  pending = false,
  error,
  destructive = false,
  confirmIcon,
  onConfirm,
}: ConfirmDialogProps) {
  const [reason, setReason] = useState("")
  const trimmed = reason.trim()
  const blocked = reasonRequired && trimmed.length === 0

  return (
    <>
      <AlertDialogHeader>
        <AlertDialogTitle>{title}</AlertDialogTitle>
        <AlertDialogDescription>{description}</AlertDialogDescription>
      </AlertDialogHeader>
      {reasonRequired ? (
        <div className="flex flex-col gap-2">
          <Label htmlFor="confirm-reason">Lý do (bắt buộc)</Label>
          <Textarea
            id="confirm-reason"
            value={reason}
            disabled={pending}
            onChange={(event) => setReason(event.target.value)}
            placeholder="Nhập lý do để người nhận biết"
          />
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
          onClick={() => onConfirm(reasonRequired ? trimmed : undefined)}
        >
          {confirmIcon ?? (destructive ? <Trash2 aria-hidden="true" /> : null)}
          {confirmLabel}
        </Button>
      </AlertDialogFooter>
    </>
  )
}
