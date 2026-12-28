import { ImageWithFallback } from "@/components/ImageWithFallback"
import { Skeleton } from "@/components/ui/skeleton"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { useMerchantDishImage } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import { dishImageUrl } from "@/lib/imageUrls"
import { useObjectUrl } from "@/lib/useObjectUrl"

/** Ảnh món của quán: món đã duyệt dùng đường công khai (trình duyệt tự tải và nhớ), món khác tải kèm token. */
export function MerchantDishImage({ dish, className }: { dish: MerchantDish; className?: string }) {
  const { data: blob, isError } = useMerchantDishImage(dish)
  const objectUrl = useObjectUrl(blob)
  if (dish.approvalStatus === "APPROVED") {
    return <ImageWithFallback src={dishImageUrl(dish.id)} alt={dish.name} className={className} />
  }
  if (!objectUrl && !isError) return <Skeleton className={className} />
  return <ImageWithFallback src={objectUrl} alt={dish.name} className={className} />
}
