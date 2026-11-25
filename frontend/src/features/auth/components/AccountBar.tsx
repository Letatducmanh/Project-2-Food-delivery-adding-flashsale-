import { LogoutButton } from "@/features/auth/components/LogoutButton"
import { rolesLabel } from "@/features/auth/roles"
import type { SessionUser } from "@/features/auth/api/authApi"

/**
 * Khối tài khoản ở thanh trên của ba khung (khách hàng, chủ nhà hàng, quản trị): tên, vai trò, "Đăng xuất".
 * Màn hẹp (<640px): tên được xuống tối đa 2 dòng và ẩn dòng vai trò, để nút 117px không ép tên còn vài ký tự.
 * `showRole`: khung khách hàng chỉ hiện vai trò khi tài khoản có vai trò khác khách hàng.
 */
export function AccountBar({ user, showRole = true }: { user: SessionUser; showRole?: boolean }) {
  const role = rolesLabel(user.roles)
  return (
    <div className="flex min-w-0 items-center gap-3">
      <div className="flex min-w-0 flex-col items-end text-right">
        <p
          className="max-w-full text-sm leading-5 font-medium break-words line-clamp-2 sm:truncate sm:text-base sm:leading-6"
          title={user.fullName}
        >
          {user.fullName}
        </p>
        {showRole && role ? <p className="hidden text-sm leading-5 text-foreground-muted sm:block">{role}</p> : null}
      </div>
      <LogoutButton />
    </div>
  )
}
