import type { RefundStatus, RefundView } from "@/features/admin-refunds/api/types"
import type { Page } from "@/features/restaurants/api/types"
import { http } from "@/lib/http"

// Lệnh hoàn tiền nhìn từ quản trị viên (specs/011-vnpay-hoan-tien-qua-han/contracts/payment-api.md mục 7).

const BASE = "/api/payment-service/admin/refunds"

/** Máy chủ chờ cổng thanh toán trả lời xong mới trả lời. */
const GATEWAY_TIMEOUT_MS = 60_000

/** Lệnh cũ trước. `page` tính từ 0. */
export async function listRefunds(status: RefundStatus, page: number, size: number): Promise<Page<RefundView>> {
  const { data } = await http.get<Page<RefundView>>(BASE, { params: { status, page, size } })
  return data
}

/** Gọi cổng thanh toán đúng một lần. Trả về được cũng chưa chắc đã hoàn: đọc `status`. */
export async function retryRefund(id: number): Promise<RefundView> {
  const { data } = await http.post<RefundView>(`${BASE}/${id}/retry`, undefined, { timeout: GATEWAY_TIMEOUT_MS })
  return data
}
