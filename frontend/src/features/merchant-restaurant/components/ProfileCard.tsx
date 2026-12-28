import { useEffect, useId, useRef, type ReactNode } from "react"
import { Button } from "@/components/ui/button"

export interface ProfileCardProps {
  title: string
  /** Có thì hiện nút "Sửa" (ẩn khi đang sửa). */
  edit?: { open: boolean; disabled: boolean; onOpen: () => void }
  children: ReactNode
}

/** Một khối của trang hồ sơ. Đóng biểu mẫu sửa thì con trỏ về lại nút "Sửa". */
export function ProfileCard({ title, edit, children }: ProfileCardProps) {
  const titleId = useId()
  const button = useRef<HTMLButtonElement>(null)
  const open = edit?.open ?? false
  const wasOpen = useRef(open)
  useEffect(() => {
    if (wasOpen.current && !open) button.current?.focus()
    wasOpen.current = open
  }, [open])
  return (
    <section aria-labelledby={titleId} className="flex min-w-0 flex-col gap-4 rounded-card border border-border bg-surface p-6">
      <div className="flex min-h-9 items-center justify-between gap-4">
        <h2 id={titleId} className="text-xl leading-7 font-semibold">
          {title}
        </h2>
        {edit && !open ? (
          <Button ref={button} variant="outline" size="sm" disabled={edit.disabled} onClick={edit.onOpen}>
            Sửa
          </Button>
        ) : null}
      </div>
      {children}
    </section>
  )
}

export interface EditActionsProps {
  pending: boolean
  /** Không có thay đổi, hoặc trang đang có thao tác ghi khác. */
  saveDisabled: boolean
  onCancel: () => void
}

export function EditActions({ pending, saveDisabled, onCancel }: EditActionsProps) {
  return (
    <div className="flex justify-end gap-3">
      <Button type="button" variant="outline" onClick={onCancel}>
        Hủy
      </Button>
      <Button type="submit" loading={pending} disabled={saveDisabled}>
        Lưu
      </Button>
    </div>
  )
}
