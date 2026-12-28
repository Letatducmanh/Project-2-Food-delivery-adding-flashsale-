import { ImageOff } from "lucide-react"
import { useState } from "react"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { useAdminDishImage } from "@/features/admin-dishes/hooks/useAdminDish"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { isTransient, normalizeAxiosError } from "@/lib/errors"
import { useObjectUrl } from "@/lib/useObjectUrl"

export interface DishImageProps {
  dish: { id: number; name: string; submittedAt: string }
}

/** Ảnh món hiện trọn vẹn trên nền xám, không cắt mép: quản trị viên phải thấy hết ảnh. */
export function DishImage({ dish }: DishImageProps) {
  const query = useAdminDishImage(dish.id, dish.submittedAt)
  const error = query.error ? normalizeAxiosError(query.error) : null
  return (
    <div className="flex aspect-square items-center justify-center overflow-hidden rounded-control bg-muted">
      {query.data ? (
        <Picture key={query.dataUpdatedAt} blob={query.data} name={dish.name} />
      ) : error ? (
        <Message text={commerceErrorMessage(error, "adminDish")} onRetry={isTransient(error) && error.code !== "IMAGE_FILE_MISSING" ? () => void query.refetch() : undefined} />
      ) : (
        <div role="status" aria-label="Đang tải ảnh món" className="size-full">
          <Skeleton className="size-full" />
        </div>
      )}
    </div>
  )
}

function Picture({ blob, name }: { blob: Blob; name: string }) {
  const url = useObjectUrl(blob)
  const [broken, setBroken] = useState(false)
  if (broken) return <Message text="Không hiện được ảnh này." />
  return url ? <img src={url} alt={`Ảnh món ${name}`} onError={() => setBroken(true)} className="size-full object-contain" /> : null
}

function Message({ text, onRetry }: { text: string; onRetry?: () => void }) {
  return (
    <div role="alert" className="flex flex-col items-center gap-3 px-6 text-center text-base leading-6 text-foreground-muted">
      <ImageOff className="size-8" aria-hidden="true" strokeWidth={1.75} />
      <p>{text}</p>
      {onRetry ? (
        <Button variant="outline" onClick={onRetry}>
          Thử lại
        </Button>
      ) : null}
    </div>
  )
}
