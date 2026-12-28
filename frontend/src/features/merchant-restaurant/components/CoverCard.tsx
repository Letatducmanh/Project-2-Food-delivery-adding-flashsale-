import { Pencil, Store, Trash2 } from "lucide-react"
import type { ReactNode } from "react"
import { FileButton } from "@/components/FileButton"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { ImageSlot, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { useRestaurantImage } from "@/features/merchant-restaurant/hooks/useRestaurantImage"
import { IMAGE_LABELS } from "@/features/merchant-restaurant/profileRules"
import { IMAGE_UPLOAD } from "@/lib/uploadFile"
import { useObjectUrl } from "@/lib/useObjectUrl"

export interface CoverCardProps {
  restaurant: RestaurantView
  canEdit: boolean
  locked: boolean
  /** Ảnh đang tải lên. */
  uploading: ImageSlot | null
  /** Tệp vừa chọn không dùng được. */
  error?: string
  onSelect: (slot: ImageSlot, file: File) => void
  onReject: (slot: ImageSlot, message: string) => void
  onDelete: (slot: ImageSlot) => void
}

/** Ảnh bìa, logo và tên quán. */
export function CoverCard({ restaurant, error, ...actions }: CoverCardProps) {
  return (
    <section aria-label="Ảnh bìa và logo" className="rounded-card border border-border bg-surface">
      <div className="relative h-64 overflow-hidden rounded-t-card bg-muted">
        <RestaurantImage slot="cover" present={restaurant.hasCover} alt="Ảnh bìa của quán" className="size-full">
          <p className="flex size-full items-center justify-center text-base leading-6 text-foreground-muted">Chưa có ảnh bìa</p>
        </RestaurantImage>
        {/* Nút khóa mặc định mờ đi nên lộ ảnh phía sau, chữ khó đọc: ở đây chỉ đổi màu chữ. */}
        <div className="absolute top-4 right-4 flex gap-2 *:disabled:text-foreground-muted *:disabled:opacity-100">
          <ImageActions slot="cover" present={restaurant.hasCover} {...actions} />
        </div>
      </div>
      <div className="flex gap-5 px-6 pb-6">
        <div className="relative -mt-10 size-30 shrink-0 overflow-hidden rounded-full border-4 border-surface bg-muted">
          <RestaurantImage slot="logo" present={restaurant.hasLogo} alt="Logo của quán" className="size-full">
            <span role="img" aria-label="Chưa có logo" className="flex size-full items-center justify-center text-foreground-muted">
              <Store className="size-10" strokeWidth={1.5} aria-hidden="true" />
            </span>
          </RestaurantImage>
        </div>
        <div className="flex min-w-0 flex-1 flex-col gap-3 pt-4">
          <p className="text-xl leading-7 font-semibold break-words">{restaurant.name}</p>
          <div className="flex flex-wrap items-center gap-2">
            <ImageActions slot="logo" present={restaurant.hasLogo} {...actions} />
          </div>
          {error ? (
            <p role="alert" className="text-sm leading-5 text-destructive">
              {error}
            </p>
          ) : null}
          {actions.canEdit ? <p className="text-sm leading-5 text-foreground-muted">Ảnh JPEG hoặc PNG, tối đa 5 MB.</p> : null}
        </div>
      </div>
    </section>
  )
}

interface ImageActionsProps extends Omit<CoverCardProps, "restaurant" | "error"> {
  slot: ImageSlot
  present: boolean
}

function ImageActions({ slot, present, canEdit, locked, uploading, onSelect, onReject, onDelete }: ImageActionsProps) {
  if (!canEdit) return null
  const label = IMAGE_LABELS[slot]
  return (
    <>
      <FileButton
        rule={IMAGE_UPLOAD}
        variant="outline"
        size="sm"
        loading={uploading === slot}
        disabled={locked}
        onSelect={(file) => onSelect(slot, file)}
        onReject={(message) => onReject(slot, message)}
      >
        <Pencil className="size-4" aria-hidden="true" />
        {present ? `Đổi ${label}` : `Thêm ${label}`}
      </FileButton>
      {present ? (
        <Button variant="outline" size="sm" disabled={locked} aria-label={`Xóa ${label}`} onClick={() => onDelete(slot)}>
          <Trash2 className="size-4" aria-hidden="true" />
          Xóa
        </Button>
      ) : null}
    </>
  )
}

interface RestaurantImageProps {
  slot: ImageSlot
  present: boolean
  alt: string
  className: string
  /** Hiện khi quán chưa có ảnh này. */
  children: ReactNode
}

function RestaurantImage({ slot, present, alt, className, children }: RestaurantImageProps) {
  const { data, isError } = useRestaurantImage(slot, present)
  const url = useObjectUrl(present ? data : null)
  if (!present) return children
  if (!url && !isError) return <Skeleton className={className} />
  return <ImageWithFallback src={url} alt={alt} className={className} />
}
