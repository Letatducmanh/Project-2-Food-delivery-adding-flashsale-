import { Star } from "lucide-react"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { StatusBadge } from "@/components/StatusBadge"
import { Badge } from "@/components/ui/badge"
import type { OperatingStatus } from "@/features/restaurants/api/types"
import { formatMoney, formatRating } from "@/lib/format"
import { cn } from "@/lib/utils"

export interface RestaurantCardProps {
  name: string
  /** 1–2 loại hình. */
  categories: string[]
  /** `null` khi quán chưa có đánh giá nào. */
  rating: { score: number; count: number } | null
  /** Phí giao (đồng); 0 hiện "Miễn phí giao". */
  deliveryFee: number
  /** Quán tạm ngưng nhận đơn: ảnh chuyển xám, nhãn "Quán đang nghỉ"; chữ giữ màu thường. */
  closed?: boolean
  imageUrl?: string
  className?: string
  /**
   * `row` (mặc định, như 003): ảnh vuông bên trái. `tile` (009, D112): khung trên 16:9 với logo 72px ở giữa,
   * dưới là tên + huy hiệu mở cửa; dùng cho lưới quán ở trang chủ và tìm kiếm.
   */
  variant?: "row" | "tile"
  /** Trạng thái mở cửa; có thì biến thể `tile` hiện huy hiệu "Đang mở"/"Tạm nghỉ". */
  operatingStatus?: OperatingStatus
}

/** Hàng quán: ảnh vuông 88px bên trái, tên text-lg 600 (tối đa 2 dòng), loại hình, điểm sao, phí giao. Cao 96–120px, đệm trong 12px. */
export function RestaurantCard(props: RestaurantCardProps) {
  return props.variant === "tile" ? <RestaurantTile {...props} /> : <RestaurantRow {...props} />
}

function RatingLine({ rating }: { rating: RestaurantCardProps["rating"] }) {
  return rating ? (
    <span className="inline-flex items-center gap-1 font-medium tabular-nums text-foreground">
      <Star className="size-4 fill-brand text-brand" aria-hidden="true" />
      <span className="sr-only">Điểm đánh giá </span>
      {formatRating(rating.score, rating.count)}
    </span>
  ) : (
    <span className="text-foreground-muted">Chưa có đánh giá</span>
  )
}

function feeText(deliveryFee: number): string {
  return deliveryFee === 0 ? "Miễn phí giao" : `Phí giao ${formatMoney(deliveryFee)}`
}

/**
 * Thẻ lưới (009, D112): khung trên 16:9 nền muted, logo vuông 72px ở giữa (ảnh chỉ khi có `imageUrl`,
 * thiếu thì khung trung tính); dưới là tên tối đa 2 dòng, loại hình + huy hiệu mở cửa, đánh giá + phí giao.
 * Quán tạm nghỉ KHÔNG khóa con trỏ: khách vẫn mở xem được thực đơn.
 */
function RestaurantTile({ name, categories, rating, deliveryFee, imageUrl, operatingStatus, className }: RestaurantCardProps) {
  return (
    <article
      className={cn("flex h-full flex-col overflow-hidden rounded-card border border-border bg-surface", className)}
    >
      <div className="flex aspect-video items-center justify-center bg-muted">
        <ImageWithFallback
          src={imageUrl}
          alt={`Logo ${name}`}
          className="size-18 rounded-control border border-border bg-surface"
        />
      </div>
      <div className="flex flex-1 flex-col gap-1 p-3">
        <h3 className="line-clamp-2 text-base leading-6 font-semibold text-foreground">{name}</h3>
        {/* Huy hiệu ở hàng loại hình để tên quán dùng hết chiều ngang (ảnh duyệt T022). */}
        <div className="flex items-center justify-between gap-2">
          <p className="min-w-0 truncate text-sm leading-5 text-foreground-muted" title={categories.join(" · ")}>
            {categories.join(" · ")}
          </p>
          {operatingStatus ? (
            <StatusBadge domain="operating" value={operatingStatus} className="shrink-0" />
          ) : null}
        </div>
        {/* Đánh giá và phí giao luôn hai dòng: để xuống dòng tự do thì "Miễn phí giao" nằm cùng dòng còn
            "Phí giao 15.000₫" xuống dòng, các thẻ cùng hàng lệch nhau (ảnh duyệt T035). */}
        <div className="mt-auto flex flex-col gap-0.5 pt-1 text-sm leading-5">
          <RatingLine rating={rating} />
          <span className="tabular-nums text-foreground-muted">{feeText(deliveryFee)}</span>
        </div>
      </div>
    </article>
  )
}

function RestaurantRow({
  name,
  categories,
  rating,
  deliveryFee,
  closed = false,
  imageUrl,
  className,
}: RestaurantCardProps) {
  return (
    <article
      aria-disabled={closed || undefined}
      className={cn(
        "flex min-h-24 gap-3 rounded-card border border-border bg-surface p-3",
        closed && "pointer-events-none",
        className
      )}
    >
      <ImageWithFallback
        src={imageUrl}
        alt={name}
        className={cn("size-22 shrink-0 rounded-control", closed && "grayscale")}
      />
      <div className="flex min-w-0 flex-1 flex-col gap-0.5">
        <h3 className="line-clamp-2 text-lg leading-6 font-semibold text-foreground">{name}</h3>
        <p className="truncate text-sm leading-5 text-foreground-muted">{categories.join(" · ")}</p>
        <div className="mt-auto flex flex-col gap-0.5 text-sm leading-5">
          <RatingLine rating={rating} />
          <span className="flex flex-wrap items-center gap-x-3 gap-y-1 tabular-nums text-foreground-muted">
            {feeText(deliveryFee)}
            {closed ? <Badge tone="neutral">Quán đang nghỉ</Badge> : null}
          </span>
        </div>
      </div>
    </article>
  )
}
