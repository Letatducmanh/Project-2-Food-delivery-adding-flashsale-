import { Link } from "react-router"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { PriceTag } from "@/components/PriceTag"
import { Button } from "@/components/ui/button"
import type { FlashSaleItem } from "@/features/flash-sale/api/types"
import { StockText } from "@/features/flash-sale/components/StockText"
import { isSoldOut } from "@/features/flash-sale/sessionView"
import { gatewayUrl } from "@/lib/imageUrls"
import { cn } from "@/lib/utils"

/** Món hết suất: mờ ảnh và chữ mô tả; nhãn "Hết suất" nằm ngoài phần mờ để vẫn đọc rõ. */
const DIMMED = "opacity-50"

/** Thẻ món của phiên đang mở (`/flash-sale`). `locked`: phiên đã hết giờ nhưng máy chủ chưa đóng. */
export function ActiveItemCard({ item, locked }: { item: FlashSaleItem; locked: boolean }) {
  const soldOut = isSoldOut(item)
  return (
    <article className="flex h-full flex-col overflow-hidden rounded-card border border-border bg-surface">
      <ImageWithFallback
        src={gatewayUrl(item.imageUrl)}
        alt={item.dishName}
        className={cn("aspect-3/2 w-full", soldOut && DIMMED)}
      />
      <div className="flex flex-1 flex-col p-4">
        <div className={cn("flex flex-col gap-0.5", soldOut && DIMMED)}>
          {/* Luôn chừa chỗ tên món hai dòng (48px) và tên quán (20px) để hàng giá và nút của các thẻ thẳng nhau. */}
          <div className="flex min-h-17 flex-col">
            <h3 className="line-clamp-2 text-base leading-6 font-semibold">{item.dishName}</h3>
            <p className="truncate text-sm leading-5 text-foreground-muted">{item.restaurantName}</p>
          </div>
          <PriceTag
            amount={item.salePrice}
            originalAmount={item.originalPrice}
            discountPercent={item.discountPercent}
            className="mt-2"
          />
        </div>
        <p className="mt-1 flex items-center gap-1.5 text-sm leading-5 text-foreground-muted">
          {item.remaining !== undefined ? <StockText remaining={item.remaining} /> : null}
          {soldOut ? null : (
            <>
              <span aria-hidden="true">·</span>
              <span className="tabular-nums">{`Tối đa ${item.maxPerCustomer} suất`}</span>
            </>
          )}
        </p>
        <div className="mt-4">
          {soldOut ? (
            <Button disabled className="w-full bg-muted text-foreground-muted disabled:opacity-100">
              <span>
                Hết suất<span className="sr-only"> {item.dishName}</span>
              </span>
            </Button>
          ) : locked ? (
            <Button disabled className="w-full">
              <span>
                Mua ngay<span className="sr-only"> {item.dishName}</span>
              </span>
            </Button>
          ) : (
            <Button asChild className="w-full">
              <Link to={`/flash-sale/mua/${item.itemId}`}>
                <span>
                  Mua ngay<span className="sr-only"> {item.dishName}</span>
                </span>
              </Link>
            </Button>
          )}
        </div>
      </div>
    </article>
  )
}

/** Thẻ món của phiên sắp mở: ngang, không nút mua, không số suất. */
export function UpcomingItemCard({ item }: { item: FlashSaleItem }) {
  return (
    <article className="flex h-full items-center gap-3 rounded-card border border-border bg-surface p-3">
      <ImageWithFallback
        src={gatewayUrl(item.imageUrl)}
        alt={item.dishName}
        className="size-18 shrink-0 rounded-control"
      />
      <div className="flex min-w-0 flex-col gap-0.5">
        <h3 className="line-clamp-2 text-base leading-6 font-semibold">{item.dishName}</h3>
        <p className="truncate text-sm leading-5 text-foreground-muted">{item.restaurantName}</p>
        <PriceTag
          size="sm"
          amount={item.salePrice}
          originalAmount={item.originalPrice}
          discountPercent={item.discountPercent}
        />
      </div>
    </article>
  )
}

/** Thẻ món ở dải trang chủ; `to` không có thì thẻ không bấm được. */
export function HomeItemCard({ item, to }: { item: FlashSaleItem; to?: string }) {
  const soldOut = isSoldOut(item)
  const card = (
    <article
      className={cn(
        "flex h-full flex-col overflow-hidden rounded-card border border-border bg-surface",
        to && "transition-colors group-hover:border-input"
      )}
    >
      <ImageWithFallback
        src={gatewayUrl(item.imageUrl)}
        alt={item.dishName}
        className={cn("aspect-3/2 w-full", soldOut && DIMMED)}
      />
      <div className="flex flex-1 flex-col gap-1 p-3">
        <h3 className={cn("line-clamp-2 text-base leading-6 font-semibold", soldOut && DIMMED)}>{item.dishName}</h3>
        <div className="mt-auto flex flex-col gap-1">
          <PriceTag
            amount={item.salePrice}
            originalAmount={item.originalPrice}
            discountPercent={item.discountPercent}
            className={cn(soldOut && DIMMED)}
          />
          {item.remaining !== undefined ? (
            <p className="text-sm leading-5">
              <StockText remaining={item.remaining} />
            </p>
          ) : null}
        </div>
      </div>
    </article>
  )
  if (!to) return card
  return (
    <Link
      to={to}
      className="group block h-full rounded-card focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
    >
      {card}
    </Link>
  )
}
