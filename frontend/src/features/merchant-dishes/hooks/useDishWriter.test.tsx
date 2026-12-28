import { notifyManager, QueryClientProvider, QueryObserver, type QueryClient } from "@tanstack/react-query"
import { cleanup, renderHook } from "@testing-library/react"
import { afterEach, beforeEach, describe, expect, it } from "vitest"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { useDishWriter } from "@/features/merchant-dishes/hooks/useDishWriter"
import { merchantDishesKey } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import { dish } from "@/features/merchant-flash-sale/testData"
import { http } from "@/lib/http"
import { createQueryClient } from "@/lib/queryClient"
import { advance, deferred, DISHES_URL, startMerchantSession, stopMerchantSession } from "@/test/merchantHarness"
import { createMockAdapter, type Reply } from "@/test/mockAdapter"

const KEY = merchantDishesKey(42)
const PAGE_1 = [...KEY, "page", 1]
const OLD = dish(31, { name: "Phở gà", version: 2, price: 45000 })
const SAVED: MerchantDish = { ...OLD, version: 3, price: 50000 }
const pageOf = (...content: MerchantDish[]) => ({ content, page: 0, size: 10, totalElements: content.length, totalPages: 1 })

let client: QueryClient

function writer() {
  return renderHook(() => useDishWriter(), {
    wrapper: ({ children }) => <QueryClientProvider client={client}>{children}</QueryClientProvider>,
  }).result.current
}

/** Lượt đọc trang 1 không còn nơi nào hiện (người dùng đã sang trang khác), nên không có lượt tải lại nào che lỗi. */
function startRead() {
  const { promise, resolve } = deferred<ReturnType<typeof pageOf>>()
  client.fetchQuery({ queryKey: PAGE_1, queryFn: () => promise }).catch(() => {})
  return resolve
}

beforeEach(() => {
  startMerchantSession()
  client = createQueryClient()
  client.setQueryData(PAGE_1, pageOf(OLD))
})
afterEach(() => {
  cleanup()
  stopMerchantSession()
})

describe("lượt đọc chạy cùng lúc với lượt ghi", () => {
  const LATE = pageOf({ ...OLD, name: "Bản về muộn" })

  it("lưu: lượt đọc có trước không chen vào lúc đang gửi", async () => {
    const release = startRead()
    void writer().save(() => new Promise(() => {}))
    await advance(20)
    release(LATE)
    await advance(20)
    expect(client.getQueryData(PAGE_1)).toEqual(pageOf(OLD))
  })

  it("lưu: lượt đọc bắt đầu trong lúc gửi, về sau kết quả, không ghi đè version mới", async () => {
    const request = deferred<MerchantDish>()
    void writer().save(() => request.promise)
    await advance(20)
    const release = startRead()
    await advance(20)
    request.resolve(SAVED)
    await advance(20)
    release(LATE)
    await advance(20)
    expect(client.getQueryData(PAGE_1)).toEqual(pageOf(SAVED))
  })

  it("xóa: cả hai loại lượt đọc đều không đưa món cũ trở lại", async () => {
    const deleted = deferred<Reply>()
    http.defaults.adapter = createMockAdapter([{ method: "DELETE", url: `${DISHES_URL}/31`, respond: () => deleted.promise }]).adapter
    const releaseFirst = startRead()
    void writer().remove(31)
    await advance(20)
    releaseFirst(LATE)
    await advance(20)
    expect(client.getQueryData(PAGE_1)).toEqual(pageOf(OLD))
    const releaseSecond = startRead()
    await advance(20)
    deleted.resolve({ status: 204 })
    await advance(20)
    releaseSecond(LATE)
    await advance(20)
    expect(client.getQueryData<typeof LATE>(PAGE_1)?.content).toEqual([])
  })
})

it("danh sách toàn bộ món theo kịp: thêm vào cuối, thay tại chỗ, bỏ món đã xóa", async () => {
  const ALL = [...KEY, "all"]
  const NEW = dish(77, { name: "Phở bò" })
  http.defaults.adapter = createMockAdapter([{ method: "DELETE", url: `${DISHES_URL}/31`, respond: { status: 204 } }]).adapter
  client.setQueryData(ALL, [OLD])
  const { save, remove } = writer()
  void save(async () => NEW)
  await advance(20)
  expect(client.getQueryData(ALL)).toEqual([OLD, NEW])
  void save(async () => SAVED)
  await advance(20)
  expect(client.getQueryData(ALL)).toEqual([SAVED, NEW])
  void remove(31)
  await advance(20)
  expect(client.getQueryData(ALL)).toEqual([NEW])
})

it("lưu xong thì nơi đang hiện món đã nhận bản mới, không còn khung hình nào giữ giá trị cũ", async () => {
  let shown: number | undefined
  let shownWhenDone: number | undefined
  const observer = new QueryObserver<MerchantDish>(client, { queryKey: [...KEY, "dish", 31], enabled: false })
  // Như `useQuery`: báo cho thành phần qua `batchCalls`, tức là ở lượt sau.
  const stop = observer.subscribe(
    notifyManager.batchCalls(() => {
      shown = observer.getCurrentResult().data?.version
    })
  )
  void writer()
    .save(async () => SAVED)
    .then(() => {
      shownWhenDone = shown
    })
  await advance(20)
  expect(shownWhenDone).toBe(3)
  stop()
})
