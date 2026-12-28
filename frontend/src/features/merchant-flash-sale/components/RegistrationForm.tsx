import { zodResolver } from "@hookform/resolvers/zod"
import { CircleAlert, CircleCheck, Info, ListChecks, UtensilsCrossed } from "lucide-react"
import { useMemo, useRef, useState } from "react"
import { useController, useForm } from "react-hook-form"
import { Link } from "react-router"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import { EmptyState } from "@/components/EmptyState"
import { FormField } from "@/components/FormField"
import { MoneyField } from "@/components/MoneyField"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { applyServerError } from "@/features/auth/formErrors"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import type { RegisterItemBody, Registration } from "@/features/merchant-flash-sale/api/types"
import { DishPicker } from "@/features/merchant-flash-sale/components/DishPicker"
import { dishChoices } from "@/features/merchant-flash-sale/dishChoices"
import { useRegisterItem } from "@/features/merchant-flash-sale/hooks/useRegisterItem"
import { merchantFlashSalePath } from "@/features/merchant-flash-sale/merchantFlashSaleParams"
import {
  REGISTRATION_DEFAULTS,
  registrationSchema,
  toRegisterBody,
  type RegistrationValues,
} from "@/features/merchant-flash-sale/registrationSchema"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"
import { formatInteger, formatMoney } from "@/lib/format"

const FIELDS = ["dishId", "salePrice", "totalQuantity", "maxPerCustomer"] as const satisfies ReadonlyArray<keyof RegistrationValues>

const NO_UNDO = "Gửi rồi thì không sửa hoặc rút lại được."

interface Notice {
  tone: "success" | "info" | "error"
  text: string
}

const NOTICE_STYLE = {
  success: { variant: "success", icon: CircleCheck },
  info: { variant: "default", icon: Info },
  error: { variant: "destructive", icon: CircleAlert },
} as const

export interface RegistrationFormProps {
  sessionId: number
  /** Phiên đã rời danh sách nhận đăng ký trong lúc đang mở: khóa gửi, giữ nội dung đã nhập. */
  sessionClosed: boolean
  dishes: MerchantDish[]
  registrations: Registration[]
}

/** Chọn món, nhập giá và số suất, xác nhận rồi gửi. Gửi xong ở lại để đăng ký món tiếp theo. */
export function RegistrationForm({ sessionId, sessionClosed, dishes, registrations }: RegistrationFormProps) {
  const choices = useMemo(() => dishChoices(dishes, registrations), [dishes, registrations])
  const selectable = useMemo(
    () => new Map(choices.filter((choice) => choice.lock === null).map(({ dish }) => [dish.id, dish])),
    [choices]
  )
  const resolver = useMemo(() => zodResolver(registrationSchema((id) => selectable.get(id)?.price)), [selectable])
  const form = useForm<RegistrationValues>({ resolver, mode: "onTouched", defaultValues: REGISTRATION_DEFAULTS })
  const { control, formState, register } = form
  const { errors, touchedFields, isSubmitted } = formState
  const { ref: dishRef, value: dishId } = useController({ control, name: "dishId" }).field
  const { ref: salePriceRef, ...salePrice } = useController({ control, name: "salePrice" }).field
  /** Món đang chọn; món vừa bị khóa hoặc bị gỡ thì coi như chưa chọn. */
  const selected = dishId === null ? undefined : selectable.get(dishId)

  const { register: registerItem, pending } = useRegisterItem(sessionId)
  const [rejectedSession, setRejectedSession] = useState(false)
  const closed = sessionClosed || rejectedSession
  const [notice, setNotice] = useState<Notice | null>(null)
  const [request, setRequest] = useState<{ body: RegisterItemBody; dish: MerchantDish } | null>(null)
  const [dialogOpen, setDialogOpen] = useState(false)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)
  /** Ô nhận con trỏ khi hộp thoại đóng vì lỗi theo ô. */
  const focusAfterClose = useRef<keyof RegistrationValues | null>(null)

  // Phiên đóng khi hộp thoại đang mở: đóng hộp thoại, câu báo ở đầu trang (điều chỉnh state khi render).
  if (dialogOpen && closed && !pending) setDialogOpen(false)

  function selectDish(id: number) {
    form.setValue("dishId", id, { shouldDirty: true, shouldTouch: true, shouldValidate: true })
    if (touchedFields.salePrice || isSubmitted) void form.trigger("salePrice")
  }

  function askToConfirm(values: RegistrationValues) {
    if (closed || !selected) return
    setNotice(null)
    setDialogError(undefined)
    setRequest({ body: toRegisterBody(sessionId, values), dish: selected })
    setDialogOpen(true)
  }

  async function send() {
    // Nút trong hộp thoại còn bấm được lúc hộp thoại đang mờ dần: đã đóng thì không gửi nữa.
    if (!request || !dialogOpen) return
    setDialogError(undefined)
    const result = await registerItem(request.body)
    if (result === null) return
    if (result.kind === "failed") {
      handleFailure(result.error)
      return
    }
    setDialogOpen(false)
    form.reset(REGISTRATION_DEFAULTS)
    setNotice(
      result.kind === "registered"
        ? { tone: "success", text: `Đã gửi đăng ký ${request.dish.name}. Chờ quản trị viên duyệt.` }
        : { tone: "info", text: "Đăng ký đã được ghi nhận từ lần gửi trước. Kiểm tra lại giá và số suất trong danh sách." }
    )
  }

  function handleFailure(error: ApiError) {
    const text = commerceErrorMessage(error, "merchantFlashSale")
    switch (error.code) {
      case "SESSION_NOT_FOUND":
      case "SESSION_NOT_SCHEDULED":
        setDialogOpen(false)
        setRejectedSession(true)
        return
      case "VALIDATION_ERROR": {
        setDialogOpen(false)
        focusAfterClose.current = FIELDS.find((name) => error.fieldErrors[name]) ?? null
        const { formError } = applyServerError(error, form, FIELDS)
        if (formError) setNotice({ tone: "error", text: formError })
        return
      }
      case "ITEM_ALREADY_REGISTERED":
      case "DISH_NOT_FOUND":
        setDialogOpen(false)
        setNotice({ tone: "error", text })
        return
      default:
        // Bấm lại được ngay (mất mạng, hết giờ chờ, máy chủ bận): giữ hộp thoại.
        setDialogError(text)
    }
  }

  return (
    <>
      {closed ? <NoticeAlert notice={{ tone: "error", text: "Phiên này không còn nhận đăng ký." }} /> : null}
      {notice ? <NoticeAlert notice={notice} /> : null}

      {selectable.size === 0 ? (
        <div className="rounded-card border border-border bg-surface">
          {choices.length === 0 ? (
            <EmptyState
              icon={UtensilsCrossed}
              title="Quán chưa có món nào được duyệt"
              description="Món được quản trị viên duyệt rồi mới đăng ký Flash Sale được."
            />
          ) : (
            <EmptyState
              icon={ListChecks}
              title="Mọi món đã được đăng ký trong phiên này"
              action={
                <Button asChild variant="outline">
                  <Link to={merchantFlashSalePath()}>Về trang Flash Sale</Link>
                </Button>
              }
            />
          )}
        </div>
      ) : (
        <form onSubmit={(event) => void form.handleSubmit(askToConfirm)(event)} noValidate className="grid grid-cols-[minmax(0,1fr)_360px] items-start gap-6">
          <DishPicker
            choices={choices}
            selectedId={selected?.id}
            error={errors.dishId?.message}
            firstRef={dishRef}
            onSelect={selectDish}
          />
          <section aria-label="Thông tin bán" className="flex flex-col gap-4 rounded-card border border-border bg-surface p-6">
            <h2 className="text-xl leading-7 font-semibold">Thông tin bán</h2>
            <MoneyField
              id="dang-ky-salePrice"
              label="Giá sale (đồng)"
              hint={selected ? `Phải thấp hơn giá gốc ${formatMoney(selected.price)}` : "Chọn món để xem giá gốc"}
              error={errors.salePrice?.message}
              value={salePrice.value}
              onValueChange={salePrice.onChange}
              onBlur={salePrice.onBlur}
              ref={salePriceRef}
            />
            <FormField
              id="dang-ky-totalQuantity"
              label="Tổng số suất"
              inputMode="numeric"
              autoComplete="off"
              error={errors.totalQuantity?.message}
              {...register("totalQuantity", {
                onChange: () => {
                  if (touchedFields.maxPerCustomer || isSubmitted) void form.trigger("maxPerCustomer")
                },
              })}
            />
            <FormField
              id="dang-ky-maxPerCustomer"
              label="Tối đa mỗi khách"
              inputMode="numeric"
              autoComplete="off"
              hint="Từ 1 đến 99 suất"
              error={errors.maxPerCustomer?.message}
              {...register("maxPerCustomer")}
            />
            <Alert role="note" className="gap-y-0 border-tone-warning-foreground/30 bg-tone-warning text-tone-warning-foreground">
              <Info aria-hidden="true" />
              <AlertDescription>{NO_UNDO}</AlertDescription>
            </Alert>
            <Button type="submit" disabled={closed}>
              Gửi đăng ký
            </Button>
          </section>
        </form>
      )}

      {request ? (
        <ConfirmDialog
          open={dialogOpen}
          onOpenChange={setDialogOpen}
          title={`Đăng ký ${request.dish.name}?`}
          description={`Giá sale ${formatMoney(request.body.salePrice)}, giá gốc ${formatMoney(request.dish.price)}. ${formatInteger(request.body.totalQuantity)} suất, tối đa ${request.body.maxPerCustomer} suất mỗi khách. ${NO_UNDO}`}
          cancelLabel="Quay lại"
          confirmLabel="Gửi đăng ký"
          pending={pending}
          error={dialogError}
          onConfirm={() => void send()}
          onCloseAutoFocus={(event) => {
            if (focusAfterClose.current === null) return
            event.preventDefault()
            form.setFocus(focusAfterClose.current)
            focusAfterClose.current = null
          }}
        />
      ) : null}
    </>
  )
}

/** Câu báo ở đầu trang; món đã nằm trong danh sách (thành công, đã ghi nhận) thì kèm liên kết tới đó. */
function NoticeAlert({ notice }: { notice: Notice }) {
  const { variant, icon: Icon } = NOTICE_STYLE[notice.tone]
  return (
    <Alert variant={variant} className="gap-y-0 py-2">
      <Icon aria-hidden="true" />
      <AlertDescription>
        <span>{notice.text}</span>
        {notice.tone === "error" ? null : (
          <>
            {" "}
            <Link to={merchantFlashSalePath()} className="font-medium">
              Xem món đã đăng ký
            </Link>
          </>
        )}
      </AlertDescription>
    </Alert>
  )
}
