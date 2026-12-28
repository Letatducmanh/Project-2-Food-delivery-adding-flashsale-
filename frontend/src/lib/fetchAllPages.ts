import type { Page } from "@/features/restaurants/api/types"

/** Cỡ trang lớn nhất các service cho phép. */
const PAGE_SIZE = 100

/** Tải lần lượt tới trang cuối (`page` tính từ 0). Một trang lỗi thì cả lượt lỗi, không trả danh sách thiếu. */
export async function fetchAllPages<T>(load: (page: number, size: number) => Promise<Page<T>>): Promise<T[]> {
  const items: T[] = []
  for (let page = 0; ; page++) {
    const { content, totalPages } = await load(page, PAGE_SIZE)
    items.push(...content)
    if (page + 1 >= totalPages) return items
  }
}
