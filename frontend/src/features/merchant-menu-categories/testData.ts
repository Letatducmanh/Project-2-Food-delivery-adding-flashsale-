import type { MenuCategory } from "@/features/merchant-menu-categories/api/types"

// Dữ liệu dựng test của khu danh mục món (không dùng trong mã chạy thật).

export function categories(...names: string[]): MenuCategory[] {
  return names.map((name, index) => ({ id: index + 1, name, displayOrder: index }))
}
