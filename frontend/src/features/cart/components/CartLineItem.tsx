import { useId, useState } from "react"
import { Trash2 } from "lucide-react"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { QuantityStepper } from "@/components/QuantityStepper"
import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Textarea } from "@/components/ui/textarea"
import type { CartLine } from "@/features/cart/api/types"
import { useRemoveCartLine } from "@/features/cart/hooks/useRemoveCartLine"
import { useUpdateCartLine } from "@/features/cart/hooks/useUpdateCartLine"
import { NOTE_MAX, noteLength } from "@/features/cart/noteLength"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"
import { formatMoney } from "@/lib/format"
import { gatewayUrl } from "@/lib/imageUrls"
import { cn } from "@/lib/utils"

export interface CartLineItemProps {
  line: CartLine
  /** Khung giỏ bên phải trang quán: không ảnh, không nút xóa, chữ nhỏ hơn. */
  compact?: boolean
}

const UNKNOWN_DISH = "Món không còn bán"

/**
 * Một dòng giỏ (D118; FR-010, FR-025, FR-026). Mỗi bấm số lượng gửi một `PATCH {quantity}`; dòng khóa khi chờ;
 * số hiển thị là số server trả (không lạc quan). Ghi chú sửa tại dòng. Tiền (`unitPrice`, `lineTotal`) lấy từ server.
 */
export function CartLineItem({ line, compact = false }: CartLineItemProps) {
  const update = useUpdateCartLine()
  const remove = useRemoveCartLine()
  const [editing, setEditing] = useState(false)
  const [draft, setDraft] = useState("")
  const noteId = useId()
  const busy = update.isPending || remove.isPending
  const name = line.name ?? UNKNOWN_DISH
  const failed = remove.error ?? update.error
  const errorText = failed ? commerceErrorMessage(normalizeAxiosError(failed), "editCart") : null
  const draftTooLong = noteLength(draft) > NOTE_MAX

  function changeQuantity(quantity: number) {
    remove.reset()
    update.mutate({ lineId: line.lineId, body: { quantity } })
  }

  function openEditor() {
    update.reset()
    setDraft(line.note ?? "")
    setEditing(true)
  }

  function saveNote() {
    if (draftTooLong) return
    remove.reset()
    // `""` bỏ ghi chú (cart-api.md mục 4).
    update.mutate({ lineId: line.lineId, body: { note: draft.trim() } }, { onSuccess: () => setEditing(false) })
  }

  return (
    <div className={cn("flex flex-col gap-2", busy && "opacity-70")} aria-busy={busy || undefined}>
      <div className={cn("flex gap-3", compact ? "items-start" : "items-center")}>
        {compact ? null : (
          <ImageWithFallback
            src={gatewayUrl(line.imageUrl)}
            alt={name}
            className={cn("size-18 shrink-0 rounded-control bg-muted", !line.available && "grayscale")}
          />
        )}

        <div className="flex min-w-0 flex-1 flex-col gap-0.5">
          <p className={cn("font-semibold break-words", compact ? "text-sm leading-5" : "text-base leading-6")}>{name}</p>
          {line.available && line.unitPrice !== null ? (
            <p className="text-sm leading-5 text-foreground-muted tabular-nums">{formatMoney(line.unitPrice)} / phần</p>
          ) : (
            <Badge tone="neutral">Hết món</Badge>
          )}
          {editing ? null : (
            <div className="flex min-w-0 flex-wrap items-baseline gap-x-2 text-sm leading-5">
              {line.note ? <span className="min-w-0 break-words text-foreground-muted">Ghi chú: {line.note}</span> : null}
              <button
                type="button"
                disabled={busy}
                onClick={openEditor}
                className="rounded-control font-medium text-action hover:text-action-hover hover:underline focus-visible:outline-2 focus-visible:outline-ring disabled:text-placeholder"
              >
                {line.note ? "Sửa" : "Thêm ghi chú"}
                {line.note ? <span className="sr-only"> ghi chú món {name}</span> : <span className="sr-only"> cho món {name}</span>}
              </button>
            </div>
          )}
        </div>

        {compact ? null : (
          <div className="flex shrink-0 items-center gap-4">
            {line.available ? (
              <QuantityStepper value={line.quantity} onChange={changeQuantity} disabled={busy} />
            ) : (
              // Cùng bề ngang với bộ tăng giảm để cột tiền thẳng hàng; món hết không đổi số lượng được.
              <span className="w-28 text-center text-base leading-6 text-foreground-muted tabular-nums">× {line.quantity}</span>
            )}
            <span className="w-24 text-right text-base leading-6 font-semibold tabular-nums">
              {line.lineTotal !== null ? formatMoney(line.lineTotal) : ""}
            </span>
            <Button
              variant="ghost"
              size="icon"
              disabled={busy}
              onClick={() => {
                update.reset()
                remove.mutate(line.lineId)
              }}
              aria-label={`Xóa ${name} khỏi giỏ`}
              className="text-foreground-muted hover:text-destructive"
            >
              <Trash2 aria-hidden="true" />
            </Button>
          </div>
        )}
      </div>

      {compact && !editing ? (
        <div className="flex items-center justify-between gap-2">
          {line.available ? (
            <QuantityStepper value={line.quantity} onChange={changeQuantity} disabled={busy} size="sm" />
          ) : (
            <span className="text-sm leading-5 text-foreground-muted tabular-nums">× {line.quantity}</span>
          )}
          <span className="text-sm leading-5 font-semibold tabular-nums">
            {line.lineTotal !== null ? formatMoney(line.lineTotal) : ""}
          </span>
        </div>
      ) : null}

      {editing ? (
        <div className="flex flex-col gap-2">
          <label htmlFor={noteId} className="sr-only">
            Ghi chú cho món {name}
          </label>
          <Textarea
            id={noteId}
            value={draft}
            autoFocus
            disabled={busy}
            onChange={(event) => setDraft(event.target.value)}
            placeholder="Ví dụ: ít cay, không hành"
            aria-invalid={draftTooLong || undefined}
            className="min-h-16 text-sm leading-5"
          />
          <div className="flex items-center justify-between gap-2">
            <span className={cn("text-xs leading-4 tabular-nums", draftTooLong ? "text-destructive" : "text-foreground-muted")}>
              {noteLength(draft)}/{NOTE_MAX}
            </span>
            <div className="flex gap-2">
              <Button
                type="button"
                variant="outline"
                size="sm"
                disabled={busy}
                onClick={() => {
                  update.reset()
                  setEditing(false)
                }}
              >
                Hủy
              </Button>
              <Button type="button" size="sm" loading={update.isPending} disabled={draftTooLong} onClick={saveNote}>
                Lưu
              </Button>
            </div>
          </div>
        </div>
      ) : null}

      {errorText ? (
        <p role="alert" className="text-sm leading-5 text-destructive">
          {errorText}
        </p>
      ) : null}
    </div>
  )
}
