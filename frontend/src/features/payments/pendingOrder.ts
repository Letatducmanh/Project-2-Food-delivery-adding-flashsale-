// Mã đơn đang chờ kết quả thanh toán (specs/012-giao-dien-thanh-toan/research.md D171, FR-516).
// Đây là NƠI DUY NHẤT của giao diện thanh toán dùng bộ nhớ phiên của trình duyệt. Giá trị chỉ là chuỗi chữ số của mã
// đơn; không bao giờ ghi liên kết thanh toán, số tiền hay tên quán.

export const PENDING_ORDER_KEY = "giaodoan.payment.pendingOrder.v1"

const ORDER_ID_PATTERN = /^[1-9]\d{0,15}$/

/** Ghi mã đơn ngay trước khi chuyển sang cổng thanh toán; ghi đè giá trị cũ. Lỗi truy cập thì bỏ qua (vẫn chuyển cổng). */
export function rememberPendingOrder(orderId: number): void {
  const text = String(orderId)
  if (!Number.isSafeInteger(orderId) || !ORDER_ID_PATTERN.test(text)) return
  try {
    window.sessionStorage.setItem(PENDING_ORDER_KEY, text)
  } catch {
    // Chế độ riêng tư chặn bộ nhớ phiên: khách rơi về "Đơn của tôi" khi quay lại.
  }
}

/** Đọc mã đơn đã nhớ và kiểm lại; hỏng, lạ hoặc không đọc được thì `null`. */
export function readPendingOrder(): number | null {
  try {
    const raw = window.sessionStorage.getItem(PENDING_ORDER_KEY)
    if (raw === null || !ORDER_ID_PATTERN.test(raw)) return null
    const id = Number(raw)
    return Number.isSafeInteger(id) ? id : null
  } catch {
    return null
  }
}
