import { Lock } from "lucide-react"
import type { ReactNode, Ref } from "react"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { Badge } from "@/components/ui/badge"
import type { DishChoice } from "@/features/merchant-flash-sale/dishChoices"
import { formatMoney } from "@/lib/format"
import { dishImageUrl } from "@/lib/imageUrls"
import { cn } from "@/lib/utils"

export interface DishPickerProps {
  choices: DishChoice[]
  /** Món đang chọn. */
  selectedId: number | undefined
  error?: string
  /** Nút chọn đầu tiên, để đưa con trỏ tới khi chưa chọn món. */
  firstRef?: Ref<HTMLInputElement>
  onSelect: (dishId: number) => void
}

const ROW = "flex items-center gap-4 rounded-control border px-4 py-3"

/** Danh sách món để chọn một. Dài thì cuộn trong thẻ để cột bên phải luôn nhìn thấy. */
export function DishPicker({ choices, selectedId, error, firstRef, onSelect }: DishPickerProps) {
  return (
    <fieldset
      aria-describedby={error ? "dang-ky-mon-error" : undefined}
      className="flex min-w-0 flex-col gap-4 rounded-card border border-border bg-surface p-6"
    >
      <legend className="float-left w-full text-xl leading-7 font-semibold">Chọn món</legend>
      {error ? (
        <p id="dang-ky-mon-error" role="alert" className="text-sm leading-5 text-destructive">
          {error}
        </p>
      ) : null}
      {/* Đệm và lề âm bằng nhau: vòng focus của món ở mép không bị khung cuộn cắt. */}
      <ul className="-m-1 flex max-h-[28rem] flex-col gap-3 overflow-y-auto p-1">
        {choices.map(({ dish, lock }, index) => (
          <li key={dish.id}>
            {lock ? (
              <div className={cn(ROW, "border-border bg-background text-foreground-muted")}>
                <Lock className="size-4 shrink-0" aria-hidden="true" />
                <DishLine name={dish.name} price={dish.price} image={<DishImage id={dish.id} name={dish.name} className="opacity-60" />}>
                  <Badge tone={lock === "Đã bị từ chối" ? "danger" : "neutral"}>{lock}</Badge>
                </DishLine>
              </div>
            ) : (
              <label
                className={cn(
                  ROW,
                  "cursor-pointer transition-colors",
                  dish.id === selectedId ? "border-action bg-action-tint" : "border-border bg-surface hover:bg-background"
                )}
              >
                <input
                  type="radio"
                  name="dishId"
                  value={dish.id}
                  checked={dish.id === selectedId}
                  onChange={() => onSelect(dish.id)}
                  ref={index === 0 ? firstRef : undefined}
                  className="size-4 shrink-0 accent-action"
                />
                <DishLine name={dish.name} price={dish.price} image={<DishImage id={dish.id} name={dish.name} />}>
                  {dish.available ? null : <Badge>Hết món</Badge>}
                </DishLine>
              </label>
            )}
          </li>
        ))}
      </ul>
    </fieldset>
  )
}

function DishImage({ id, name, className }: { id: number; name: string; className?: string }) {
  return <ImageWithFallback src={dishImageUrl(id)} alt={name} className={cn("size-14 shrink-0 rounded-control", className)} />
}

function DishLine({ name, price, image, children }: { name: string; price: number; image: ReactNode; children: ReactNode }) {
  return (
    <>
      {image}
      <span className="flex min-w-0 flex-1 items-center gap-3">
        <span className="line-clamp-2 min-w-0 text-base leading-6 font-medium break-words">{name}</span>
        {children}
      </span>
      <span className="shrink-0 text-base leading-6 font-semibold tabular-nums">{formatMoney(price)}</span>
    </>
  )
}
