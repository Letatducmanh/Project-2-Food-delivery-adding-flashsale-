import { cn } from "@/lib/utils"

/** Nút chọn thẻ của trang danh sách, kèm số đếm khi đã biết. */
export function TabButton({ label, count, active, onClick }: { label: string; count?: number; active: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={cn(
        "flex h-10 items-center rounded-full border px-4 text-base leading-6 font-medium whitespace-nowrap tabular-nums transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-ring",
        active ? "border-action bg-action text-on-action" : "border-border bg-surface text-foreground hover:bg-background"
      )}
    >
      {count === undefined ? label : `${label} (${count})`}
    </button>
  )
}
