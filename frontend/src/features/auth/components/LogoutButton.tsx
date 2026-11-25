import { Button } from "@/components/ui/button"
import { useLogout } from "@/features/auth/hooks/useLogout"

/** Nút phụ "Đăng xuất" (viền, cao 44px). Khóa khi lệnh đăng xuất đang chạy để không gửi trùng. */
export function LogoutButton({ className }: { className?: string }) {
  const { logout, isLoggingOut } = useLogout()
  return (
    <Button type="button" variant="outline" className={className} disabled={isLoggingOut} onClick={() => void logout()}>
      Đăng xuất
    </Button>
  )
}
