import { CircleCheck, CircleX } from "lucide-react"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import type { Decision } from "@/features/admin-shared/hooks/useDecision"

const REASON_MAX = 500

export interface DecisionText {
  title: string
  description: string
  confirmLabel: string
}

export interface DecisionDialogProps {
  decision: Pick<Decision<object>, "dialog" | "sending" | "dialogError" | "confirm" | "closeDialog" | "restoreFocus">
  text: DecisionText
  /** Có thì bắt buộc nhập lý do, và nút xác nhận là nút nguy hiểm. `max`: độ dài tối đa, mặc định 500 ký tự. */
  reason?: { label: string; placeholder: string; max?: number }
}

/** Hộp hỏi lại trước một quyết định của quản trị viên. */
export function DecisionDialog({ decision, text, reason }: DecisionDialogProps) {
  const open = decision.dialog === "confirm"
  return (
    <ConfirmDialog
      {...text}
      open={open}
      onOpenChange={(next) => (next ? undefined : decision.closeDialog())}
      cancelLabel="Quay lại"
      destructive={reason !== undefined}
      confirmIcon={reason ? <CircleX aria-hidden="true" /> : <CircleCheck aria-hidden="true" />}
      reasonMode={reason ? "required" : "none"}
      reasonLabel={reason?.label}
      reasonMaxLength={reason?.max ?? REASON_MAX}
      reasonPlaceholder={reason?.placeholder}
      pending={open && decision.sending !== null}
      error={decision.dialogError}
      onConfirm={decision.confirm}
      onCloseAutoFocus={decision.restoreFocus}
    />
  )
}
