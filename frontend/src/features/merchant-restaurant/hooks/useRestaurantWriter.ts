import { useMutation } from "@tanstack/react-query"
import {
  deleteRestaurantImage,
  resubmitRestaurant,
  setDescription,
  setRestaurantImage,
  updateRestaurant,
  uploadDocument,
} from "@/features/merchant-restaurant/api/merchantRestaurantApi"
import type { DocumentType, ImageSlot, RestaurantInfoBody, RestaurantView } from "@/features/merchant-restaurant/api/types"
import { RESTAURANT_WRITES, useRestaurantCache } from "@/features/merchant-restaurant/hooks/useRestaurantCache"
import { useRestaurantImageCache } from "@/features/merchant-restaurant/hooks/useRestaurantImage"
import { infoOf, sameInfo, toDescription, versionToSend } from "@/features/merchant-restaurant/profileForm"
import { normalizeAxiosError, type ApiError } from "@/lib/errors"

export type WriteOutcome =
  | { ok: true }
  /** `latest`: hồ sơ vừa tải lại vì máy chủ báo trạng thái đã khác. */
  | { ok: false; error: ApiError; latest?: RestaurantView | null }

/** Các thao tác ghi của trang hồ sơ. Không ném lỗi, không tự gửi lại. */
export function useRestaurantWriter() {
  const cache = useRestaurantCache()
  const images = useRestaurantImageCache()
  // Chạy lần lượt với công tắc nhận đơn; `version` được đọc khi tới lượt.
  const { mutateAsync: inTurn } = useMutation({ scope: RESTAURANT_WRITES, mutationFn: (task: () => Promise<WriteOutcome>) => task() })

  async function attempt(request: () => Promise<unknown>): Promise<WriteOutcome> {
    await cache.cancelReads()
    try {
      await request()
      return { ok: true }
    } catch (raw) {
      const error = normalizeAxiosError(raw)
      if (error.status === 409) {
        try {
          return { ok: false, error, latest: await cache.reload() }
        } catch {
          // Tải lại không được: vẫn báo lỗi gốc.
        }
      }
      cache.refresh()
      return { ok: false, error }
    }
  }

  function currentVersion(): number {
    const restaurant = cache.latest()
    if (!restaurant) throw new Error("Chưa có hồ sơ quán để ghi")
    return restaurant.version
  }

  return {
    /** `opened`: hồ sơ lúc mở biểu mẫu. */
    saveInfo: (opened: RestaurantView, info: RestaurantInfoBody) =>
      inTurn(() =>
        attempt(async () => {
          const latest = cache.latest()
          // Lần gửi trước mất phản hồi nhưng máy chủ đã lưu: không còn gì để gửi.
          if (latest && sameInfo(info, latest)) return
          await cache.put(await updateRestaurant({ version: versionToSend(opened, latest, infoOf), ...info }))
        })
      ),

    saveDescription: (opened: RestaurantView, description: string) =>
      inTurn(() =>
        attempt(async () => {
          const latest = cache.latest()
          if (latest && toDescription(latest.description ?? "") === description) return
          await cache.put(await setDescription(versionToSend(opened, latest, (restaurant) => restaurant.description), description))
        })
      ),

    setImage: (slot: ImageSlot, file: File) =>
      inTurn(() =>
        attempt(async () => {
          const restaurant = await setRestaurantImage(slot, currentVersion(), file)
          await images.put(slot, file)
          await cache.put(restaurant)
        })
      ),

    deleteImage: (slot: ImageSlot) =>
      inTurn(() =>
        attempt(async () => {
          await cache.put(await deleteRestaurantImage(slot, currentVersion()))
          images.remove(slot)
        })
      ),

    resubmit: () => inTurn(() => attempt(async () => cache.put(await resubmitRestaurant(currentVersion())))),

    /** Nộp giấy không đụng `version` nên không giữ lượt lúc tải lên; tải lại hồ sơ thì cần lượt để không ghi đè lần ghi khác. */
    async uploadDocument(docType: DocumentType, file: File): Promise<WriteOutcome> {
      const [result] = await Promise.allSettled([uploadDocument(docType, file)])
      return inTurn(() =>
        attempt(async () => {
          if (result.status === "rejected") throw result.reason
          // Giấy đã nộp xong; tải lại chưa được thì để lượt tải sau.
          await cache.reload().catch(cache.refresh)
        })
      )
    },
  }
}
