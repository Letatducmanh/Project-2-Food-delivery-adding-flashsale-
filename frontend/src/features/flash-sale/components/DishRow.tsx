import type { ReactNode } from "react"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { gatewayUrl } from "@/lib/imageUrls"
import { cn } from "@/lib/utils"

export interface DishRowProps {
  imageUrl: string | null
  name: string
  /** Dòng phụ dưới tên, ví dụ tên quán. */
  note?: string
  /** Cột phải: số suất, giá. */
  aside?: ReactNode
  /** Mờ ảnh và tên (món đã hết); cột phải tự quyết độ mờ. */
  dimmed?: boolean
}

/** Một món trong thẻ trạng thái: ảnh nhỏ, tên, cột phải. */
export function DishRow({ imageUrl, name, note, aside, dimmed = false }: DishRowProps) {
  return (
    <div className="flex items-center gap-4">
      <ImageWithFallback
        src={gatewayUrl(imageUrl)}
        alt={name}
        className={cn("size-16 shrink-0 rounded-control", dimmed && "opacity-50")}
      />
      <div className={cn("flex min-w-0 flex-1 flex-col gap-0.5", dimmed && "opacity-50")}>
        <p className="text-base leading-6 font-semibold break-words">{name}</p>
        {note ? <p className="truncate text-sm leading-5 text-foreground-muted">{note}</p> : null}
      </div>
      {aside ? <div className="flex shrink-0 flex-col items-end gap-0.5">{aside}</div> : null}
    </div>
  )
}
