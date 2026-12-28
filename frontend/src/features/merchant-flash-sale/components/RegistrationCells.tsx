import { ImageWithFallback } from "@/components/ImageWithFallback"
import type { Registration } from "@/features/merchant-flash-sale/api/types"
import { formatInteger } from "@/lib/format"
import { gatewayUrl } from "@/lib/imageUrls"

// Ô của bảng đăng ký Flash Sale, dùng chung cho chủ quán và quản trị viên.

const SMALL = "text-sm leading-5 text-foreground-muted"

/** Ảnh và tên món. `note`: dòng nhỏ dưới tên. */
export function RegisteredDish({ item, note }: { item: Pick<Registration, "imageUrl" | "dishName">; note?: string }) {
  const weight = note === undefined ? "font-medium" : "font-semibold"
  const name = <span className={`line-clamp-2 min-w-0 text-base leading-6 ${weight} break-words`}>{item.dishName}</span>
  return (
    <div className="flex items-center gap-3">
      <ImageWithFallback src={gatewayUrl(item.imageUrl)} alt={item.dishName} className="size-14 shrink-0 rounded-control" />
      {note === undefined ? (
        name
      ) : (
        <div className="flex min-w-0 flex-col">
          {name}
          <span className={`${SMALL} line-clamp-2 break-words`}>{note}</span>
        </div>
      )}
    </div>
  )
}

export function RegisteredPortions({ item }: { item: Pick<Registration, "totalQuantity" | "maxPerCustomer"> }) {
  return (
    <>
      <p className="text-base leading-6 tabular-nums">{formatInteger(item.totalQuantity)} suất</p>
      <p className={`${SMALL} tabular-nums`}>Tối đa {item.maxPerCustomer} mỗi khách</p>
    </>
  )
}
