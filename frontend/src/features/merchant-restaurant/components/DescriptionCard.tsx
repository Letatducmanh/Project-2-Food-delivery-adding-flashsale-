import { zodResolver } from "@hookform/resolvers/zod"
import { useState } from "react"
import { useForm, useWatch } from "react-hook-form"
import { FieldFrame } from "@/components/FormField"
import { NoticeAlert } from "@/components/NoticeAlert"
import { Textarea } from "@/components/ui/textarea"
import type { EditableCardProps } from "@/features/merchant-restaurant/components/InfoCard"
import { EditActions, ProfileCard } from "@/features/merchant-restaurant/components/ProfileCard"
import { useFormOutcome } from "@/features/merchant-restaurant/hooks/useFormOutcome"
import {
  DESCRIPTION_MAX,
  descriptionLength,
  descriptionSchema,
  toDescription,
  type DescriptionValues,
} from "@/features/merchant-restaurant/profileForm"
import { cn } from "@/lib/utils"

export function DescriptionCard(props: EditableCardProps<string>) {
  const { restaurant, canEdit, editing, editDisabled, locked, onEdit } = props
  return (
    <ProfileCard title="Mô tả" edit={canEdit ? { open: editing, disabled: editDisabled || locked, onOpen: onEdit } : undefined}>
      {editing ? (
        <DescriptionForm {...props} />
      ) : restaurant.description ? (
        <p className="text-base leading-6 break-words whitespace-pre-line">{restaurant.description}</p>
      ) : (
        <p className="text-base leading-6 text-foreground-muted">Chưa có mô tả</p>
      )}
    </ProfileCard>
  )
}

const FIELDS = ["description"] as const

function DescriptionForm({ restaurant, locked, pending, onCancel, onSave }: EditableCardProps<string>) {
  /** Như `InfoForm`: chỉ đổi khi máy chủ báo lệch. */
  const [opened, setOpened] = useState(restaurant)
  const form = useForm<DescriptionValues>({
    resolver: zodResolver(descriptionSchema),
    mode: "onTouched",
    shouldFocusError: false,
    defaultValues: { description: opened.description ?? "" },
  })
  const text = useWatch({ control: form.control, name: "description" })
  const length = descriptionLength(text)
  const { notice, noticeRef, showError, clear, focusError } = useFormOutcome(form, FIELDS)

  async function save({ description }: DescriptionValues) {
    clear()
    const result = await onSave(opened, toDescription(description))
    if (!result || result.ok) return
    if (result.latest) setOpened(result.latest)
    showError(result.error)
  }

  return (
    <form onSubmit={(event) => void form.handleSubmit(save, focusError)(event)} noValidate>
      <fieldset disabled={pending} className="flex min-w-0 flex-col gap-4">
        {notice ? <NoticeAlert notice={notice} ref={noticeRef} /> : null}
        <FieldFrame id="quan-description" label="Mô tả quán" error={form.formState.errors.description?.message}>
          {(aria) => (
            <>
              <Textarea {...aria} rows={6} {...form.register("description")} />
              <p className={cn("self-end text-xs leading-4 tabular-nums", length > DESCRIPTION_MAX ? "text-destructive" : "text-foreground-muted")}>
                {length}/{DESCRIPTION_MAX}
              </p>
            </>
          )}
        </FieldFrame>
        <EditActions
          pending={pending}
          saveDisabled={locked || toDescription(text) === toDescription(opened.description ?? "")}
          onCancel={onCancel}
        />
      </fieldset>
    </form>
  )
}
