import { describe, expect, it } from "vitest"
import type { Page } from "@/features/restaurants/api/types"
import { fetchAllPages } from "@/lib/fetchAllPages"

const ALL = Array.from({ length: 250 }, (_, index) => index + 1)

function server(items: number[], failAt?: number) {
  const asked: Array<[number, number]> = []
  const load = async (page: number, size: number): Promise<Page<number>> => {
    asked.push([page, size])
    if (page === failAt) throw new Error("hỏng")
    return {
      content: items.slice(page * size, (page + 1) * size),
      page,
      size,
      totalElements: items.length,
      totalPages: Math.ceil(items.length / size),
    }
  }
  return { asked, load }
}

describe("fetchAllPages", () => {
  it("250 mục: ba yêu cầu cỡ 100, đủ và đúng thứ tự", async () => {
    const { asked, load } = server(ALL)
    expect(await fetchAllPages(load)).toEqual(ALL)
    expect(asked).toEqual([[0, 100], [1, 100], [2, 100]])
  })

  it("đúng 100 mục hoặc không có mục nào: một yêu cầu", async () => {
    const full = server(ALL.slice(0, 100))
    expect(await fetchAllPages(full.load)).toHaveLength(100)
    expect(full.asked).toHaveLength(1)
    const none = server([])
    expect(await fetchAllPages(none.load)).toEqual([])
    expect(none.asked).toHaveLength(1)
  })

  it("trang giữa lỗi: cả lượt lỗi, không trả danh sách thiếu", async () => {
    const { asked, load } = server(ALL, 1)
    await expect(fetchAllPages(load)).rejects.toThrow("hỏng")
    expect(asked).toHaveLength(2)
  })
})
