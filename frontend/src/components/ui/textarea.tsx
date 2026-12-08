import * as React from "react"
import { cn } from "cn"

function Textarea({ className, ...props }: React.ComponentProps<"textarea">) {
  return (
    <textarea
      data-slot="textarea"
      className={cn(
        "flex min-h-24 w-full rounded-control border border-input bg-surface px-3 py-2 text-base leading-6 text-foreground transition-colors placeholder:text-placeholder disabled:cursor-not-allowed disabled:bg-muted disabled:text-foreground-muted aria-invalid:border-destructive focus-visible:outline-ring-field",
        className
      )}
      {...props}
    />
  )
}

export { Textarea }
