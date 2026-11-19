import type { ReactNode } from "react"
import { Link } from "react-router"
import { ErrorState } from "@/components/ErrorState"
import { PageSkeleton } from "@/components/PageSkeleton"
import { Skeleton } from "@/components/ui/skeleton"
import { BRAND_NAME } from "@/lib/constants"

const LOGO_CLASS = "inline-flex min-h-11 items-center rounded-control text-xl leading-7 font-bold whitespace-nowrap text-brand"

/**
 * Khung dùng khi đang khôi phục phiên hoặc khôi phục thất bại, TRƯỚC khi biết người dùng là ai nên chưa có khung thật.
 * Cùng kích thước với khung thật (thanh trên min-h-15, nội dung tối đa 6xl hoặc cột 420px) để trang không nhảy khi tải xong.
 * - `app`: cho khu cần đăng nhập (`RequireAuth`).
 * - `auth`: cho `/dang-nhap`, `/dang-ky`, `/dang-ky-doi-tac` (`GuestOnly`).
 */
export function RestoreFrame({ variant, children }: { variant: "app" | "auth"; children: ReactNode }) {
  if (variant === "auth") {
    return (
      <div data-scrollbar-gutter="stable" className="flex min-h-dvh flex-col items-center gap-6 px-4 pt-[14dvh] pb-8">
        <Link to="/" className="-my-1.5 inline-flex min-h-11 items-center rounded-control text-2xl leading-8 font-bold text-brand">
          {BRAND_NAME}
        </Link>
        <main className="flex w-full max-w-105 flex-col gap-4">
          <div className="flex flex-col gap-6 rounded-card border border-border bg-surface p-4 sm:p-6">{children}</div>
        </main>
      </div>
    )
  }
  return (
    <div className="flex min-h-dvh flex-col">
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex min-h-15 w-full max-w-6xl items-center justify-between gap-3 px-4 py-2 md:px-6">
          <Link to="/" className={`shrink-0 ${LOGO_CLASS}`}>
            {BRAND_NAME}
          </Link>
        </div>
      </header>
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col px-4 py-4 md:px-6 md:py-6">{children}</main>
    </div>
  )
}

/** Khung xương trong khung khôi phục. */
export function RestoringView({ variant }: { variant: "app" | "auth" }) {
  return (
    <RestoreFrame variant={variant}>
      {variant === "auth" ? (
        <div role="status" aria-busy="true" aria-label="Đang tải" className="flex flex-col gap-4">
          <Skeleton className="h-7 w-2/5" />
          <Skeleton className="h-11 w-full" />
          <Skeleton className="h-11 w-full" />
          <Skeleton className="h-12 w-full" />
        </div>
      ) : (
        <PageSkeleton className="p-0" />
      )}
    </RestoreFrame>
  )
}

/** Lỗi tạm thời khi khôi phục (mạng, 429, 5xx): phiên vẫn được giữ, có "Thử lại". */
export function RestoreFailedView({ variant, onRetry }: { variant: "app" | "auth"; onRetry: () => void }) {
  const stillSignedIn = variant === "app" ? "Bạn vẫn đang đăng nhập; thử lại sau ít phút." : "Thử lại sau ít phút."
  return (
    <RestoreFrame variant={variant}>
      <div className={variant === "app" ? "pt-6 md:pt-12" : undefined}>
        <ErrorState
          className={variant === "auth" ? "max-w-none p-0" : "mx-0 p-0"}
          title="Chưa khôi phục được phiên"
          message={`Do lỗi mạng hoặc hệ thống. ${stillSignedIn}`}
          onRetry={onRetry}
        />
      </div>
    </RestoreFrame>
  )
}
