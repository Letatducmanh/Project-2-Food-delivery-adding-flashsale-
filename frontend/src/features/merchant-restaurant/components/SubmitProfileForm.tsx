import { zodResolver } from "@hookform/resolvers/zod"
import { FileText } from "lucide-react"
import { useRef, useState, type ReactNode } from "react"
import { FormProvider, useController, useForm, useFormContext } from "react-hook-form"
import { FileButton } from "@/components/FileButton"
import { NoticeAlert } from "@/components/NoticeAlert"
import { Button } from "@/components/ui/button"
import type { DocumentType } from "@/features/merchant-restaurant/api/types"
import { CuisineInput, INFO_FIELDS, InfoFields } from "@/features/merchant-restaurant/components/InfoFields"
import { useFormOutcome } from "@/features/merchant-restaurant/hooks/useFormOutcome"
import { useSubmitRestaurant } from "@/features/merchant-restaurant/hooks/useSubmitRestaurant"
import {
  EMPTY_SUBMIT_FORM,
  submitSchema,
  toSubmitBody,
  type CheckedSubmitValues,
  type SubmitValues,
} from "@/features/merchant-restaurant/profileForm"
import { DOCUMENT_LABELS } from "@/features/merchant-restaurant/profileRules"
import { useCuisineTypes } from "@/features/restaurants/hooks/useCuisineTypes"
import { DOCUMENT_UPLOAD, formatFileSize } from "@/lib/uploadFile"

const DOCUMENT_FIELDS = { businessLicense: "BUSINESS_LICENSE", foodSafetyCertificate: "FOOD_SAFETY_CERTIFICATE" } as const satisfies Partial<
  Record<keyof SubmitValues, DocumentType>
>
type DocumentField = keyof typeof DOCUMENT_FIELDS

const FIELDS = [...INFO_FIELDS, "businessLicense", "foodSafetyCertificate"] as const

/** Khai hồ sơ quán lần đầu. Thành công thì bản đệm có hồ sơ và trang tự chuyển sang hồ sơ đang chờ duyệt. */
export function SubmitProfileForm() {
  const submit = useSubmitRestaurant()
  const { isSuccess: cuisinesReady } = useCuisineTypes()
  const form = useForm<SubmitValues, unknown, CheckedSubmitValues>({
    resolver: zodResolver(submitSchema),
    mode: "onTouched",
    shouldFocusError: false,
    defaultValues: EMPTY_SUBMIT_FORM,
  })
  const { notice, noticeRef, showNotice, showError, clear, focusError } = useFormOutcome(form, FIELDS)
  const [pending, setPending] = useState(false)
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)

  async function send(values: CheckedSubmitValues) {
    if (busy.current) return
    busy.current = true
    setPending(true)
    clear()
    const result = await submit(toSubmitBody(values))
    busy.current = false
    setPending(false)
    if (result.kind === "unknown") {
      showNotice("Chưa rõ hồ sơ đã gửi được chưa. Kiểm tra mạng rồi bấm lại.")
    } else if (result.kind === "failed") {
      const { error } = result
      const unnamed = error.code === "PAYLOAD_TOO_LARGE" && !FIELDS.some((field) => error.fieldErrors[field])
      if (unnamed) showNotice("Hai tệp quá lớn. Mỗi tệp tối đa 10 MB.")
      else showError(error)
    }
  }

  return (
    <section className="mx-auto flex w-full max-w-2xl flex-col gap-6">
      <div className="flex flex-col gap-1">
        <h1 className="text-3xl leading-9 font-bold tracking-tight">Khai hồ sơ quán</h1>
        <p className="text-base leading-6 text-foreground-muted">
          Quản trị viên duyệt hồ sơ xong thì bạn mới thêm món và nhận đơn được.
        </p>
      </div>
      {notice ? <NoticeAlert notice={notice} ref={noticeRef} /> : null}
      <FormProvider {...form}>
        <form onSubmit={(event) => void form.handleSubmit(send, focusError)(event)} noValidate>
          <fieldset disabled={pending} className="flex min-w-0 flex-col gap-6">
            <Block id="khai-thong-tin" title="Thông tin quán">
              <InfoFields />
            </Block>
            <Block id="khai-loai-hinh" title="Loại hình">
              <CuisineInput labelledBy="khai-loai-hinh" />
            </Block>
            <Block id="khai-giay-to" title="Giấy tờ">
              <p className="text-sm leading-5 text-foreground-muted">PDF, JPEG hoặc PNG, mỗi tệp tối đa 10 MB.</p>
              <div className="grid grid-cols-2 items-start gap-4">
                <DocumentInput name="businessLicense" />
                <DocumentInput name="foodSafetyCertificate" />
              </div>
            </Block>
            <div className="flex justify-end">
              <Button type="submit" loading={pending} disabled={!cuisinesReady}>
                Gửi hồ sơ
              </Button>
            </div>
          </fieldset>
        </form>
      </FormProvider>
    </section>
  )
}

function Block({ id, title, children }: { id: string; title: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-4 rounded-card border border-border bg-surface p-6">
      <h2 id={id} className="text-xl leading-7 font-semibold">
        {title}
      </h2>
      {children}
    </div>
  )
}

function DocumentInput({ name }: { name: DocumentField }) {
  const { setValue, setError } = useFormContext<SubmitValues>()
  const {
    field: { ref, value: file },
    fieldState,
  } = useController<SubmitValues, DocumentField>({ name })
  const label = DOCUMENT_LABELS[DOCUMENT_FIELDS[name]]
  const labelId = `khai-${name}`
  const errorId = `khai-${name}-error`
  const error = fieldState.error?.message
  return (
    <div role="group" aria-labelledby={labelId} className="flex min-w-0 flex-col gap-2">
      <p id={labelId} className="text-sm leading-5 font-medium">
        {label}
      </p>
      <div className="flex flex-1 flex-col items-center justify-center gap-3 rounded-control border border-dashed border-input bg-background p-4 text-center">
        <FileText className="size-6 text-foreground-muted" strokeWidth={1.75} aria-hidden="true" />
        {file ? (
          <p className="max-w-full text-sm leading-5">
            <span className="line-clamp-2 font-medium wrap-anywhere" title={file.name}>
              {file.name}
            </span>
            <span className="text-foreground-muted">{formatFileSize(file.size)}</span>
          </p>
        ) : (
          <p className="text-sm leading-5 text-foreground-muted">Chưa chọn tệp</p>
        )}
        <FileButton
          ref={ref}
          rule={DOCUMENT_UPLOAD}
          variant="outline"
          size="sm"
          aria-describedby={error ? `${labelId} ${errorId}` : labelId}
          onSelect={(selected) => setValue(name, selected, { shouldDirty: true, shouldTouch: true, shouldValidate: true })}
          onReject={(message) => setError(name, { type: "file", message })}
        >
          {file ? "Chọn tệp khác" : "Chọn tệp"}
        </FileButton>
      </div>
      {error ? (
        <p id={errorId} role="alert" className="text-sm leading-5 text-destructive">
          {error}
        </p>
      ) : null}
    </div>
  )
}
