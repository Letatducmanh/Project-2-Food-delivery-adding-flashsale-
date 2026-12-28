import type { Page } from "@/features/restaurants/api/types"

/**
 * Trang danh sách sau khi một dòng đổi. `stays`: dòng mới còn khớp bộ lọc đang xem; không khớp thì rời danh sách. Dòng không có
 * trong trang thì trả nguyên trang cũ.
 */
export function withRow<T>(page: Page<T>, updated: T, sameRow: (row: T) => boolean, stays: boolean): Page<T> {
  if (!page.content.some(sameRow)) return page
  if (stays) return { ...page, content: page.content.map((row) => (sameRow(row) ? updated : row)) }
  const totalElements = page.totalElements - 1
  return { ...page, content: page.content.filter((row) => !sameRow(row)), totalElements, totalPages: Math.ceil(totalElements / page.size) }
}
