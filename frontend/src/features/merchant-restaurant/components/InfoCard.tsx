import { zodResolver } from "@hookform/resolvers/zod"
import { useId, useState } from "react"
import { FormProvider, useForm, useWatch } from "react-hook-form"
import { NoticeAlert } from "@/components/NoticeAlert"
import type { RestaurantInfoBody, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { CuisineInput, INFO_FIELDS, InfoFields } from "@/features/merchant-restaurant/components/InfoFields"
import { EditActions, ProfileCard } from "@/features/merchant-restaurant/components/ProfileCard"
import { useFormOutcome } from "@/features/merchant-restaurant/hooks/useFormOutcome"
import type { WriteOutcome } from "@/features/merchant-restaurant/hooks/useRestaurantWriter"
import { hasInfoChanges, infoSchema, infoValues, toInfoBody, type InfoValues } from "@/features/merchant-restaurant/profileForm"
import { formatMoney } from "@/lib/format"

/** Phần sửa được của trang hồ sơ, dùng chung cho thông tin và mô tả. */
export interface EditableCardProps<Body> {
  restaurant: RestaurantView
  canEdit: boolean
  editing: boolean
  /** Đang mở biểu mẫu khác. */
  editDisabled: boolean
  /** Trang đang có thao tác ghi. */
  locked: boolean
  /** Thao tác đang ghi là của khối này. */
  pending: boolean
  onEdit: () => void
  onCancel: () => void
  /** `opened`: hồ sơ mà biểu mẫu đang dựa vào. `undefined`: chưa gửi vì đang có thao tác khác. */
  onSave: (opened: RestaurantView, body: Body) => Promise<WriteOutcome | undefined>
}

export function InfoCard(props: EditableCardProps<RestaurantInfoBody>) {
  const { restaurant, canEdit, editing, editDisabled, locked, onEdit } = props
  const cuisines = [...restaurant.cuisines].sort((a, b) => a.position - b.position)
  const rows = [
    ["Số điện thoại", restaurant.phone],
    ["Địa chỉ", [restaurant.street, restaurant.ward, restaurant.province].join(", ")],
    ["Phí giao", formatMoney(restaurant.deliveryFee)],
    ["Loại hình", cuisines.map((cuisine) => cuisine.name).join(" · ")],
  ]
  return (
    <ProfileCard title="Thông tin quán" edit={canEdit ? { open: editing, disabled: editDisabled || locked, onOpen: onEdit } : undefined}>
      {editing ? (
        <InfoForm {...props} />
      ) : (
        <>
          <dl className="grid grid-cols-[8rem_minmax(0,1fr)] gap-x-4 gap-y-3 text-base leading-6">
            {rows.map(([label, value]) => (
              <div key={label} className="contents">
                <dt className="text-foreground-muted">{label}</dt>
                <dd className="break-words">{value}</dd>
              </div>
            ))}
          </dl>
          {restaurant.approvalStatus === "APPROVED" ? (
            <p className="text-sm leading-5 text-foreground-muted">Thay đổi có hiệu lực ngay.</p>
          ) : null}
        </>
      )}
    </ProfileCard>
  )
}

function InfoForm({ restaurant, locked, pending, onCancel, onSave }: EditableCardProps<RestaurantInfoBody>) {
  /** Bản mà biểu mẫu dựa vào. Chỉ đổi khi máy chủ báo lệch, để lượt tải định kỳ không ghi đè nội dung đang nhập. */
  const [opened, setOpened] = useState(restaurant)
  const form = useForm<InfoValues>({
    resolver: zodResolver(infoSchema),
    mode: "onTouched",
    shouldFocusError: false,
    defaultValues: infoValues(opened),
  })
  const values = { ...infoValues(opened), ...useWatch({ control: form.control }) }
  const { notice, noticeRef, showError, clear, focusError } = useFormOutcome(form, INFO_FIELDS)
  const cuisineLabelId = useId()

  async function save(checked: InfoValues) {
    clear()
    const result = await onSave(opened, toInfoBody(checked))
    if (!result || result.ok) return
    if (result.latest) setOpened(result.latest)
    showError(result.error)
  }

  return (
    <FormProvider {...form}>
      <form onSubmit={(event) => void form.handleSubmit(save, focusError)(event)} noValidate>
        <fieldset disabled={pending} className="flex min-w-0 flex-col gap-4">
          {notice ? <NoticeAlert notice={notice} ref={noticeRef} /> : null}
          <InfoFields />
          <div className="flex flex-col gap-1">
            <p id={cuisineLabelId} className="text-sm leading-5 font-medium">
              Loại hình
            </p>
            <CuisineInput labelledBy={cuisineLabelId} current={opened.cuisines} />
          </div>
          {restaurant.approvalStatus === "APPROVED" ? (
            <p className="text-sm leading-5 text-foreground-muted">Thay đổi có hiệu lực ngay.</p>
          ) : null}
          <EditActions pending={pending} saveDisabled={locked || !hasInfoChanges(values, opened)} onCancel={onCancel} />
        </fieldset>
      </form>
    </FormProvider>
  )
}
