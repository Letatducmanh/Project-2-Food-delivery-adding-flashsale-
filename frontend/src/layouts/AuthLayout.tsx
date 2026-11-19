import { Link, Outlet } from "react-router"
import { NoticeBanner } from "@/components/NoticeBanner"
import { BRAND_NAME } from "@/lib/constants"

/** Khung xác thực: một cột ở giữa (≤420px), logo chữ, khối form viền mảnh không bóng. Form không dính đáy. */
export function AuthLayout() {
  return (
    <div data-scrollbar-gutter="stable" className="flex min-h-dvh flex-col items-center gap-6 px-4 pt-[14dvh] pb-8">
      <Link to="/" className="-my-1.5 inline-flex min-h-11 items-center rounded-control text-2xl leading-8 font-bold text-brand">
        {BRAND_NAME}
      </Link>
      <main className="flex w-full max-w-105 flex-col gap-4">
        <NoticeBanner />
        <div className="flex flex-col gap-6 rounded-card border border-border bg-surface p-4 sm:p-6">
          <Outlet />
        </div>
      </main>
    </div>
  )
}
