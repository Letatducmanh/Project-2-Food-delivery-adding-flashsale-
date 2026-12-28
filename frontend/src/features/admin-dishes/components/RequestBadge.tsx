import { Badge } from "@/components/ui/badge"
import type { DishRequestType } from "@/features/admin-dishes/api/types"
import { REQUEST_LABELS } from "@/features/admin-dishes/dishReviewText"

export function RequestBadge({ type }: { type: DishRequestType }) {
  return <Badge tone={type === "NEW" ? "info-light" : "neutral"}>{REQUEST_LABELS[type]}</Badge>
}
