import { Check } from "lucide-react"
import { Fragment } from "react"
import { cn } from "@/lib/utils"

const STEPS = ["Giỏ hàng", "Đặt hàng"] as const

/** Chỉ dẫn "1 Giỏ hàng → 2 Đặt hàng" (ảnh 05, 06); bước đã xong có dấu `Check`. Không bấm được. */
export function CheckoutSteps({ current }: { current: 1 | 2 }) {
  return (
    <ol aria-label="Các bước đặt hàng" className="flex items-center gap-3 text-sm leading-5">
      {STEPS.map((label, index) => {
        const step = index + 1
        const done = step < current
        const active = step === current
        return (
          <Fragment key={label}>
            {index > 0 ? <li aria-hidden="true" className="h-px w-10 bg-border" /> : null}
            <li className="flex items-center gap-2" aria-current={active ? "step" : undefined}>
              <span
                className={cn(
                  "inline-flex size-6 items-center justify-center rounded-full text-xs leading-4 font-semibold",
                  done && "bg-tone-success text-tone-success-foreground",
                  active && "bg-action text-on-action",
                  !done && !active && "bg-muted text-foreground-muted"
                )}
              >
                {done ? <Check className="size-4" aria-hidden="true" /> : step}
              </span>
              <span className={cn(active ? "font-semibold text-foreground" : "text-foreground-muted")}>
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
