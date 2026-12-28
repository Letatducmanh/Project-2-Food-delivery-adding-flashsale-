import { Download, FileText, Loader2, Upload } from "lucide-react"
import { useState } from "react"
import { FileButton } from "@/components/FileButton"
import { StatusBadge } from "@/components/StatusBadge"
import { Button } from "@/components/ui/button"
import { getDocumentFile } from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import type { DocumentType, DocumentView, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { ProfileCard } from "@/features/merchant-restaurant/components/ProfileCard"
import { documentAction, documentRows, DOCUMENT_LABELS, DOCUMENT_TYPES } from "@/features/merchant-restaurant/profileRules"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"
import { formatDateTime } from "@/lib/format"
import { saveBlob } from "@/lib/saveBlob"
import { DOCUMENT_UPLOAD } from "@/lib/uploadFile"

export interface DocumentsCardProps {
  restaurant: RestaurantView
  locked: boolean
  /** Lỗi của lần chọn hoặc nộp gần nhất. */
  error: { type: DocumentType; text: string } | null
  onSelect: (type: DocumentType, file: File) => void
  onReject: (type: DocumentType, message: string) => void
}

/** Giấy tờ theo loại; mỗi loại có thể có giấy đang có hiệu lực và một giấy mới. */
export function DocumentsCard({ restaurant, locked, error, onSelect, onReject }: DocumentsCardProps) {
  return (
    <ProfileCard title="Giấy tờ">
      <div className="flex flex-col divide-y divide-border">
        {DOCUMENT_TYPES.map((type) => {
          const action = documentAction(restaurant, type)
          const titleId = `giay-${type}`
          const noteId = `giay-${type}-note`
          return (
            <div key={type} role="group" aria-labelledby={titleId} className="flex flex-col gap-4 py-5 first:pt-0 last:pb-0">
              <h3 id={titleId} className="text-base leading-6 font-semibold">
                {DOCUMENT_LABELS[type]}
              </h3>
              <ul className="flex flex-col gap-4">
                {documentRows(restaurant.documents, type).map((document) => (
                  <DocumentRow key={document.id} document={document} />
                ))}
              </ul>
              {action ? (
                <div className="flex flex-col items-start gap-2">
                  <FileButton
                    rule={DOCUMENT_UPLOAD}
                    variant="outline"
                    size="sm"
                    disabled={locked || action.locked}
                    aria-label={`${action.label}: ${DOCUMENT_LABELS[type]}`}
                    aria-describedby={noteId}
                    onSelect={(file) => onSelect(type, file)}
                    onReject={(message) => onReject(type, message)}
                  >
                    <Upload className="size-4" aria-hidden="true" />
                    {action.label}
                  </FileButton>
                  {error?.type === type ? (
                    <p role="alert" className="text-sm leading-5 text-destructive">
                      {error.text}
                    </p>
                  ) : null}
                  <p id={noteId} className="text-sm leading-5 text-foreground-muted">
                    {action.locked ? "Giấy đã duyệt, không cần nộp lại." : "PDF, JPEG hoặc PNG, tối đa 10 MB."}
                  </p>
                </div>
              ) : null}
            </div>
          )
        })}
      </div>
    </ProfileCard>
  )
}

function DocumentRow({ document }: { document: DocumentView }) {
  const [downloading, setDownloading] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function download() {
    setDownloading(true)
    setError(null)
    try {
      saveBlob(await getDocumentFile(document.id), document.fileName)
    } catch (raw) {
      setError(commerceErrorMessage(normalizeAxiosError(raw), "merchantProfile"))
    }
    setDownloading(false)
  }

  return (
    <li className="flex gap-3">
      <FileText className="mt-0.5 size-5 shrink-0 text-foreground-muted" aria-hidden="true" />
      <div className="flex min-w-0 flex-1 flex-col items-start gap-1">
        <div className="flex w-full items-start justify-between gap-3">
          <p className="line-clamp-2 min-w-0 text-sm leading-5 font-medium wrap-anywhere" title={document.fileName}>
            {document.fileName}
          </p>
          <StatusBadge domain="approval" value={document.status} className="shrink-0" />
        </div>
        <p className="text-sm leading-5 text-foreground-muted">Nộp {formatDateTime(document.uploadedAt)}</p>
        {document.status === "REJECTED" && document.reviewNote ? (
          <p className="max-w-full text-sm leading-5 break-words text-destructive">Lý do: {document.reviewNote}</p>
        ) : null}
        {/* Chữ không đổi khi đang tải: cột hẹp, đổi chữ thì dòng bị xô. */}
        <Button
          variant="link"
          className="min-h-9 px-0 text-sm"
          disabled={downloading}
          aria-busy={downloading || undefined}
          aria-label={`Tải xuống ${document.fileName}`}
          onClick={() => void download()}
        >
          {downloading ? <Loader2 className="size-4 animate-spin" aria-hidden="true" /> : <Download className="size-4" aria-hidden="true" />}
          Tải xuống
        </Button>
        {error ? (
          <p role="alert" className="text-sm leading-5 text-destructive">
            {error}
          </p>
        ) : null}
      </div>
    </li>
  )
}
