import { ImagePlus } from "lucide-react"
import { useRef, type Ref } from "react"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { Button } from "@/components/ui/button"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { MerchantDishImage } from "@/features/merchant-dishes/components/MerchantDishImage"
import { DISH_IMAGE_TYPES, dishImageFileError } from "@/features/merchant-dishes/dishImageFile"
import { useObjectUrl } from "@/lib/useObjectUrl"

export interface DishImageFieldProps {
  /** Ảnh vừa chọn. */
  file: File | null
  /** Món đang sửa: chưa chọn ảnh mới thì hiện ảnh đang có. */
  dish?: MerchantDish
  error?: string
  onSelect: (file: File) => void
  /** Tệp vừa chọn không dùng được; ảnh đã chọn trước đó giữ nguyên. */
  onReject: (message: string) => void
  /** Nút chọn ảnh, nhận con trỏ khi ô ảnh có lỗi. */
  ref?: Ref<HTMLButtonElement>
}

const FRAME = "aspect-square w-full rounded-control"

export function DishImageField({ file, dish, error, onSelect, onReject, ref }: DishImageFieldProps) {
  const input = useRef<HTMLInputElement>(null)
  const preview = useObjectUrl(file)

  function read(files: FileList | null) {
    const selected = files?.[0]
    // Cửa sổ chọn tệp bị hủy: không có gì để đổi.
    if (!selected) return
    const problem = dishImageFileError(selected)
    if (problem) onReject(problem)
    else onSelect(selected)
  }

  return (
    <section aria-label="Ảnh món" className="flex min-w-0 flex-col gap-4 rounded-card border border-border bg-surface p-6">
      <h2 className="text-xl leading-7 font-semibold">Ảnh món</h2>
      {file ? (
        <ImageWithFallback src={preview} alt="Ảnh món đã chọn" className={FRAME} />
      ) : dish ? (
        <MerchantDishImage dish={dish} className={FRAME} />
      ) : (
        <div className={`${FRAME} flex flex-col items-center justify-center gap-2 border border-dashed border-input bg-background text-foreground-muted`}>
          <ImagePlus className="size-8" strokeWidth={1.75} aria-hidden="true" />
          <span className="text-sm leading-5">Chưa chọn ảnh</span>
        </div>
      )}
      <input
        ref={input}
        type="file"
        accept={DISH_IMAGE_TYPES}
        hidden
        onChange={(event) => {
          read(event.target.files)
          // Để chọn lại đúng tệp đó vẫn có sự kiện.
          event.target.value = ""
        }}
      />
      <div className="flex flex-col gap-2">
        <Button ref={ref} type="button" variant="outline" aria-describedby={error ? "anh-mon-error anh-mon-hint" : "anh-mon-hint"} onClick={() => input.current?.click()}>
          {file || dish ? "Chọn ảnh khác" : "Chọn ảnh"}
        </Button>
        {error ? (
          <p id="anh-mon-error" role="alert" className="text-center text-sm leading-5 text-destructive">
            {error}
          </p>
        ) : null}
        <p id="anh-mon-hint" className="text-center text-sm leading-5 text-foreground-muted">
          JPEG hoặc PNG, tối đa 5 MB
        </p>
      </div>
    </section>
  )
}
