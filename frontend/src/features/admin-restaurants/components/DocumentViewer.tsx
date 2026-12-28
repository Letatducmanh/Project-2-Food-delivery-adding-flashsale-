import { Download, Loader2 } from "lucide-react"
import { useEffect, useState, type ReactNode } from "react"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { getAdminDocumentFile } from "@/features/admin-restaurants/api/adminRestaurantsApi"
import { previewKind, safeBlob } from "@/features/admin-restaurants/filePreview"
import type { ViewedFile } from "@/features/admin-restaurants/hooks/useReview"
import { DOCUMENT_LABELS } from "@/features/merchant-restaurant/profileRules"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { isTransient, normalizeAxiosError, type ApiError } from "@/lib/errors"
import { saveBlob } from "@/lib/saveBlob"
import { formatFileSize } from "@/lib/uploadFile"
import { useObjectUrl } from "@/lib/useObjectUrl"

export interface DocumentViewerProps {
  file: ViewedFile
  open: boolean
  onClose: () => void
  onCloseAutoFocus: (event: Event) => void
}

/** Xem một giấy ngay trên trang. Mở hộp trước rồi mới tải, nên đóng lúc đang tải thì không có gì mở lại. */
export function DocumentViewer({ file, open, onClose, onCloseAutoFocus }: DocumentViewerProps) {
  return (
    <Dialog open={open} onOpenChange={(next) => (next ? undefined : onClose())}>
      <DialogContent showCloseButton={false} onCloseAutoFocus={onCloseAutoFocus} className="h-[calc(100dvh-64px)] max-w-4xl grid-rows-[auto_minmax(0,1fr)] p-6">
        {/* Nội dung bị gỡ khi hộp đóng: lượt tải bị hủy, địa chỉ `blob:` được thu hồi, tệp không ở lại trong bộ nhớ. */}
        <ViewerBody file={file} onClose={onClose} />
      </DialogContent>
    </Dialog>
  )
}

type Load = { blob?: Blob; error?: ApiError }

function ViewerBody({ file: { restaurantId, document }, onClose }: Pick<DocumentViewerProps, "file" | "onClose">) {
  const [{ blob, error }, setLoad] = useState<Load>({})
  const [attempt, setAttempt] = useState(0)

  useEffect(() => {
    const request = new AbortController()
    getAdminDocumentFile(restaurantId, document.id, request.signal).then(
      (raw) => {
        if (!request.signal.aborted) setLoad({ blob: safeBlob(raw, document.contentType) })
      },
      (raw: unknown) => {
        if (!request.signal.aborted) setLoad({ error: normalizeAxiosError(raw) })
      }
    )
    return () => request.abort()
  }, [restaurantId, document.id, document.contentType, attempt])

  function retry() {
    setLoad({})
    setAttempt((count) => count + 1)
  }

  return (
    <>
      <div className="flex items-start justify-between gap-6">
        <DialogHeader className="min-w-0 gap-1">
          <DialogTitle className="line-clamp-2 wrap-anywhere" title={document.fileName}>
            {document.fileName}
          </DialogTitle>
          <DialogDescription className="text-sm leading-5">
            {DOCUMENT_LABELS[document.docType]} · {formatFileSize(document.fileSizeBytes)}
          </DialogDescription>
        </DialogHeader>
        <div className="flex shrink-0 gap-3">
          <Button variant="outline" disabled={!blob} onClick={() => (blob ? saveBlob(blob, document.fileName) : undefined)}>
            <Download aria-hidden="true" />
            Tải xuống
          </Button>
          <Button variant="outline" onClick={onClose}>
            Đóng
          </Button>
        </div>
      </div>
      <div className="flex min-h-0 items-center justify-center overflow-hidden rounded-control border border-border bg-muted">
        {blob ? (
          <Preview blob={blob} document={document} />
        ) : error ? (
          <Message role="alert">
            <p>{commerceErrorMessage(error, "adminRestaurant")}</p>
            {isTransient(error) && error.code !== "DOCUMENT_FILE_MISSING" ? (
              <Button variant="outline" onClick={retry}>
                Thử lại
              </Button>
            ) : null}
          </Message>
        ) : (
          <Message role="status">
            <Loader2 className="size-6 animate-spin" aria-hidden="true" />
            <p>Đang tải tệp…</p>
          </Message>
        )}
      </div>
    </>
  )
}

function Message({ role, children }: { role?: "alert" | "status"; children: ReactNode }) {
  return (
    <div role={role} className="flex flex-col items-center gap-3 px-6 text-center text-base leading-6 text-foreground-muted">
      {children}
    </div>
  )
}

function Preview({ blob, document }: { blob: Blob; document: ViewedFile["document"] }) {
  const url = useObjectUrl(blob)
  const [broken, setBroken] = useState(false)
  const kind = previewKind(document.contentType)

  if (kind === null) return <Message>Không xem được kiểu tệp này trên trang. Hãy tải xuống để xem.</Message>
  if (!url) return null
  if (kind === "image") {
    if (broken) return <Message role="alert">Không hiện được ảnh này. Hãy tải xuống để kiểm tra.</Message>
    return (
      <img
        src={url}
        alt={`${DOCUMENT_LABELS[document.docType]}: ${document.fileName}`}
        onError={() => setBroken(true)}
        className="max-h-full max-w-full object-contain"
      />
    )
  }
  if (navigator.pdfViewerEnabled === false) return <Message>Trình duyệt này không hiện được PDF. Hãy tải xuống để xem.</Message>
  // Tham số của trình xem PDF: ẩn cột trang bên trái và mở vừa bề ngang, để đọc được giấy mà không phải kéo ngang.
  return <iframe src={`${url}#navpanes=0&view=FitH`} title={`Nội dung tệp ${document.fileName}`} className="size-full" />
}
