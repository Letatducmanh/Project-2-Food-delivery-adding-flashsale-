import { Link } from "react-router"
import { useSession } from "@/features/auth/hooks/useSession"
import { BRAND_NAME, FOOTER_YEAR } from "@/lib/constants"

/**
 * Chân trang của khung khách hàng (D98, FR-003). Liên kết "Đăng ký đối tác" chuyển từ trang chủ cũ xuống đây,
 * chỉ hiện khi chưa đăng nhập.
 */
export function CustomerFooter() {
  const { status } = useSession()
  const signedOut = status === "anonymous" || status === "restore-failed"
  return (
    <footer className="border-t border-border bg-surface">
      <div className="mx-auto flex w-full max-w-6xl items-center justify-between gap-4 px-6 py-4 text-sm leading-5 text-foreground-muted">
        <p>
          © {FOOTER_YEAR} {BRAND_NAME} · Đồ án 2 · Thanh toán khi nhận hàng (COD)
        </p>
        {signedOut ? (
          <Link
            to="/dang-ky-doi-tac"
            className="font-medium text-action underline-offset-4 hover:text-action-hover hover:underline"
          >
            Đăng ký đối tác
          </Link>
        ) : null}
      </div>
    </footer>
  )
}
