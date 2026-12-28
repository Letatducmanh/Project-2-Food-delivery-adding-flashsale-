import { useRef, useState } from "react"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import type { DishDialogControl } from "@/features/merchant-dishes/components/DishDialog"
import { useDishWriter } from "@/features/merchant-dishes/hooks/useDishWriter"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

export function DeleteDishDialog({ initial, open, onClose, onCloseAutoFocus }: DishDialogControl & { initial: MerchantDish }) {
  const writer = useDishWriter()
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | undefined>(undefined)
  const busy = useRef(false)

  async function remove() {
    if (busy.current) return
    busy.current = true
    setPending(true)
    setError(undefined)
    try {
      await writer.remove(initial.id)
      onClose()
    } catch (raw) {
      setError(commerceErrorMessage(normalizeAxiosError(raw), "merchantDish"))
      busy.current = false
    }
    setPending(false)
  }

  return (
    <ConfirmDialog
      open={open}
      onOpenChange={(next) => (next ? undefined : onClose())}
      title={`Xóa ${initial.name}?`}
      description="Khách không còn thấy món này. Xóa rồi không khôi phục được."
      confirmLabel="Xóa món"
      destructive
      pending={pending}
      error={error}
      onConfirm={() => void remove()}
      onCloseAutoFocus={onCloseAutoFocus}
    />
  )
}
