import { Link } from "react-router"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { PriceTag } from "@/components/PriceTag"
import { StatusBadge } from "@/components/StatusBadge"
import { Badge } from "@/components/ui/badge"
import type { DishHit } from "@/features/restaurants/api/types"
import { formatMoney } from "@/lib/format"
import { dishImageUrl } from "@/lib/imageUrls"
import { cn } from "@/lib/utils"

/**
 * Một món tìm thấy ở tab "Món" (FR-016; US1 kịch bản 8): ảnh, tên (tối đa 2 dòng), giá, quán và phí giao.
 * Cả hàng dẫn tới trang quán; không có nút thêm giỏ ở đây.
 */
export function DishHitRow({ dish }: { dish: DishHit }) {
  const { restaurant } = dish
  return (
    <Link
      to={`/quan/${restaurant.id}`}
      className="group flex items-center gap-4 rounded-card border border-border bg-surface p-3 transition-colors hover:border-input focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring"
    >
      <ImageWithFallback
        src={dishImageUrl(dish.id)}
        alt={dish.name}
        // Nền muted giữ chỗ lúc ảnh đang tải (tải lười), tránh ô trắng trông như mất ảnh.
        className={cn("size-18 shrink-0 rounded-control bg-muted", !dish.available && "grayscale")}
      />
      <div className="flex min-w-0 flex-1 flex-col gap-1">
        <h3 className="line-clamp-2 text-base leading-6 font-semibold text-foreground">{dish.name}</h3>
        <p className="flex min-w-0 flex-wrap items-center gap-x-2 gap-y-1 text-sm leading-5 text-foreground-muted">
          <span className="truncate font-medium text-foreground">{restaurant.name}</span>
          {restaurant.operatingStatus === "PAUSED" ? (
            <StatusBadge domain="operating" value={restaurant.operatingStatus} />
          ) : null}
          {/* Dấu "·" ngăn tên quán với phí giao: thiếu nó hai cụm đọc dính thành một (ảnh duyệt T035). */}
          <span aria-hidden="true">·</span>
          <span className="tabular-nums">
            {restaurant.deliveryFee === 0 ? "Miễn phí giao" : `Phí giao ${formatMoney(restaurant.deliveryFee)}`}
          </span>
        </p>
      </div>
      <div className="flex shrink-0 flex-col items-end gap-1">
        <PriceTag amount={dish.price} />
        {dish.available ? null : <Badge tone="neutral">Hết món</Badge>}
      </div>
    </Link>
  )
}
