import type { ReactNode } from "react"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { PriceTag } from "@/components/PriceTag"
import { Badge } from "@/components/ui/badge"
import { cn } from "@/lib/utils"

export interface DishCardProps {
  name: string
  description?: string
  price: number
  /** Giá gốc khi món đang giảm giá. */
  originalPrice?: number
  imageUrl?: string
  /** Hết món: khóa tương tác, ảnh chuyển xám, nhãn "Hết món" thay giá. Chữ giữ màu thường (không làm mờ cả thẻ). */
  soldOut?: boolean
  /** Chỗ cho nút hành động của tính năng sau (ví dụ "+"); bị khóa khi hết món. */
  action?: ReactNode
  className?: string
}

/**
 * Hàng món: ảnh vuông 88px bên phải, tên text-lg 600 tối đa 2 dòng, mô tả text-sm xám tối đa 2 dòng, giá.
 * Đệm trong 12px; khoảng giữa các thẻ 8px do danh sách quyết định.
 */
export function DishCard({
  name,
  description,
  price,
  originalPrice,
  imageUrl,
  soldOut = false,
  action,
  className,
}: DishCardProps) {
  return (
    <article
      aria-disabled={soldOut || undefined}
      className={cn(
        "flex min-h-24 gap-3 rounded-card border border-border bg-surface p-3",
        soldOut && "pointer-events-none",
        className
      )}
    >
      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <h3 className="line-clamp-2 text-lg leading-6 font-semibold text-foreground">{name}</h3>
        {description ? (
          <p className="line-clamp-2 text-sm leading-5 text-foreground-muted">{description}</p>
        ) : null}
        <div className="mt-auto flex items-center justify-between gap-2 pt-1">
          {soldOut ? <Badge tone="neutral">Hết món</Badge> : <PriceTag amount={price} originalAmount={originalPrice} />}
          {soldOut ? null : action}
        </div>
      </div>
      <ImageWithFallback
        src={imageUrl}
        alt={name}
        className={cn("size-22 shrink-0 rounded-control", soldOut && "grayscale")}
      />
    </article>
  )
}
