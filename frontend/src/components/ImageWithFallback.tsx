import { useState } from "react"
import { UtensilsCrossed } from "lucide-react"
import { cn } from "@/lib/utils"

export interface ImageWithFallbackProps {
  src?: string
  /** Bắt buộc: mô tả ảnh cho công cụ đọc màn hình. */
  alt: string
  /** Kích thước và bo góc áp cho cả ảnh lẫn khung thay thế, nên bố cục không nhảy. */
  className?: string
}

/** Ảnh tải lười; thiếu `src` hoặc lỗi tải thì hiện khung trung tính (nền muted + biểu tượng chén đĩa). */
export function ImageWithFallback({ src, alt, className }: ImageWithFallbackProps) {
  const [failedSrc, setFailedSrc] = useState<string | null>(null)
  const showFallback = !src || failedSrc === src

  if (showFallback) {
    return (
      <div
        role="img"
        aria-label={alt}
        className={cn("flex items-center justify-center bg-muted text-foreground-muted", className)}
      >
        <UtensilsCrossed className="size-6" aria-hidden="true" />
      </div>
    )
  }
  return (
    <img
      src={src}
      alt={alt}
      loading="lazy"
      onError={() => setFailedSrc(src)}
      className={cn("object-cover", className)}
    />
  )
}
