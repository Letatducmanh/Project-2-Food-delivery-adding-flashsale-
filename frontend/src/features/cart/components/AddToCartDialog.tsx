import { useId, useState } from "react"
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Label } from "@/components/ui/label"
import { Textarea } from "@/components/ui/textarea"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { PriceTag } from "@/components/PriceTag"
import { QuantityStepper } from "@/components/QuantityStepper"
import type { AddToCartBody } from "@/features/cart/api/types"
import { NOTE_MAX, noteLength } from "@/features/cart/noteLength"
import type { MenuDish } from "@/features/restaurants/api/types"
import { dishImageUrl } from "@/lib/imageUrls"
import { cn } from "@/lib/utils"

export interface AddToCartDialogProps {
  /** Món đang thêm; `null` → hộp thoại đóng. */
  dish: MenuDish | null
  onOpenChange: (open: boolean) => void
  /** Gửi thân C2; trang lo kết quả (đóng khi thành công, mở hộp thoại đổi quán khi xung đột). */
  onSubmit: (body: AddToCartBody) => void
  pending: boolean
  /** Câu lỗi đã dịch bằng `commerceErrorMessage(…, "addToCart")`; hiện trong hộp thoại, không đóng. */
  error: string | null
  /** Lỗi món hết hoặc quán nghỉ: khóa nút "Thêm vào giỏ" tới khi đóng và mở lại hộp thoại. */
  blocked?: boolean
}

/**
 * Hộp thoại "Thêm vào giỏ" (ảnh 04; FR-010, FR-020, FR-022). Nút chính KHÔNG kèm số tiền:
 * giao diện không tính "đơn giá × số lượng", tổng đúng lấy từ giỏ server trả.
 */
export function AddToCartDialog({ dish, onOpenChange, onSubmit, pending, error, blocked = false }: AddToCartDialogProps) {
  return (
    <Dialog open={dish !== null} onOpenChange={(next) => (pending ? undefined : onOpenChange(next))}>
      <DialogContent className="max-w-lg" showCloseButton={!pending}>
        {/* Dựng lại mỗi lần mở: số lượng về 1, ghi chú trống. */}
        {dish ? <AddToCartBodyView key={dish.id} dish={dish} onSubmit={onSubmit} pending={pending} error={error} blocked={blocked} onCancel={() => onOpenChange(false)} /> : null}
      </DialogContent>
    </Dialog>
  )
}

function AddToCartBodyView({
  dish,
  onSubmit,
  onCancel,
  pending,
  error,
  blocked,
}: {
  dish: MenuDish
  onSubmit: (body: AddToCartBody) => void
  onCancel: () => void
  pending: boolean
  error: string | null
  blocked: boolean
}) {
  const [quantity, setQuantity] = useState(1)
  const [note, setNote] = useState("")
  const noteId = useId()
  const length = noteLength(note)
  const tooLong = length > NOTE_MAX

  function submit() {
    if (tooLong || pending || blocked) return
    const trimmed = note.trim()
    onSubmit(trimmed ? { dishId: dish.id, quantity, note: trimmed } : { dishId: dish.id, quantity })
  }

  return (
    <form
      className="flex flex-col gap-4"
      onSubmit={(event) => {
        event.preventDefault()
        submit()
      }}
    >
      <DialogHeader className="pr-10">
        <DialogTitle>Thêm vào giỏ</DialogTitle>
        <DialogDescription className="sr-only">Chọn số lượng và ghi chú cho món {dish.name}</DialogDescription>
      </DialogHeader>

      <div className="flex gap-4">
        <ImageWithFallback src={dishImageUrl(dish.id)} alt={dish.name} className="size-22 shrink-0 rounded-control bg-muted" />
        <div className="flex min-w-0 flex-col gap-1">
          <p className="text-lg leading-6 font-semibold break-words">{dish.name}</p>
          {dish.description ? (
            <p className="text-sm leading-5 text-foreground-muted">{dish.description}</p>
          ) : null}
          <PriceTag amount={dish.price} className="mt-1" />
        </div>
      </div>

      <div className="flex flex-col gap-2">
        <Label htmlFor={noteId}>Ghi chú cho quán (không bắt buộc)</Label>
        <Textarea
          id={noteId}
          value={note}
          disabled={pending}
          onChange={(event) => setNote(event.target.value)}
          placeholder="Ví dụ: ít cay, không hành"
          aria-invalid={tooLong || undefined}
          aria-describedby={`${noteId}-dem`}
          className="min-h-20"
        />
        <p
          id={`${noteId}-dem`}
          className={cn("self-end text-xs leading-4 tabular-nums", tooLong ? "text-destructive" : "text-foreground-muted")}
        >
          {length}/{NOTE_MAX}
          {tooLong ? " · Ghi chú tối đa 200 ký tự" : ""}
        </p>
      </div>

      <div className="flex items-center justify-between gap-3">
        <span className="text-sm leading-5 font-medium">Số lượng</span>
        <QuantityStepper value={quantity} onChange={setQuantity} disabled={pending} />
      </div>

      {error ? (
        <Alert variant="destructive">
          <AlertDescription>{error}</AlertDescription>
        </Alert>
      ) : null}

      <DialogFooter>
        <Button type="button" variant="outline" disabled={pending} onClick={onCancel}>
          Hủy
        </Button>
        <Button type="submit" loading={pending} disabled={tooLong || blocked}>
          Thêm vào giỏ
        </Button>
      </DialogFooter>
    </form>
  )
}
