import { ChevronLeft } from "lucide-react"
import type { ReactNode } from "react"
import { Link } from "react-router"

// Mảnh nhỏ dùng chung của các trang chi tiết trong khu quản trị.

export function BackLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <Link
      to={to}
      className="inline-flex items-center gap-1.5 self-start text-base leading-6 text-foreground-muted hover:text-foreground hover:underline"
    >
      <ChevronLeft className="size-5" aria-hidden="true" />
      {children}
    </Link>
  )
}

/** Một dòng nhãn và giá trị trong `<dl>`. */
export function Info({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex flex-col gap-0.5 text-base leading-6">
      <dt className="text-sm leading-5 text-foreground-muted">{label}</dt>
      <dd className="wrap-anywhere">{children}</dd>
    </div>
  )
}
