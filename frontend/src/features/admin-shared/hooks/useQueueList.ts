import { keepPreviousData, useQuery, type UseQueryResult } from "@tanstack/react-query"
import { useAdmin } from "@/features/auth/hooks/useAdmin"
import type { Page } from "@/features/restaurants/api/types"

export const ADMIN_POLL_MS = 15_000

export const ADMIN_PAGE_SIZE = 20
/** Chỉ cần tổng số. */
const COUNT_ONLY = 1

/** Một danh sách có phân trang của khu quản trị. */
export interface QueueList<T> {
  /** Tổng số dòng; chưa biết thì `undefined`. */
  count: number | undefined
  /** Trang đang xem; `undefined` khi chưa có hoặc chỉ mới có tổng số. */
  page: Page<T> | undefined
  /** Đang giữ tạm trang trước trong lúc tải trang mới. */
  isPlaceholder: boolean
  /** Lần hỏi gần nhất bị lỗi. */
  isError: boolean
  error: Error | null
  /** Đã từng lỗi kể từ khi mở trang này; giữ khối lỗi trong lúc tự hỏi lại, không nháy về khung xương. */
  hasFailed: boolean
  retry: () => void
}

export function toQueueList<T>(query: UseQueryResult<Page<T>>): QueueList<T> {
  return {
    count: query.data?.totalElements,
    page: query.data?.size === ADMIN_PAGE_SIZE ? query.data : undefined,
    isPlaceholder: query.isPlaceholderData,
    isError: query.isError,
    error: query.error,
    hasFailed: query.errorUpdateCount > 0,
    retry: () => void query.refetch(),
  }
}

const POLLING = { refetchIntervalInBackground: false, refetchOnWindowFocus: true, gcTime: 0 } as const

/**
 * Một hàng chờ, hỏi lại định kỳ, tab ẩn thì ngừng. `page`: trang đang đứng (từ 1), `null` khi chỉ cần tổng số. `gcTime: 0`:
 * đổi trang thì giữ con số vừa thấy cho tới khi có số mới, không quay về số cũ trong bản đệm.
 */
export function useQueueList<T>(queryKey: readonly unknown[], load: (page: number, size: number) => Promise<Page<T>>, page: number | null): QueueList<T> {
  const { isAdmin } = useAdmin()
  const current = page ?? 1
  const size = page === null ? COUNT_ONLY : ADMIN_PAGE_SIZE
  return toQueueList(
    useQuery({
      queryKey: [...queryKey, current, size],
      queryFn: () => load(current - 1, size),
      enabled: isAdmin,
      placeholderData: keepPreviousData,
      refetchInterval: ADMIN_POLL_MS,
      ...POLLING,
    })
  )
}

/**
 * Một trang của danh sách có bộ lọc. `prefix`: khóa gồm cả bộ lọc; chỉ giữ tạm trang trước của cùng bộ lọc. `poll`: hỏi lại
 * định kỳ, tab ẩn thì ngừng.
 */
export function useFilteredList<T>(
  prefix: readonly unknown[],
  load: (page: number, size: number) => Promise<Page<T>>,
  page: number,
  { enabled = true, poll = true }: { enabled?: boolean; poll?: boolean } = {}
): QueueList<T> {
  const { isAdmin } = useAdmin()
  return toQueueList(
    useQuery({
      queryKey: [...prefix, page],
      queryFn: () => load(page - 1, ADMIN_PAGE_SIZE),
      enabled: isAdmin && enabled,
      placeholderData: (previous, query) => (prefix.every((part, index) => query?.queryKey[index] === part) ? previous : undefined),
      refetchInterval: poll ? ADMIN_POLL_MS : false,
      ...POLLING,
    })
  )
}
