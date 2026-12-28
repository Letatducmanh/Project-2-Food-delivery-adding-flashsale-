import { useRef, useState } from "react"
import { ConfirmDialog, type ConfirmDialogProps } from "@/components/ConfirmDialog"
import { NoticeAlert, type PageNotice } from "@/components/NoticeAlert"
import { StatusBadge } from "@/components/StatusBadge"
import type { DocumentType, ImageSlot, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { CoverCard } from "@/features/merchant-restaurant/components/CoverCard"
import { DescriptionCard } from "@/features/merchant-restaurant/components/DescriptionCard"
import { DocumentsCard } from "@/features/merchant-restaurant/components/DocumentsCard"
import { InfoCard } from "@/features/merchant-restaurant/components/InfoCard"
import { ProfileStatusBanner } from "@/features/merchant-restaurant/components/ProfileStatusBanner"
import { useFocusAfterUnlock } from "@/features/merchant-restaurant/hooks/useFormOutcome"
import { useRestaurantWriter, type WriteOutcome } from "@/features/merchant-restaurant/hooks/useRestaurantWriter"
import { adminReplied, canEditProfile, documentAction, DOCUMENT_LABELS, IMAGE_LABELS } from "@/features/merchant-restaurant/profileRules"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import type { ApiError } from "@/lib/errors"
import { formatFileSize } from "@/lib/uploadFile"

type EditForm = "info" | "description"
type Write = EditForm | ImageSlot | "dialog"
type DialogRequest = { kind: "delete-image"; slot: ImageSlot } | { kind: "document"; type: DocumentType; file: File } | { kind: "resubmit" }

/** Bấm lại đúng thao tác đó là đủ: mất mạng, hết giờ chờ, máy chủ bận. */
const isTransient = ({ kind, status }: ApiError) => kind !== "http" || status === undefined || status === 429 || status >= 500

function describeDialog(
  request: DialogRequest,
  restaurant: RestaurantView
): Pick<ConfirmDialogProps, "title" | "description" | "confirmLabel" | "destructive"> {
  if (request.kind === "resubmit") {
    return {
      title: "Gửi duyệt lại hồ sơ?",
      description: "Trong lúc chờ duyệt bạn không sửa được hồ sơ.",
      confirmLabel: "Gửi duyệt lại",
    }
  }
  if (request.kind === "delete-image") {
    const label = IMAGE_LABELS[request.slot]
    return {
      title: `Xóa ${label}?`,
      description: `Quán sẽ không còn ${label} cho tới khi bạn thêm ảnh khác.`,
      confirmLabel: `Xóa ${label}`,
      destructive: true,
    }
  }
  const { type, file } = request
  const approved = restaurant.approvalStatus === "APPROVED"
  const sentences = [
    `${DOCUMENT_LABELS[type]}: ${file.name} (${formatFileSize(file.size)}).`,
    documentAction(restaurant, type)?.replacesPending ? "Giấy đang chờ duyệt sẽ bị thay." : "",
    approved ? "Giấy đã duyệt vẫn có hiệu lực tới khi giấy mới được duyệt." : "",
  ]
  return {
    title: approved ? "Nộp giấy mới?" : "Thay giấy?",
    description: sentences.filter(Boolean).join(" "),
    confirmLabel: approved ? "Nộp giấy mới" : "Thay giấy",
  }
}

/** Hồ sơ đã nộp: xem, sửa, giấy tờ, gửi duyệt lại. Mỗi lúc một biểu mẫu sửa và một thao tác ghi. */
export function RestaurantProfile({ restaurant }: { restaurant: RestaurantView }) {
  const writer = useRestaurantWriter()
  const canEdit = canEditProfile(restaurant.approvalStatus)
  const [editing, setEditing] = useState<EditForm | null>(null)
  const [writing, setWriting] = useState<Write | null>(null)
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  const [notice, setNotice] = useState<PageNotice | null>(null)
  const noticeRef = useRef<HTMLDivElement>(null)
  const focusNotice = useFocusAfterUnlock(() => noticeRef.current?.focus())
  const [imageError, setImageError] = useState<string | undefined>(undefined)
  const [documentError, setDocumentError] = useState<{ type: DocumentType; text: string } | null>(null)
  // Cả trang chỉ có một hộp thoại nên không thể có hai hộp chồng nhau. `request` giữ lại để chữ không mất lúc hộp mờ dần.
  const [request, setRequest] = useState<DialogRequest | null>(null)
  const [dialogOpen, setDialogOpen] = useState(false)
  const [dialogError, setDialogError] = useState<string | undefined>(undefined)

  // Quản trị viên vừa trả lời thì câu "Chờ quản trị viên duyệt" không còn đúng (điều chỉnh state khi render). Câu lỗi vẫn giữ.
  const [seen, setSeen] = useState(restaurant)
  if (restaurant !== seen) {
    setSeen(restaurant)
    if (adminReplied(seen, restaurant)) setNotice((current) => (current?.tone === "success" ? null : current))
  }

  // Hồ sơ sang chờ duyệt trong lúc đang làm dở (điều chỉnh state khi render). Đang ghi thì chờ kết quả của lần ghi đó.
  if (!canEdit && writing === null && (editing !== null || dialogOpen)) {
    setEditing(null)
    setDialogOpen(false)
    setNotice({ tone: "error", text: "Hồ sơ vừa chuyển sang chờ duyệt ở nơi khác nên phần đang làm đã đóng." })
  }

  function clearMessages() {
    setNotice(null)
    setImageError(undefined)
    setDocumentError(null)
    setDialogError(undefined)
  }

  /** `settle` chạy cùng lúc với mở khóa để không có khung hình nào ở giữa. */
  async function write(kind: Write, action: () => Promise<WriteOutcome>, settle: (outcome: WriteOutcome) => void) {
    if (busy.current) return undefined
    busy.current = true
    clearMessages()
    setWriting(kind)
    const outcome = await action()
    busy.current = false
    setWriting(null)
    settle(outcome)
    return outcome
  }

  function saveForm(kind: EditForm, text: string, action: () => Promise<WriteOutcome>) {
    return write(kind, action, (outcome) => {
      if (!outcome.ok) return
      setEditing(null)
      setNotice({ tone: "success", text })
    })
  }

  function changeImage(slot: ImageSlot, file: File) {
    void write(
      slot,
      () => writer.setImage(slot, file),
      (outcome) => {
        setNotice(
          outcome.ok
            ? { tone: "success", text: `Đã lưu ${IMAGE_LABELS[slot]}.` }
            : { tone: "error", text: commerceErrorMessage(outcome.error, "merchantProfileImage") }
        )
        focusNotice()
      }
    )
  }

  function ask(next: DialogRequest) {
    clearMessages()
    setRequest(next)
    setDialogOpen(true)
  }

  /** Lỗi bấm lại được thì ở trong hộp thoại; lỗi khác thì đóng hộp để người dùng xem lại hồ sơ. */
  function settleDialog(outcome: WriteOutcome, done: string, showError: (text: string) => void) {
    const text = outcome.ok ? undefined : commerceErrorMessage(outcome.error, "merchantProfile")
    if (!outcome.ok && isTransient(outcome.error)) {
      setDialogError(text)
      return
    }
    setDialogOpen(false)
    if (text === undefined) setNotice({ tone: "success", text: done })
    else showError(text)
  }

  function confirm(current: DialogRequest) {
    const showNotice = (text: string) => setNotice({ tone: "error", text })
    if (current.kind === "resubmit") {
      void write("dialog", writer.resubmit, (outcome) => settleDialog(outcome, "Đã gửi duyệt lại hồ sơ.", showNotice))
    } else if (current.kind === "delete-image") {
      const { slot } = current
      void write(
        "dialog",
        () => writer.deleteImage(slot),
        (outcome) => settleDialog(outcome, `Đã xóa ${IMAGE_LABELS[slot]}.`, showNotice)
      )
    } else {
      const { type, file } = current
      const done =
        restaurant.approvalStatus === "APPROVED"
          ? "Đã nộp giấy mới. Chờ quản trị viên duyệt."
          : "Đã thay giấy. Sửa xong hồ sơ thì gửi duyệt lại."
      void write(
        "dialog",
        () => writer.uploadDocument(type, file),
        (outcome) => settleDialog(outcome, done, (text) => setDocumentError({ type, text }))
      )
    }
  }

  const locked = writing !== null
  const formProps = (kind: EditForm) => ({
    restaurant,
    canEdit,
    locked,
    editing: editing === kind,
    editDisabled: editing !== null,
    pending: writing === kind,
    onEdit: () => {
      clearMessages()
      setEditing(kind)
    },
    onCancel: () => setEditing(null),
  })

  return (
    <section className="flex flex-col gap-6">
      <div className="flex items-center gap-3">
        <h1 className="text-3xl leading-9 font-bold tracking-tight">Hồ sơ quán</h1>
        <StatusBadge domain="approval" value={restaurant.approvalStatus} />
      </div>
      {notice ? <NoticeAlert notice={notice} onClose={() => setNotice(null)} ref={noticeRef} /> : null}
      <ProfileStatusBanner restaurant={restaurant} editing={editing !== null} locked={locked} onResubmit={() => ask({ kind: "resubmit" })} />
      <CoverCard
        restaurant={restaurant}
        canEdit={canEdit}
        locked={locked}
        uploading={writing === "logo" || writing === "cover" ? writing : null}
        error={imageError}
        onSelect={changeImage}
        onReject={(_slot, message) => {
          clearMessages()
          setImageError(message)
        }}
        onDelete={(slot) => ask({ kind: "delete-image", slot })}
      />
      <div className="grid grid-cols-[minmax(0,2fr)_minmax(0,1fr)] items-start gap-6">
        <div className="flex min-w-0 flex-col gap-6">
          <InfoCard
            {...formProps("info")}
            onSave={(opened, info) => saveForm("info", "Đã lưu thông tin quán.", () => writer.saveInfo(opened, info))}
          />
          <DescriptionCard
            {...formProps("description")}
            onSave={(opened, text) => saveForm("description", "Đã lưu mô tả.", () => writer.saveDescription(opened, text))}
          />
        </div>
        <DocumentsCard
          restaurant={restaurant}
          locked={locked}
          error={documentError}
          onSelect={(type, file) => ask({ kind: "document", type, file })}
          onReject={(type, text) => {
            clearMessages()
            setDocumentError({ type, text })
          }}
        />
      </div>
      {request ? (
        <ConfirmDialog
          {...describeDialog(request, restaurant)}
          open={dialogOpen}
          onOpenChange={setDialogOpen}
          pending={writing === "dialog"}
          error={dialogError}
          onConfirm={() => {
            // Nút còn bấm được lúc hộp thoại đang mờ dần: đã đóng thì không gửi nữa.
            if (dialogOpen) confirm(request)
          }}
          onCloseAutoFocus={(event) => {
            if (!noticeRef.current) return
            event.preventDefault()
            noticeRef.current.focus()
          }}
        />
      ) : null}
    </section>
  )
}
