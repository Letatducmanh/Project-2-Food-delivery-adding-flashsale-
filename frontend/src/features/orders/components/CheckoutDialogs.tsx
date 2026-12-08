import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from "@/components/ui/alert-dialog"
import type { RemovedLine } from "@/features/orders/api/types"
import { formatMoney } from "@/lib/format"

export interface PriceChangedDialogProps {
  open: boolean
  /** Tổng đã gửi (`expectedTotal`) và tổng mới của server (`details.cart.total`); không tự tính. */
  previousTotal: number
  newTotal: number | null
  onClose: () => void
}

/** `409 PRICE_CHANGED` (D119; FR-029; US2 kịch bản 20). */
export function PriceChangedDialog({ open, previousTotal, newTotal, onClose }: PriceChangedDialogProps) {
  return (
    <AlertDialog open={open} onOpenChange={(next) => (next ? undefined : onClose())}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Giá đã thay đổi</AlertDialogTitle>
          <AlertDialogDescription>
            {newTotal !== null
              ? `Giá món hoặc phí giao vừa thay đổi. Tổng mới là ${formatMoney(newTotal)} (trước đó ${formatMoney(previousTotal)}). Kiểm tra lại rồi bấm Đặt hàng.`
              : "Giá món hoặc phí giao vừa thay đổi. Kiểm tra lại rồi bấm Đặt hàng."}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogAction onClick={onClose}>Xem lại</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}

export interface RemovedLinesDialogProps {
  open: boolean
  removedLines: RemovedLine[]
  onClose: () => void
}

/** `409 DISH_UNAVAILABLE` khi đặt hàng: các món server đã bỏ khỏi giỏ (D119; FR-029; US2 kịch bản 21). */
export function RemovedLinesDialog({ open, removedLines, onClose }: RemovedLinesDialogProps) {
  return (
    <AlertDialog open={open} onOpenChange={(next) => (next ? undefined : onClose())}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>Có món không còn bán</AlertDialogTitle>
          <AlertDialogDescription>Các món này đã được bỏ khỏi giỏ.</AlertDialogDescription>
        </AlertDialogHeader>
        <ul className="flex flex-col gap-2 rounded-control bg-muted px-4 py-3 text-sm leading-5">
          {removedLines.map((line) => (
            <li key={line.lineId} className="flex flex-col">
              <span className="font-medium">{line.name ?? "Món không còn bán"}</span>
              {line.note ? <span className="text-foreground-muted">Ghi chú: {line.note}</span> : null}
            </li>
          ))}
        </ul>
        <AlertDialogFooter>
          <AlertDialogAction onClick={onClose}>Đã hiểu</AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  )
}
