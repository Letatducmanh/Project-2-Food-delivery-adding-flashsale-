import { CircleCheck, CircleX } from "lucide-react"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import type { Decision } from "@/features/admin-shared/hooks/useDecision"

const REASON_MAX = 500

export interface DecisionDialogProps {
  decision: Pick<Decision<object>, "dialog" | "sending" | "dialogError" | "confirm" | "closeDialog" | "restoreFocus">
  text: { title: string; description: string; confirmLabel: string }
  /** Có thì bắt buộc nhập lý do, và nút xác nhận là nút nguy hiểm. */
  reason?: { label: string; placeholder: string }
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
      reasonMaxLength={REASON_MAX}
      reasonPlaceholder={reason?.placeholder}
      pending={open && decision.sending !== null}
      error={decision.dialogError}
      onConfirm={decision.confirm}
      onCloseAutoFocus={decision.restoreFocus}
    />
  )
}
