import type { LucideIcon } from "lucide-react"
import type { ReactNode } from "react"
import { cn } from "@/lib/utils"

export interface StatusCardProps {
  icon?: LucideIcon
  tone?: "neutral" | "success"
  title: string
  description?: ReactNode
  children?: ReactNode
}

/** Thẻ giữa trang cho trạng thái mua và giữ suất (ảnh 04, 05, 06). */
export function StatusCard({ icon: Icon, tone = "neutral", title, description, children }: StatusCardProps) {
  return (
    <section className="mx-auto my-6 flex w-full max-w-xl flex-col gap-6 rounded-card border border-border bg-surface p-8">
      <div className="flex flex-col items-center gap-2 text-center" aria-live="polite">
        {Icon ? (
          <span
            className={cn(
              "mb-3 inline-flex size-20 items-center justify-center rounded-full",
              tone === "success" ? "bg-tone-success text-tone-success-foreground" : "bg-muted text-foreground-muted"
            )}
          >
            <Icon className="size-10" aria-hidden="true" strokeWidth={1.75} />
          </span>
        ) : null}
        <h1 className="text-2xl leading-8 font-bold tracking-tight">{title}</h1>
        {description ? <div className="text-base leading-6 text-foreground-muted">{description}</div> : null}
      </div>
      {children}
    </section>
  )
}
