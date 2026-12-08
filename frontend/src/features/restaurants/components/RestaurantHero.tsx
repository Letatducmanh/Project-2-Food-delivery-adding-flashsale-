import { useState } from "react"
import { CirclePause, MapPin, Star } from "lucide-react"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { StatusBadge } from "@/components/StatusBadge"
import { Alert, AlertDescription } from "@/components/ui/alert"
import type { RestaurantDetail } from "@/features/restaurants/api/types"
import { formatMoney, formatRating } from "@/lib/format"
import { restaurantCoverUrl, restaurantLogoUrl } from "@/lib/imageUrls"

/**
 * Phần đầu trang quán (ảnh 03; D117, D125, FR-017, FR-018; US1 kịch bản 12, 16).
 * Ảnh bìa chỉ khi `hasCover` (không có hoặc lỗi tải → dải nền xám thấp, không ảnh giả); logo chỉ khi `hasLogo`.
 * Mô tả hiển thị bằng nút văn bản React, giữ xuống dòng; `null` → ẩn khối.
 */
export function RestaurantHero({ restaurant }: { restaurant: RestaurantDetail }) {
  const coverUrl = restaurant.hasCover ? restaurantCoverUrl(restaurant.id) : undefined
  const [coverFailed, setCoverFailed] = useState(false)
  const showCover = coverUrl !== undefined && !coverFailed
  const rated = restaurant.ratingCount > 0
  const address = [restaurant.street, restaurant.ward, restaurant.province].filter(Boolean).join(", ")

  return (
    <div className="flex flex-col gap-3">
      <section className="overflow-hidden rounded-card border border-border bg-surface" aria-labelledby="ten-quan">
        {showCover ? (
          <img
            src={coverUrl}
            alt=""
            onError={() => setCoverFailed(true)}
            className="h-36 w-full object-cover"
          />
        ) : (
          <div className="h-12 bg-muted" aria-hidden="true" />
        )}
        <div className="flex gap-5 p-5">
          <ImageWithFallback
            src={restaurant.hasLogo ? restaurantLogoUrl(restaurant.id) : undefined}
            alt={`Logo ${restaurant.name}`}
            className="size-18 shrink-0 rounded-control border border-border bg-surface"
          />
          <div className="flex min-w-0 flex-1 flex-col gap-1">
            <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
              <h1 id="ten-quan" className="text-2xl leading-8 font-bold break-words">
                {restaurant.name}
              </h1>
              <StatusBadge domain="operating" value={restaurant.operatingStatus} />
            </div>
            {restaurant.cuisines.length > 0 ? (
              <p className="text-sm leading-5 text-foreground-muted">
                {restaurant.cuisines.map((item) => item.name).join(" · ")}
              </p>
            ) : null}
            <p className="flex flex-wrap items-center gap-x-4 gap-y-1 text-sm leading-5 text-foreground-muted">
              {rated ? (
                <span className="inline-flex items-center gap-1 font-medium tabular-nums text-foreground">
                  <Star className="size-4 fill-brand text-brand" aria-hidden="true" />
                  <span className="sr-only">Điểm đánh giá </span>
                  {formatRating(restaurant.ratingAvg, restaurant.ratingCount)}
                </span>
              ) : (
                <span>Chưa có đánh giá</span>
              )}
              <span className="tabular-nums">
                {restaurant.deliveryFee === 0 ? "Miễn phí giao" : `Phí giao ${formatMoney(restaurant.deliveryFee)}`}
              </span>
              <span className="inline-flex min-w-0 items-center gap-1">
                <MapPin className="size-4 shrink-0" aria-hidden="true" />
                <span className="sr-only">Địa chỉ </span>
                {address}
              </span>
            </p>
            {restaurant.description ? (
              <p className="mt-1 max-w-3xl text-base leading-6 whitespace-pre-line text-foreground">
                {restaurant.description}
              </p>
            ) : null}
          </div>
        </div>
      </section>
      {restaurant.operatingStatus === "PAUSED" ? (
        <Alert>
          <CirclePause aria-hidden="true" />
          <AlertDescription>Quán đang tạm nghỉ, chưa nhận đơn</AlertDescription>
        </Alert>
      ) : null}
    </div>
  )
}
