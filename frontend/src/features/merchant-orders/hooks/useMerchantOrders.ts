import { keepPreviousData, useQuery } from "@tanstack/react-query"
import { useMerchant } from "@/features/auth/hooks/useMerchant"
import { getMerchantOrder, listMerchantOrders } from "@/features/merchant-orders/api/merchantOrdersApi"
import { merchantOrderKey, merchantOrderListKey } from "@/features/merchant-orders/hooks/merchantOrderKeys"
import type { MerchantOrdersTab } from "@/features/merchant-orders/merchantOrdersParams"
import { merchantOrderPollInterval } from "@/features/merchant-orders/pollInterval"
import { ORDER_POLL_MS } from "@/features/orders/pollInterval"

const PAGE_SIZE = 20

/** Một danh sách đơn của quán, `page` tính từ 1. Hỏi lại 5 giây một lần; tab ẩn thì ngừng, hiện lại thì hỏi ngay. */
export function useMerchantOrderList(tab: MerchantOrdersTab, page: number) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: merchantOrderListKey(userId, tab, page),
    queryFn: () => listMerchantOrders(tab, page - 1, PAGE_SIZE),
    enabled: isMerchant,
    placeholderData: keepPreviousData,
    refetchInterval: ORDER_POLL_MS,
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: true,
  })
}

/** Chi tiết đơn; hỏi lại theo `merchantOrderPollInterval`. `id` null (sai trên URL) → không gọi API. */
export function useMerchantOrder(id: number | null) {
  const { userId, isMerchant } = useMerchant()
  return useQuery({
    queryKey: merchantOrderKey(userId, id),
    queryFn: () => getMerchantOrder(id as number),
    enabled: isMerchant && id !== null,
    refetchInterval: (query) => merchantOrderPollInterval(query.state.data),
    refetchIntervalInBackground: false,
    refetchOnWindowFocus: (query) => merchantOrderPollInterval(query.state.data) !== false,
  })
}
