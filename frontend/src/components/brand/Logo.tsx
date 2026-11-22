import { Link } from "react-router"
import logoUrl from "@/assets/logo-xe-may.png"
import { BRAND_NAME } from "@/lib/constants"
import { cn } from "@/lib/utils"

/** Wordmark tách làm hai nửa: "Dish" màu chữ chính, "Dy" màu logo. Ghép lại phải đúng BRAND_NAME (có test). */
const WORDMARK_PARTS = ["Dish", "Dy"] as const

/**
 * - `lg`: chữ 24px, "Dy" tô màu logo (cho chỗ rộng rãi: trang xác thực, trang không có quyền).
 * - `sm`: chữ 20px (<24px), toàn bộ chữ màu chữ chính.
 * - `auto`: `sm` dưới 640px, `lg` từ 640px trở lên (cho thanh đầu trang, nơi điện thoại hẹp còn phải chứa nút bên phải).
 */
type LogoSize = "lg" | "sm" | "auto"

const TEXT_CLASS: Record<LogoSize, string> = {
  lg: "text-2xl leading-8",
  sm: "text-xl leading-7",
  auto: "text-xl leading-7 sm:text-2xl sm:leading-8",
}
const IMAGE_CLASS: Record<LogoSize, string> = {
  lg: "h-8 w-[42px]",
  sm: "h-6 w-8",
  auto: "h-6 w-8 sm:h-8 sm:w-[42px]",
}
// Màu cam CHỈ ở cỡ chữ ≥24px: #DF5900 trên nền trắng chỉ ~3,8:1.
const ACCENT_CLASS: Record<LogoSize, string | undefined> = {
  lg: "text-logo",
  sm: undefined,
  auto: "sm:text-logo",
}

/**
 * Logo dùng chung: hình xe máy giao hàng + wordmark, là liên kết về trang chủ.
 * Hình trang trí: alt rỗng và aria-hidden vì chữ bên cạnh đã nói tên. Kích thước đặt sẵn (width/height) để không giật bố cục.
 * Tên truy cập của liên kết: "DishDy, về trang chủ".
 */
export function Logo({ to = "/", size = "lg", className }: { to?: string; size?: LogoSize; className?: string }) {
  const large = size !== "sm"
  return (
    <Link
      to={to}
      aria-label={`${BRAND_NAME}, về trang chủ`}
      className={cn(
        "inline-flex min-h-11 shrink-0 items-center gap-2 rounded-control font-bold whitespace-nowrap text-foreground",
        TEXT_CLASS[size],
        className
      )}
    >
      <img
        src={logoUrl}
        width={large ? 42 : 32}
        height={large ? 32 : 24}
        alt=""
        aria-hidden="true"
        className={cn("shrink-0 object-contain", IMAGE_CLASS[size])}
      />
      <span aria-hidden="true">
        {WORDMARK_PARTS[0]}
        <span className={ACCENT_CLASS[size]}>{WORDMARK_PARTS[1]}</span>
      </span>
    </Link>
  )
}
