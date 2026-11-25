import { Link } from "react-router"
import { RegisterForm } from "@/features/auth/components/RegisterForm"

const LINK_CLASS =
  "inline-flex min-h-11 items-center rounded-control font-medium text-action underline underline-offset-4 hover:text-action-hover"

/**
 * `/dang-ky-doi-tac`: tạo tài khoản chủ nhà hàng. CHỈ bước tài khoản; hồ sơ quán khai sau khi đăng nhập (FR-013),
 * nên không có ô hay bước giả cho tên quán, địa chỉ quán hay giấy tờ.
 */
export function RegisterPartnerPage() {
  return (
    <>
      <div className="flex flex-col gap-3">
        <h1 className="text-xl leading-7 font-semibold md:text-2xl md:leading-8">Đăng ký đối tác</h1>
        <p className="text-base leading-6 text-pretty text-foreground-muted">
          Bước này chỉ tạo tài khoản. Hồ sơ quán bạn khai sau khi đăng nhập.
        </p>
      </div>
      <RegisterForm variant="partner" />
      <div className="flex flex-col items-center border-t border-border pt-2 text-center text-base leading-6 text-foreground-muted">
        <p className="flex flex-wrap items-center justify-center gap-x-1">
          Đã có tài khoản?
          <Link to="/dang-nhap" className={LINK_CLASS}>
            Đăng nhập
          </Link>
        </p>
        <p className="flex flex-wrap items-center justify-center gap-x-1">
          Là khách hàng?
          <Link to="/dang-ky" className={LINK_CLASS}>
            Đăng ký tài khoản
          </Link>
        </p>
      </div>
    </>
  )
}
