import { Outlet } from "react-router"
import { Logo } from "@/components/brand/Logo"
import { NoticeBanner } from "@/components/NoticeBanner"

/** Khung xác thực: một cột ở giữa (≤420px), logo, khối form viền mảnh không bóng. Form không dính đáy. */
export function AuthLayout() {
  return (
    <div data-scrollbar-gutter="stable" className="flex min-h-dvh flex-col items-center gap-6 px-4 pt-[14dvh] pb-8">
      <Logo className="-my-1.5" />
      <main className="flex w-full max-w-105 flex-col gap-4">
        <NoticeBanner />
        <div className="flex flex-col gap-6 rounded-card border border-border bg-surface p-4 sm:p-6">
          <Outlet />
        </div>
      </main>
    </div>
  )
}
