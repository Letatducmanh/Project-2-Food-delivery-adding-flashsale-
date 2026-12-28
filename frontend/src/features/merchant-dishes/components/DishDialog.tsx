import type { ReactNode } from "react"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"

/** Phần chung mà trang danh sách truyền cho mọi hộp thoại của một món. */
export interface DishDialogControl {
  open: boolean
  /** `problem`: câu báo ở đầu trang. */
  onClose: (problem?: string) => void
  onCloseAutoFocus: (event: Event) => void
}

export interface DishDialogProps extends DishDialogControl {
  title: string
  description: string
  pending: boolean
  saveDisabled: boolean
  error?: string
  onSave: () => void
  children: ReactNode
}

/** Hộp thoại nhỏ một ô kèm "Hủy" và "Lưu" (đổi giá, đổi danh mục). Đang gửi thì không đóng được. */
export function DishDialog({ open, onClose, onCloseAutoFocus, title, description, pending, saveDisabled, error, onSave, children }: DishDialogProps) {
  return (
    <Dialog open={open} onOpenChange={(next) => (next || pending ? undefined : onClose())}>
      <DialogContent showCloseButton={false} onCloseAutoFocus={onCloseAutoFocus}>
        <form
          noValidate
          className="flex min-w-0 flex-col gap-4"
          onSubmit={(event) => {
            event.preventDefault()
            onSave()
          }}
        >
          <DialogHeader>
            <DialogTitle>{title}</DialogTitle>
            <DialogDescription className="text-sm leading-5 break-words">{description}</DialogDescription>
          </DialogHeader>
          {children}
          {error ? (
            <Alert variant="destructive">
              <AlertDescription>{error}</AlertDescription>
            </Alert>
          ) : null}
          <DialogFooter>
            <Button variant="outline" type="button" disabled={pending} onClick={() => onClose()}>
              Hủy
            </Button>
            <Button type="submit" loading={pending} disabled={saveDisabled}>
              Lưu
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
