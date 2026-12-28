import type { RefundStatus } from "@/features/admin-refunds/api/types"
import { parsePageParam } from "@/features/admin-shared/adminParams"
import { pathOnly } from "@/features/auth/roles"

// Địa chỉ của trang hoàn tiền. Hàm thuần; giá trị sai → mặc định ("Chưa hoàn được", trang 1).

export interface RefundsPlace {
  status: RefundStatus
  /** Tính từ 1. */
  page: number
}

const BASE = "/quan-tri/hoan-tien"
/** Bộ lọc mặc định không ghi lên địa chỉ. */
const SLUGS: Record<RefundStatus, string | null> = { FAILED: null, PENDING: "dang-hoan", SUCCESS: "da-hoan" }
export const REFUND_STATUSES = Object.keys(SLUGS) as RefundStatus[]

export function parseRefundsPlace(search: URLSearchParams): RefundsPlace {
  const slug = search.get("trang-thai")
  const status = REFUND_STATUSES.find((value) => slug !== null && SLUGS[value] === slug) ?? "FAILED"
  return { status, page: parsePageParam(search.get("trang")) }
}

export function adminRefundsPath({ status = "FAILED", page = 1 }: Partial<RefundsPlace> = {}): string {
  const search = new URLSearchParams()
  const slug = SLUGS[status]
  if (slug) search.set("trang-thai", slug)
  if (page > 1) search.set("trang", String(page))
  return search.size > 0 ? `${BASE}?${search.toString()}` : BASE
}

export function isAdminRefundsList(pathname: string): boolean {
  return pathOnly(pathname) === BASE
}
