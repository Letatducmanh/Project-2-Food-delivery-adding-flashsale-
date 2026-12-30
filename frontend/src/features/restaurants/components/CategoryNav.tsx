import { useEffect, useState } from "react"
import type { MenuSection } from "@/features/restaurants/components/MenuSections"
import { cn } from "@/lib/utils"

/**
 * Cột danh mục bên trái trang quán (ảnh 03, D116): "{tên} ({số món})", bấm để cuộn tới mục;
 * mục đang xem được đánh dấu nhờ `IntersectionObserver` của trình duyệt (không thư viện). Dính khi cuộn.
 */
export function CategoryNav({ sections }: { sections: readonly MenuSection[] }) {
  const [activeId, setActiveId] = useState<string | null>(sections[0]?.domId ?? null)

  useEffect(() => {
    if (typeof IntersectionObserver === "undefined") return
    const elements = sections
      .map((section) => document.getElementById(section.domId))
      .filter((element): element is HTMLElement => element !== null)
    if (elements.length === 0) return
    const visible = new Set<string>()
    const lastId = sections[sections.length - 1]!.domId
    // Mục cuối ngắn không bao giờ lên tới đầu vùng đọc: đã cuộn tới đáy trang thì mục cuối là mục đang xem.
    // Phải đã cuộn: trang ngắn không cuộn được luôn "ở đáy" nhưng vẫn đang xem từ mục đầu.
    const atBottom = () =>
      window.scrollY > 0 && window.innerHeight + window.scrollY >= document.documentElement.scrollHeight - 2
    const update = () => {
      if (atBottom()) {
        setActiveId(lastId)
        return
      }
      // Mục đầu tiên (theo thứ tự thực đơn) đang nằm trong vùng đọc là mục đang xem.
      const first = sections.find((section) => visible.has(section.domId))
      if (first) setActiveId(first.domId)
      // Không mục nào trong vùng đọc mà mục đầu còn ở phía dưới: đang ở đầu trang.
      else if (elements[0]!.getBoundingClientRect().top > 0) setActiveId(elements[0]!.id)
    }
    const observer = new IntersectionObserver(
      (entries) => {
        for (const entry of entries) {
          if (entry.isIntersecting) visible.add(entry.target.id)
          else visible.delete(entry.target.id)
        }
        update()
      },
      { rootMargin: "-16px 0px -55% 0px" }
    )
    for (const element of elements) observer.observe(element)
    window.addEventListener("scroll", update, { passive: true })
    return () => {
      observer.disconnect()
      window.removeEventListener("scroll", update)
    }
  }, [sections])

  return (
    <nav aria-label="Danh mục món" className="sticky top-4 rounded-card border border-border bg-surface p-2">
      <ul className="flex flex-col gap-0.5">
        {sections.map((section) => {
          const active = section.domId === activeId
          return (
            <li key={section.domId}>
              <a
                href={`#${section.domId}`}
                aria-current={active ? "true" : undefined}
                onClick={(event) => {
                  event.preventDefault()
                  document.getElementById(section.domId)?.scrollIntoView({ behavior: "smooth", block: "start" })
                  setActiveId(section.domId)
                }}
                className={cn(
                  "flex min-h-10 items-center rounded-control px-3 py-2 text-sm leading-5 transition-colors focus-visible:outline-2 focus-visible:outline-ring",
                  active
                    ? "bg-action-tint font-semibold text-action-hover"
                    : "text-foreground hover:bg-background"
                )}
              >
                <span className="min-w-0 break-words">
                  {section.title} <span className="tabular-nums">({section.dishes.length})</span>
                </span>
              </a>
            </li>
          )
        })}
      </ul>
    </nav>
  )
}
