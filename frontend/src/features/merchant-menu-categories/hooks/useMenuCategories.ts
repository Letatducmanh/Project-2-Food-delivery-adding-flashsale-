import { useQuery, useQueryClient } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { merchantDishesKey } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import {
  createMenuCategory,
  deleteMenuCategory,
  listMenuCategories,
  renameMenuCategory,
  reorderMenuCategories,
} from "@/features/merchant-menu-categories/api/menuCategoriesApi"
import type { MenuCategory } from "@/features/merchant-menu-categories/api/types"
import { normalizeAxiosError } from "@/lib/errors"
import { cacheDelivered } from "@/lib/queryClient"

function menuCategoriesKey(userId: number | null) {
  return ["merchant-menu-categories", userId] as const
}

/** Danh mục của quán, tải lại mỗi lần mở nơi dùng; không hỏi định kỳ. */
export function useMenuCategories() {
  const { userId, isMerchant } = useMerchant()
  return useQuery({ queryKey: menuCategoriesKey(userId), queryFn: listMenuCategories, enabled: isMerchant })
}

/**
 * Ghi danh mục. Lượt đọc đang chạy bị hủy như `useDishWriter`; lỗi thì đợi tải lại danh sách xong rồi mới ném ra, để câu báo
 * hiện cùng danh sách mới.
 */
export function useMenuCategoryWriter() {
  const { userId } = useMerchant()
  const queryClient = useQueryClient()
  const key = menuCategoriesKey(userId)
  const reload = () => queryClient.invalidateQueries({ queryKey: key })
  /** Món mang theo tên danh mục. */
  const reloadDishes = () => queryClient.invalidateQueries({ queryKey: merchantDishesKey(userId) })

  async function write<T>(request: () => Promise<T>, apply: (current: MenuCategory[], result: T) => MenuCategory[]): Promise<T> {
    await queryClient.cancelQueries({ queryKey: key })
    try {
      const result = await request()
      await queryClient.cancelQueries({ queryKey: key })
      queryClient.setQueryData<MenuCategory[]>(key, (current) => current && apply(current, result))
      void reload()
      await cacheDelivered()
      return result
    } catch (raw) {
      await reload()
      await cacheDelivered()
      throw raw
    }
  }

  return {
    create: (name: string) => write(() => createMenuCategory(name), (current, created) => [...current, created]),

    reorder: (ids: number[]) => write(() => reorderMenuCategories(ids), (_current, ordered) => ordered),

    async rename(id: number, name: string): Promise<void> {
      await write(() => renameMenuCategory(id, name), (current, renamed) => current.map((item) => (item.id === id ? renamed : item)))
      void reloadDishes()
    },

    /** Danh mục đã bị xóa từ trước cũng là xong. */
    async remove(id: number): Promise<void> {
      const request = () =>
        deleteMenuCategory(id).catch((raw: unknown) => {
          if (normalizeAxiosError(raw).code !== "CATEGORY_NOT_FOUND") throw raw
        })
      await write(request, (current) => current.filter((item) => item.id !== id))
      void reloadDishes()
    },
  }
}
