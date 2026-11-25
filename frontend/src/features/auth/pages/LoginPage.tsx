import { CircleCheck } from "lucide-react"
import { Link } from "react-router"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { LoginForm } from "@/features/auth/components/LoginForm"
import { useRegisteredNotice } from "@/features/auth/hooks/useRegisteredNotice"

const LINK_CLASS =
  "inline-flex min-h-11 items-center rounded-control font-medium text-action underline underline-offset-4 hover:text-action-hover"

/**
 * `/dang-nhap`: một hành động chính (Đăng nhập), hai lối phụ sang đăng ký.
 * Sau đăng ký thành công (trạng thái điều hướng `registered`, đọc một lần): thông báo thành công,
 * email điền sẵn, con trỏ ở ô mật khẩu. Không tự đăng nhập; email không xuất hiện trên URL.
 */
export function LoginPage() {
  const registered = useRegisteredNotice()
  return (
    <>
      <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Đăng nhập</h1>
      {registered ? (
        <Alert variant="success">
          <CircleCheck aria-hidden="true" />
          <AlertDescription>Tạo tài khoản thành công, mời bạn đăng nhập</AlertDescription>
        </Alert>
      ) : null}
      <LoginForm prefillEmail={registered?.email} />
      <div className="flex flex-col items-center border-t border-border pt-2 text-center text-base leading-6 text-foreground-muted">
        <p className="flex flex-wrap items-center justify-center gap-x-1">
          Chưa có tài khoản?
          <Link to="/dang-ky" className={LINK_CLASS}>
            Đăng ký
          </Link>
        </p>
        <p className="flex flex-wrap items-center justify-center gap-x-1">
          Chủ nhà hàng?
          <Link to="/dang-ky-doi-tac" className={LINK_CLASS}>
            Đăng ký đối tác
          </Link>
        </p>
      </div>
    </>
  )
}
