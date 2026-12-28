import type { ReactNode } from "react"
import { NavLink } from "react-router"
import { cn } from "@/lib/utils"

/** Mục điều hướng ở thanh trên của khu chủ quán và khu quản trị. */
export function HeaderNavLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <NavLink
      to={to}
      className={({ isActive }) =>
        cn(
          "-mb-px inline-flex items-center border-b-2 pt-0.5 text-base leading-6 font-medium whitespace-nowrap transition-colors focus-visible:outline-2 focus-visible:outline-ring",
          isActive ? "border-action text-action" : "border-transparent text-foreground-muted hover:text-foreground"
        )
      }
    >
      {children}
    </NavLink>
  )
}
