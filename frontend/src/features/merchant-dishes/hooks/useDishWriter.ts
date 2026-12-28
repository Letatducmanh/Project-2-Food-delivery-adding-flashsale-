import { useQueryClient } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { deleteDish, getMerchantDish, listMerchantDishes } from "@/features/merchant-dishes/api/merchantDishesApi"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { merchantDishesKey } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import type { Page } from "@/features/restaurants/api/types"
import { normalizeAxiosError } from "@/lib/errors"
import { fetchAllPages } from "@/lib/fetchAllPages"
import { cacheDelivered } from "@/lib/queryClient"

/**
 * Ghi món và giữ mọi bản đệm (trang danh sách, một món, toàn bộ món) khớp với phản hồi. Lượt đọc đang chạy bị hủy trước
 * khi gửi và một lần nữa khi có kết quả (nhịp hỏi có thể chen vào trong lúc gửi), để phản hồi cũ về muộn không ghi đè
 * `version` mới. Không tự gửi lại; lỗi thì ném ra cho nơi gọi.
 */
export function useDishWriter() {
  const { userId } = useMerchant()
  const queryClient = useQueryClient()
  const key = merchantDishesKey(userId)
  const cancelReads = () => queryClient.cancelQueries({ queryKey: key })

  /** `null`: món không còn. */
  function put(id: number, dish: MerchantDish | null) {
    const update = (items: MerchantDish[]) => items.flatMap((item) => (item.id !== id ? [item] : dish ? [dish] : []))
    queryClient.setQueriesData<Page<MerchantDish>>({ queryKey: [...key, "page"] }, (page) => page && { ...page, content: update(page.content) })
    queryClient.setQueryData<MerchantDish[]>([...key, "all"], (all) =>
      all && (dish && !all.some((item) => item.id === id) ? [...all, dish] : update(all))
    )
    if (dish) queryClient.setQueryData([...key, "dish", id], dish)
    else queryClient.removeQueries({ queryKey: [...key, "dish", id] })
  }

  return {
    async save(request: () => Promise<MerchantDish>): Promise<MerchantDish> {
      await cancelReads()
      try {
        const dish = await request()
        await cancelReads()
        put(dish.id, dish)
        await cacheDelivered()
        return dish
      } finally {
        void queryClient.invalidateQueries({ queryKey: key })
      }
    },

    /** Món đã bị xóa từ trước cũng là xong. */
    async remove(id: number): Promise<void> {
      await cancelReads()
      try {
        await deleteDish(id).catch((raw: unknown) => {
          if (normalizeAxiosError(raw).code !== "DISH_NOT_FOUND") throw raw
        })
        await cancelReads()
        put(id, null)
        await cacheDelivered()
      } finally {
        void queryClient.invalidateQueries({ queryKey: key })
      }
    },

    /** Bản mới nhất của một món, sau khi máy chủ báo món đã đổi ở nơi khác. */
    async reload(id: number): Promise<MerchantDish> {
      const dish = await getMerchantDish(id)
      await cancelReads()
      put(id, dish)
      return dish
    },

    /** Gọi thẳng, không qua lượt tải đang chạy: lượt đó có thể đã đọc trước khi máy chủ lưu. */
    async reloadAll(): Promise<MerchantDish[]> {
      const all = await fetchAllPages(listMerchantDishes)
      await queryClient.cancelQueries({ queryKey: [...key, "all"] })
      queryClient.setQueryData([...key, "all"], all)
      return all
    },
  }
}
