import { CircleAlert, CircleCheck, X } from "lucide-react"
import type { ReactNode, Ref } from "react"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"

export interface PageNotice {
  tone: "success" | "error"
  text: string
  /** Tên đứng đầu câu, khi cần nói rõ câu báo về cái nào. */
  subject?: string
  /** Liên kết hoặc nút đứng sau câu báo. */
  action?: ReactNode
}

export interface NoticeAlertProps {
  notice: PageNotice
  /** Có thì hiện nút đóng. */
  onClose?: () => void
  /** Để đưa con trỏ tới câu báo. */
  ref?: Ref<HTMLDivElement>
}

/** Câu báo kết quả ở đầu trang hoặc đầu biểu mẫu. */
export function NoticeAlert({ notice, onClose, ref }: NoticeAlertProps) {
  const Icon = notice.tone === "success" ? CircleCheck : CircleAlert
  return (
    <Alert
      ref={ref}
      tabIndex={-1}
      variant={notice.tone === "success" ? "success" : "destructive"}
      className={onClose ? "items-center gap-y-0 pr-14" : "items-center gap-y-0"}
    >
      <Icon aria-hidden="true" />
      <AlertDescription className="flex min-w-0 flex-wrap items-center gap-x-3 gap-y-1">
        <span className="min-w-0 break-words">
          {notice.subject ? <span className="font-semibold">{notice.subject}: </span> : null}
          {notice.text}
        </span>
        {notice.action}
      </AlertDescription>
      {onClose ? (
        <Button variant="ghost" size="icon" className="absolute top-0 right-0 text-current" aria-label="Đóng thông báo" onClick={onClose}>
          <X aria-hidden="true" />
        </Button>
      ) : null}
    </Alert>
  )
}
