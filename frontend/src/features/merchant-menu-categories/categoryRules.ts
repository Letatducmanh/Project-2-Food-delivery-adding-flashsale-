const NAME_MAX = 100

export type MoveDirection = "up" | "down"

/** Toàn bộ mã theo thứ tự mới sau khi chuyển một bậc; đã ở mép hoặc mã lạ → `null`. */
export function movedCategoryIds(ids: readonly number[], id: number, direction: MoveDirection): number[] | null {
  const from = ids.indexOf(id)
  const to = direction === "up" ? from - 1 : from + 1
  if (from === -1 || to < 0 || to >= ids.length) return null
  const next = [...ids]
  next[from] = ids[to]
  next[to] = id
  return next
}

/** Lỗi của tên danh mục, đếm như máy chủ (bỏ khoảng trắng hai đầu, gộp NFC, đếm điểm mã). */
export function categoryNameError(raw: string): string | undefined {
  const length = [...raw.trim().normalize("NFC")].length
  if (length === 0) return "Nhập tên danh mục"
  return length > NAME_MAX ? `Tên danh mục tối đa ${NAME_MAX} ký tự` : undefined
}
