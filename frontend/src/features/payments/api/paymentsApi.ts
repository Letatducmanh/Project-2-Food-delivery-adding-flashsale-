import { http } from "@/lib/http"
import type {
  MockOutcome,
  MockResultResponse,
  PaymentLinkResponse,
  PaymentResponse,
} from "@/features/payments/api/types"

// payment-service qua Gateway (specs/011 contracts/payment-api.md; 012 contracts/payment-api-delta.md).
// Đi qua instance Axios duy nhất. Không ghi log, không biến đổi phản hồi tùy biến: liên kết thanh toán chỉ trả về
// cho người gọi (D170).

const BASE = "/api/payment-service/payments/orders"

/** `POST /payments/orders/{id}/payment-link`: `201` có liên kết mới; `200` `PREPARING` khi chưa có bản ghi. */
export async function createPaymentLink(orderId: number): Promise<PaymentLinkResponse> {
  const { data } = await http.post<PaymentLinkResponse>(`${BASE}/${orderId}/payment-link`)
  return data
}

/** `GET /payments/orders/{id}`: chỉ đọc; `404 PAYMENT_NOT_FOUND` cả khi đơn của người khác. */
export async function getPayment(orderId: number): Promise<PaymentResponse> {
  const { data } = await http.get<PaymentResponse>(`${BASE}/${orderId}`)
  return data
}

/** `POST /payments/orders/{id}/mock-result`: chỉ có khi payment-service chạy chế độ Mock; ngược lại `404 NOT_FOUND`. */
export async function mockCompletePayment(orderId: number, outcome: MockOutcome): Promise<MockResultResponse> {
  const { data } = await http.post<MockResultResponse>(`${BASE}/${orderId}/mock-result`, { outcome })
  return data
}
