import { useQuery } from "@tanstack/react-query"
import { getAdminDish, getAdminDishImage } from "@/features/admin-dishes/api/adminDishesApi"
import { adminDishKey } from "@/features/admin-dishes/hooks/adminDishKeys"
import { ADMIN_POLL_MS } from "@/features/admin-shared/hooks/useQueueList"
import { safeBlob } from "@/features/admin-restaurants/filePreview"
import { useAdmin } from "@/features/auth/hooks/useAdmin"

/**
 * Một món; `id` null → không gọi API. Hỏi lại định kỳ khi món đang chờ duyệt hoặc lần hỏi trước bị lỗi, tab ẩn thì ngừng.
 * `gcTime: 0`: mở lại thì đọc mới, không quyết định trên bản cũ.
 */
export function useAdminDish(id: number | null) {
  const { userId, isAdmin } = useAdmin()
  return useQuery({
    queryKey: adminDishKey(userId, id),
    queryFn: () => getAdminDish(id as number),
    enabled: isAdmin && id !== null,
    gcTime: 0,
    refetchInterval: ({ state }) => (state.data && (state.data.approvalStatus === "PENDING" || state.status === "error") ? ADMIN_POLL_MS : false),
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  })
}

/** Ảnh món. `submittedAt`: chủ quán chỉ đổi được ảnh bằng cách gửi lại, nên lần gửi mới là ảnh mới. Rời trang thì bỏ ngay. */
export function useAdminDishImage(id: number, submittedAt: string) {
  const { userId, isAdmin } = useAdmin()
  return useQuery({
    queryKey: ["admin-dish-image", userId, id, submittedAt],
    queryFn: async ({ signal }) => {
      const raw = await getAdminDishImage(id, signal)
      return safeBlob(raw, raw.type)
    },
    enabled: isAdmin,
    gcTime: 0,
    staleTime: Infinity,
  })
}
