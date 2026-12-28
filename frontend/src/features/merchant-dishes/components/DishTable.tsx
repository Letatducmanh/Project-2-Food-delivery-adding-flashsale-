import { Pencil, Trash2 } from "lucide-react"
import { useRef, useState } from "react"
import { Link } from "react-router"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { Switch } from "@/components/ui/switch"
import { setDishAvailability } from "@/features/merchant-dishes/api/merchantDishesApi"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import type { DishNotice } from "@/features/merchant-dishes/components/DishNoticeAlert"
import { MerchantDishImage } from "@/features/merchant-dishes/components/MerchantDishImage"
import { dishEffect, type DishAction } from "@/features/merchant-dishes/dishRules"
import { useDishWriter } from "@/features/merchant-dishes/hooks/useDishWriter"
import { editDishPath } from "@/features/merchant-dishes/merchantDishesParams"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"
import { formatMoney } from "@/lib/format"

const COLUMNS = [
  { title: "Món", width: "w-[27.5%]" },
  { title: "Danh mục", width: "w-[19.5%]" },
  { title: "Giá", width: "w-[13.5%]" },
  { title: "Trạng thái duyệt", width: "w-[15%]" },
  { title: "Còn món", width: "w-[12.5%]" },
] as const

const HEAD = "px-3 py-3 text-sm leading-5 font-medium text-foreground-muted first:pl-6 last:pr-6"
const CELL = "px-3 py-3 align-middle first:pl-6 last:pr-6"
const SMALL = "text-sm leading-5 text-foreground-muted"

export type DishDialogKind = "price" | "category" | "delete"

export interface DishTableProps {
  dishes: MerchantDish[]
  /** Trang đang đứng, để trang sửa quay về đúng chỗ. */
  page: number
  /** Đang giữ tạm trang trước trong lúc tải trang mới. */
  busy: boolean
  /** `opener`: nút vừa bấm, nhận lại con trỏ khi hộp thoại đóng. */
  onOpen: (kind: DishDialogKind, dish: MerchantDish, opener: HTMLElement) => void
  onNotice: (notice: DishNotice | null) => void
}

/** Bảng món. Thao tác mà trạng thái duyệt không cho thì nút vẫn hiện nhưng khóa; xóa được ở mọi trạng thái. */
export function DishTable({ dishes, page, busy, onOpen, onNotice }: DishTableProps) {
  return (
    <div className="overflow-hidden rounded-card border border-border bg-surface">
      <table className="w-full table-fixed text-left" aria-busy={busy || undefined}>
        <thead className="bg-background">
          <tr>
            {COLUMNS.map(({ title, width }) => (
              <th key={title} scope="col" className={`${width} ${HEAD}`}>
                {title}
              </th>
            ))}
            <th scope="col" className={HEAD}>
              <span className="sr-only">Thao tác</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {dishes.map((dish) => (
            <DishRow key={dish.id} dish={dish} page={page} onOpen={onOpen} onNotice={onNotice} />
          ))}
        </tbody>
      </table>
    </div>
  )
}

function DishRow({ dish, page, onOpen, onNotice }: { dish: MerchantDish } & Pick<DishTableProps, "page" | "onOpen" | "onNotice">) {
  const { name, approvalStatus, reviewNote, available } = dish
  const writer = useDishWriter()
  /** Đang đổi còn/hết: khóa mọi thao tác của riêng món này, công tắc giữ giá trị máy chủ báo lần cuối. */
  const [sending, setSending] = useState(false)
  const busy = useRef(false)
  const locked = (action: DishAction) => sending || dishEffect(action, approvalStatus) === "locked"

  async function setAvailable(next: boolean) {
    if (busy.current) return
    busy.current = true
    setSending(true)
    onNotice(null)
    try {
      await writer.save(() => setDishAvailability(dish.id, next))
    } catch (raw) {
      onNotice({ tone: "error", dishName: name, text: commerceErrorMessage(normalizeAxiosError(raw), "merchantDish") })
    }
    busy.current = false
    setSending(false)
  }

  return (
    <tr className="border-t border-border">
      <td className={CELL}>
        <div className="flex items-center gap-3">
          <MerchantDishImage dish={dish} className="size-14 shrink-0 rounded-control" />
          <span className="line-clamp-2 min-w-0 text-base leading-6 font-medium break-words">{name}</span>
        </div>
      </td>
      <td className={CELL}>
        <div className="flex items-center gap-1">
          {dish.categoryName === null ? (
            <span className="text-base leading-6 text-foreground-muted">Chưa có danh mục</span>
          ) : (
            <span className="line-clamp-2 min-w-0 text-base leading-6 break-words">{dish.categoryName}</span>
          )}
          <EditButton label={`Đổi danh mục ${name}`} disabled={locked("category")} onClick={(opener) => onOpen("category", dish, opener)} />
        </div>
      </td>
      <td className={CELL}>
        <div className="flex items-center gap-1">
          <span className="text-base leading-6 tabular-nums">{formatMoney(dish.price)}</span>
          <EditButton label={`Đổi giá ${name}`} disabled={locked("price")} onClick={(opener) => onOpen("price", dish, opener)} />
        </div>
      </td>
      <td className={CELL}>
        <div className="flex flex-col items-start gap-1">
          <StatusBadge domain="approval" value={approvalStatus} />
          {(approvalStatus === "REJECTED" || approvalStatus === "REMOVED") && reviewNote ? (
            <p className={`${SMALL} max-w-full break-words`}>Lý do: {reviewNote}</p>
          ) : null}
        </div>
      </td>
      <td className={CELL}>
        <div className="flex items-center gap-2">
          <Switch
            checked={available}
            disabled={locked("availability")}
            aria-label={`Còn món: ${name}`}
            aria-busy={sending || undefined}
            onCheckedChange={(next) => void setAvailable(next)}
          />
          {available ? null : <span className={`${SMALL} whitespace-nowrap`}>Hết món</span>}
        </div>
      </td>
      <td className={CELL}>
        <div className="flex items-center justify-end gap-1">
          {locked("edit") ? (
            <Button variant="outline" size="sm" disabled>
              Sửa <span className="sr-only">{name}</span>
            </Button>
          ) : (
            <Button asChild variant="outline" size="sm">
              <Link to={editDishPath(dish.id, page)}>
                Sửa <span className="sr-only">{name}</span>
              </Link>
            </Button>
          )}
          <Button
            variant="ghost"
            size="icon"
            className="size-9 text-foreground-muted"
            aria-label={`Xóa ${name}`}
            disabled={sending}
            onClick={(event) => onOpen("delete", dish, event.currentTarget)}
          >
            <Trash2 aria-hidden="true" />
          </Button>
        </div>
      </td>
    </tr>
  )
}

function EditButton({ label, disabled, onClick }: { label: string; disabled: boolean; onClick: (opener: HTMLElement) => void }) {
  return (
    <Button
      variant="ghost"
      size="icon"
      className="size-9 text-foreground-muted"
      aria-label={label}
      disabled={disabled}
      onClick={(event) => onClick(event.currentTarget)}
    >
      <Pencil className="size-4" aria-hidden="true" />
    </Button>
  )
}
