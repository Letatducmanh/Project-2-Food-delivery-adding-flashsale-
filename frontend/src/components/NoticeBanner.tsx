import { CircleAlert, CircleCheck, Info, X } from "lucide-react"
import { useEffect, useRef } from "react"
import { useLocation } from "react-router"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { useSession } from "@/features/auth/hooks/useSession"
import { consumeNotice, type Notice } from "@/features/auth/session/sessionStore"

const VARIANT = { info: "default", success: "success", error: "destructive" } as const
const ICON = { info: Info, success: CircleCheck, error: CircleAlert } as const

/**
 * Hiển thị `notice` của kho phiên (hết hạn, khóa, đăng xuất chưa xác nhận…) ở đầu nội dung của khung hiện tại.
 * Hiển thị MỘT lần: xóa khi người dùng đóng, hoặc khi đã chuyển sang trang khác sau lúc hiển thị.
 * (Không xóa lúc gỡ thành phần, vì React StrictMode ở chế độ dev gỡ rồi gắn lại ngay lập tức.)
 */
export function NoticeBanner() {
  const { notice } = useSession()
  const location = useLocation()
  const shownAt = useRef<{ notice: Notice; key: string } | null>(null)

  useEffect(() => {
    if (!notice) {
      shownAt.current = null
      return
    }
    if (shownAt.current?.notice !== notice) {
      shownAt.current = { notice, key: location.key }
      return
    }
    if (shownAt.current.key !== location.key) consumeNotice()
  }, [notice, location.key])

  if (!notice) return null
  const Icon = ICON[notice.kind]
  return (
    <Alert variant={VARIANT[notice.kind]} className="pr-14">
      <Icon aria-hidden="true" />
      <AlertDescription className="text-pretty">{notice.text}</AlertDescription>
      <Button
        type="button"
        variant="ghost"
        size="icon"
        className="absolute top-0 right-0 text-current"
        aria-label="Đóng thông báo"
        onClick={() => consumeNotice()}
      >
        <X aria-hidden="true" />
      </Button>
    </Alert>
  )
}
