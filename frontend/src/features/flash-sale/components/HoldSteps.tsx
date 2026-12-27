import { Check, Loader2 } from "lucide-react"
import { Fragment } from "react"
import { cn } from "@/lib/utils"

const STEPS = ["Giữ suất", "Tạo đơn", "Thanh toán"] as const

/** Ba bước của lượt giữ; màu theo `CheckoutSteps`. `busy`: bước hiện tại do hệ thống làm, khách chỉ chờ. */
export function HoldSteps({ current, busy = false }: { current: 2 | 3; busy?: boolean }) {
  return (
    <ol aria-label="Các bước mua Flash Sale" className="mx-auto flex w-full max-w-md items-start">
      {STEPS.map((label, index) => {
        const step = index + 1
        const done = step < current
        const active = step === current
        return (
          <Fragment key={label}>
            {index > 0 ? (
              <li aria-hidden="true" className={cn("mt-4 h-px flex-1", step <= current ? "bg-tone-success-foreground" : "bg-border")} />
            ) : null}
            <li className="flex w-24 flex-col items-center gap-2" aria-current={active ? "step" : undefined}>
              <span
                className={cn(
                  "inline-flex size-8 items-center justify-center rounded-full text-sm leading-5 font-semibold",
                  done && "bg-tone-success text-tone-success-foreground",
                  active && "bg-action text-on-action",
                  !done && !active && "bg-muted text-foreground-muted"
                )}
              >
                {done ? (
                  <Check className="size-5" aria-hidden="true" />
                ) : active && busy ? (
                  <Loader2 className="size-5 animate-spin" aria-hidden="true" />
                ) : (
                  step
                )}
              </span>
              <span className={cn("text-sm leading-5", active ? "font-semibold text-foreground" : "text-foreground-muted")}>
                {label}
                {done ? <span className="sr-only"> (đã xong)</span> : null}
              </span>
            </li>
          </Fragment>
        )
      })}
    </ol>
  )
}
