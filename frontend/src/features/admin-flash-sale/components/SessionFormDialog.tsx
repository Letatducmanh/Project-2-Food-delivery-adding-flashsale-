import { zodResolver } from "@hookform/resolvers/zod"
import { CircleAlert } from "lucide-react"
import { useRef, useState } from "react"
import { useForm, useWatch } from "react-hook-form"
import { FieldFrame, FormField } from "@/components/FormField"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Dialog, DialogClose, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import type { SessionEditor } from "@/features/admin-flash-sale/hooks/useSessionEditor"
import {
  EMPTY_SESSION_FORM,
  hasSessionChanges,
  nameLength,
  SESSION_NAME_MAX,
  sessionFormSchema,
  sessionFormValues,
  sessionPreview,
  toSessionDraft,
  type SessionFormValues,
} from "@/features/admin-flash-sale/sessionForm"
import { useFocusAfterUnlock } from "@/features/merchant-restaurant/hooks/useFormOutcome"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"
import { cn } from "@/lib/utils"

/** Theo thứ tự trên hộp: con trỏ vào ô lỗi đầu tiên. */
const FIELDS = ["name", "startAt", "endAt"] as const satisfies ReadonlyArray<keyof SessionFormValues>

/** Hộp tạo và sửa phiên. */
export function SessionFormDialog({ editor }: { editor: SessionEditor }) {
  return (
    <Dialog open={editor.open} onOpenChange={(next) => (next ? undefined : editor.close())}>
      <DialogContent
        showCloseButton={false}
        className="max-w-xl gap-6 p-6"
        // Bấm trượt ra ngoài không được làm mất nội dung đang nhập.
        onInteractOutside={(event) => event.preventDefault()}
        onCloseAutoFocus={editor.restoreFocus}
      >
        <SessionForm key={editor.formId} editor={editor} />
      </DialogContent>
    </Dialog>
  )
}

/** Nội dung nạp một lần khi mở: danh sách tải lại phía sau không đụng tới chữ đang nhập. */
function SessionForm({ editor }: { editor: SessionEditor }) {
  const { session, pending } = editor
  const form = useForm<SessionFormValues>({
    resolver: zodResolver(sessionFormSchema),
    mode: "onTouched",
    // Thư viện đưa con trỏ theo thứ tự đăng ký ô, không theo thứ tự trên hộp.
    shouldFocusError: false,
    defaultValues: session ? sessionFormValues(session) : EMPTY_SESSION_FORM,
  })
  const { errors } = form.formState
  const values = { ...EMPTY_SESSION_FORM, ...useWatch({ control: form.control }) }
  const [failure, setFailure] = useState<string | null>(null)
  const failureRef = useRef<HTMLDivElement>(null)
  /** Con trỏ tới ô lỗi đầu tiên, không có thì tới câu báo ở đầu hộp. */
  const focusFailure = useFocusAfterUnlock(() => {
    const field = FIELDS.find((name) => form.getFieldState(name).error)
    if (field) form.setFocus(field)
    else failureRef.current?.focus()
  })

  async function send(next: SessionFormValues) {
    setFailure(null)
    const error = await editor.submit(toSessionDraft(next, session))
    if (error) showError(error)
  }

  function showError(error: ApiError) {
    const wrong = error.code === "VALIDATION_ERROR" ? FIELDS.filter((name) => error.fieldErrors[name]) : []
    for (const name of wrong) form.setError(name, { type: "server", message: error.fieldErrors[name] })
    if (wrong.length === 0) setFailure(commerceErrorMessage(error, "adminFlashSale"))
    focusFailure()
  }

  const start = form.register("startAt", {
    // Câu "phải sau giờ bắt đầu" ở ô kia có thể vừa hết đúng.
    onChange: () => {
      if (form.getFieldState("endAt").error) void form.trigger("endAt")
    },
  })
  const length = nameLength(values.name)

  return (
    <form onSubmit={(event) => void form.handleSubmit(send, focusFailure)(event)} noValidate>
      <fieldset disabled={pending} className="flex min-w-0 flex-col gap-5">
        <DialogHeader>
          <DialogTitle className="text-xl">{session ? "Sửa phiên" : "Tạo phiên Flash Sale"}</DialogTitle>
        </DialogHeader>
        {failure ? (
          <Alert ref={failureRef} tabIndex={-1} variant="destructive">
            <CircleAlert aria-hidden="true" />
            <AlertDescription className="min-w-0 wrap-anywhere">{failure}</AlertDescription>
          </Alert>
        ) : null}
        <FieldFrame id="phien-ten" label="Tên phiên" error={errors.name?.message}>
          {(aria) => (
            <>
              <Input {...aria} autoComplete="off" {...form.register("name")} />
              <p className={cn("-mt-1 self-end text-xs leading-4 tabular-nums", length > SESSION_NAME_MAX ? "text-destructive" : "text-foreground-muted")}>
                {length}/{SESSION_NAME_MAX}
              </p>
            </>
          )}
        </FieldFrame>
        <div className="flex flex-col gap-3">
          <div className="grid grid-cols-2 items-start gap-4">
            <FormField id="phien-bat-dau" type="datetime-local" label="Bắt đầu" error={errors.startAt?.message} {...start} />
            <FormField id="phien-ket-thuc" type="datetime-local" label="Kết thúc" error={errors.endAt?.message} {...form.register("endAt")} />
          </div>
          <p role="status" aria-label="Khung giờ đã nhập" className="text-base leading-6 font-medium tabular-nums">
            {sessionPreview(values) ?? <span className="font-normal text-foreground-muted">Nhập đủ hai giờ để xem lại khung giờ.</span>}
          </p>
          <DialogDescription className="text-sm leading-5">
            Giờ bắt đầu phải sau hiện tại. Khung giờ không được chồng lên phiên khác.
          </DialogDescription>
        </div>
        <DialogFooter className="gap-3">
          <DialogClose asChild>
            <Button type="button" variant="outline">
              Hủy
            </Button>
          </DialogClose>
          <Button type="submit" loading={pending} disabled={session !== null && !hasSessionChanges(values, session)}>
            {session ? "Lưu" : "Tạo phiên"}
          </Button>
        </DialogFooter>
      </fieldset>
    </form>
  )
}
