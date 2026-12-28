import { QueryClientProvider, type QueryClient } from "@tanstack/react-query"
import { cleanup, renderHook } from "@testing-library/react"
import { afterEach, beforeEach, expect, it } from "vitest"
import type { MenuCategory } from "@/features/merchant-menu-categories/api/types"
import { useMenuCategoryWriter } from "@/features/merchant-menu-categories/hooks/useMenuCategories"
import { categories } from "@/features/merchant-menu-categories/testData"
import { http } from "@/lib/http"
import { createQueryClient } from "@/lib/queryClient"
import { advance, CATEGORIES_URL, deferred, startMerchantSession, stopMerchantSession } from "@/test/merchantHarness"
import { createMockAdapter, type Reply } from "@/test/mockAdapter"

const KEY = ["merchant-menu-categories", 42]
const MENU = categories("Cơm niêu", "Món thêm")
const LATE = categories("Bản về muộn")
const CREATED: MenuCategory = { id: 9, name: "Đồ uống", displayOrder: 2 }

let client: QueryClient

/** Lượt đọc không còn nơi nào hiện, nên không có lượt tải lại nào che lỗi. */
function startRead() {
  const { promise, resolve } = deferred<MenuCategory[]>()
  client.fetchQuery({ queryKey: KEY, queryFn: () => promise }).catch(() => {})
  return resolve
}

beforeEach(() => {
  startMerchantSession()
  client = createQueryClient()
  client.setQueryData(KEY, MENU)
})
afterEach(() => {
  cleanup()
  stopMerchantSession()
})

it("lượt đọc chạy cùng lúc với lượt ghi không chen vào và không ghi đè kết quả", async () => {
  const created = deferred<Reply>()
  http.defaults.adapter = createMockAdapter([{ method: "POST", url: CATEGORIES_URL, respond: () => created.promise }]).adapter
  const { result } = renderHook(() => useMenuCategoryWriter(), {
    wrapper: ({ children }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>,
  })
  const releaseFirst = startRead()
  void result.current.create("Đồ uống")
  await advance(20)
  releaseFirst(LATE)
  await advance(20)
  expect(client.getQueryData(KEY)).toEqual(MENU)

  const releaseSecond = startRead()
  await advance(20)
  created.resolve({ status: 201, data: CREATED })
  await advance(20)
  releaseSecond(LATE)
  await advance(20)
  expect(client.getQueryData(KEY)).toEqual([...MENU, CREATED])
})
