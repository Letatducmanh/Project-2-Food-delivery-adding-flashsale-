import { zodResolver } from "@hookform/resolvers/zod"
import { Info } from "lucide-react"
import { useEffect, useEffectEvent, useMemo, useRef, useState } from "react"
import { useController, useForm, useWatch } from "react-hook-form"
import { Link } from "react-router"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import { FieldFrame, FormField } from "@/components/FormField"
import { MoneyField } from "@/components/MoneyField"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Textarea } from "@/components/ui/textarea"
import { applyServerError } from "@/features/auth/formErrors"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { DishImageField } from "@/features/merchant-dishes/components/DishImageField"
import { DishNoticeAlert, type DishNotice } from "@/features/merchant-dishes/components/DishNoticeAlert"
import {
  DESCRIPTION_MAX,
  descriptionLength,
  dishFormSchema,
  dishFormValues,
  EMPTY_DISH_FORM,
  hasDishChanges,
  type DishFormValues,
} from "@/features/merchant-dishes/dishForm"
import { CategorySelect } from "@/features/merchant-menu-categories/components/CategorySelect"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"
import { cn } from "@/lib/utils"

/** Theo thứ tự trên trang: con trỏ vào ô lỗi đầu tiên. */
const FIELDS = ["image", "name", "description", "price", "categoryId"] as const satisfies ReadonlyArray<keyof DishFormValues>

export type DishFormOutcome =
  /** Đã lưu; `notice` thì ở lại với biểu mẫu trống. */
  | { kind: "saved"; notice?: DishNotice }
  /** Giữ nội dung, báo ở đầu trang. */
  | { kind: "blocked"; notice: DishNotice }
  /** Lỗi theo ô thì gắn vào ô, lỗi khác thì bấm lại được. */
  | { kind: "failed"; error: ApiError }

export interface DishFormProps {
  /** Món đang sửa; không có là thêm món (có thêm ô giá và danh mục). */
  dish?: MerchantDish
  submitLabel: string
  cancelTo: string
  reminder: string
  /** Có thì hỏi lại trước khi gửi. */
  confirm?: { title: string; description: string; confirmLabel: string }
  onSave: (values: DishFormValues) => Promise<DishFormOutcome>
}

/** Biểu mẫu món dùng chung cho thêm và sửa. Gửi một lần; mọi lỗi giữ nguyên nội dung và ảnh đã chọn. */
export function DishForm({ dish, submitLabel, cancelTo, reminder, confirm, onSave }: DishFormProps) {
  const creating = dish === undefined
  const resolver = useMemo(() => zodResolver(dishFormSchema(creating ? "create" : "edit")), [creating])
  const form = useForm<DishFormValues>({ resolver, mode: "onTouched", defaultValues: dish ? dishFormValues(dish) : EMPTY_DISH_FORM })
  const { control, register } = form
  const { errors } = form.formState
  const { ref: imageRef, value: image } = useController({ control, name: "image" }).field
  const values = { ...EMPTY_DISH_FORM, ...useWatch({ control }) }

  const [notice, setNotice] = useState<DishNotice | null>(null)
  const [pending, setPending] = useState(false)
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  const [request, setRequest] = useState<DishFormValues | null>(null)
  const [dialogOpen, setDialogOpen] = useState(false)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  const noticeRef = useRef<HTMLDivElement>(null)

  /** Trả `false` khi không có gì cần xem. */
  function focusOutcome(): boolean {
    const field = FIELDS.find((name) => form.getFieldState(name).error)
    if (field) form.setFocus(field)
    else noticeRef.current?.focus()
    return field !== undefined || noticeRef.current !== null
  }

  // Ô đang khóa thì không nhận con trỏ: chờ biểu mẫu mở khóa rồi mới đưa con trỏ tới kết quả.
  const [outcomes, setOutcomes] = useState(0)
  const onOutcome = useEffectEvent(focusOutcome)
  useEffect(() => {
    if (outcomes > 0) onOutcome()
  }, [outcomes])

  function submit(next: DishFormValues) {
    setNotice(null)
    if (!confirm) {
      void send(next)
      return
    }
    setDialogError(undefined)
    setRequest(next)
    setDialogOpen(true)
  }

  async function send(next: DishFormValues) {
    if (busy.current) return
    busy.current = true
    setPending(true)
    setDialogError(undefined)
    const outcome = await onSave(next)
    busy.current = false
    setPending(false)
    setOutcomes((count) => count + 1)
    if (outcome.kind === "failed") {
      showError(outcome.error)
      return
    }
    setDialogOpen(false)
    if (outcome.kind === "saved") form.reset(EMPTY_DISH_FORM)
    if (outcome.notice) setNotice(outcome.notice)
  }

  function showError(error: ApiError) {
    const text = commerceErrorMessage(error, "merchantDish")
    if (error.code === "PAYLOAD_TOO_LARGE") {
      setDialogOpen(false)
      form.setError("image", { type: "server", message: text })
    } else if (error.code === "VALIDATION_ERROR") {
      setDialogOpen(false)
      const { formError } = applyServerError(error, form, FIELDS)
      if (formError) setNotice({ tone: "error", text: formError })
    } else if (dialogOpen) {
      setDialogError(text)
    } else {
      setNotice({ tone: "error", text })
    }
  }

  return (
    <>
      {notice ? <DishNoticeAlert notice={notice} ref={noticeRef} /> : null}
      <form onSubmit={(event) => void form.handleSubmit(submit)(event)} noValidate>
        <fieldset disabled={pending} className="grid grid-cols-[20rem_minmax(0,1fr)] items-start gap-6">
          <DishImageField
            file={image}
            dish={dish}
            error={errors.image?.message}
            onSelect={(file) => form.setValue("image", file, { shouldDirty: true, shouldTouch: true, shouldValidate: true })}
            onReject={(message) => form.setError("image", { type: "file", message })}
            ref={imageRef}
          />
          <section aria-label="Thông tin món" className="flex min-w-0 flex-col gap-4 rounded-card border border-border bg-surface p-6">
            <h2 className="text-xl leading-7 font-semibold">Thông tin món</h2>
            <FormField id="mon-name" label="Tên món" autoComplete="off" error={errors.name?.message} {...register("name")} />
            <FieldFrame id="mon-description" label="Mô tả (không bắt buộc)" error={errors.description?.message}>
              {(aria) => (
                <>
                  <Textarea {...aria} rows={4} {...register("description")} />
                  <DescriptionCount length={descriptionLength(values.description)} />
                </>
              )}
            </FieldFrame>
            {creating ? (
              <PriceAndCategory control={control} errors={{ price: errors.price?.message, categoryId: errors.categoryId?.message }} />
            ) : (
              <p className="text-sm leading-5 text-foreground-muted">Đổi giá và danh mục ngay trong danh sách món.</p>
            )}
            <Alert role="note" className="gap-y-0 border-tone-warning-foreground/30 bg-tone-warning text-tone-warning-foreground">
              <Info aria-hidden="true" />
              <AlertDescription>{reminder}</AlertDescription>
            </Alert>
            <div className="flex justify-end gap-3">
              {pending ? (
                <Button variant="outline" type="button">
                  Hủy
                </Button>
              ) : (
                <Button asChild variant="outline">
                  <Link to={cancelTo}>Hủy</Link>
                </Button>
              )}
              <Button type="submit" loading={pending && !dialogOpen} disabled={dish && !hasDishChanges(values, dish)}>
                {submitLabel}
              </Button>
            </div>
          </section>
        </fieldset>
      </form>
      {confirm && request ? (
        <ConfirmDialog
          open={dialogOpen}
          onOpenChange={setDialogOpen}
          title={confirm.title}
          description={confirm.description}
          confirmLabel={confirm.confirmLabel}
          pending={pending}
          error={dialogError}
          onConfirm={() => {
            // Nút còn bấm được lúc hộp thoại đang mờ dần: đã đóng thì không gửi nữa.
            if (dialogOpen) void send(request)
          }}
          onCloseAutoFocus={(event) => {
            if (focusOutcome()) event.preventDefault()
          }}
        />
      ) : null}
    </>
  )
}

function DescriptionCount({ length }: { length: number }) {
  return (
    <p className={cn("self-end text-xs leading-4 tabular-nums", length > DESCRIPTION_MAX ? "text-destructive" : "text-foreground-muted")}>
      {length}/{DESCRIPTION_MAX}
    </p>
  )
}

interface PriceAndCategoryProps {
  control: ReturnType<typeof useForm<DishFormValues>>["control"]
  errors: { price?: string; categoryId?: string }
}

/** Hai ô chỉ có khi thêm món. */
function PriceAndCategory({ control, errors }: PriceAndCategoryProps) {
  const { ref: priceRef, ...price } = useController({ control, name: "price" }).field
  const { ref: categoryRef, ...category } = useController({ control, name: "categoryId" }).field
  return (
    <div className="grid grid-cols-2 items-start gap-4">
      <MoneyField
        id="mon-price"
        label="Giá (đồng)"
        placeholder="Ví dụ 45.000"
        error={errors.price}
        value={price.value}
        onValueChange={price.onChange}
        onBlur={price.onBlur}
        ref={priceRef}
      />
      <CategorySelect
        id="mon-categoryId"
        label="Danh mục (không bắt buộc)"
        error={errors.categoryId}
        value={category.value}
        onValueChange={category.onChange}
        onBlur={category.onBlur}
        ref={categoryRef}
      />
    </div>
  )
}
