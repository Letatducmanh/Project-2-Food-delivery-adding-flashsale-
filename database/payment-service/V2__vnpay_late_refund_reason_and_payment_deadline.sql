-- =====================================================================
-- payment_db  ·  payment-service  ·  V2__vnpay_late_refund_reason_and_payment_deadline.sql
-- Tính năng 011 (VNPay, hoàn tiền, đơn quá hạn). Không sửa V1.
-- =====================================================================

-- 1) Lý do hoàn mới: tiền về muộn so với việc đơn đã hủy hoặc thất bại (FR-217)
ALTER TABLE refunds DROP CONSTRAINT ck_refunds_reason;
ALTER TABLE refunds ADD CONSTRAINT ck_refunds_reason
    CHECK (reason IN ('CUSTOMER_CANCELLED', 'RESTAURANT_REJECTED', 'CONFIRMATION_TIMEOUT', 'LATE_PAYMENT'));

COMMENT ON COLUMN refunds.reason IS
    'CUSTOMER_CANCELLED, RESTAURANT_REJECTED, CONFIRMATION_TIMEOUT (theo lý do của OrderCancelled khi payments đã PAID); '
    'LATE_PAYMENT: IPN thành công đến khi payments đã CANCELLED/FAILED, hoặc OrderCancelled lý do PAYMENT_TIMEOUT/PAYMENT_FAILED khi payments đã PAID';

-- 2) Hạn thanh toán của đơn, chép từ OrderCreated.paymentDeadline (FR-121, FR-122). NULL với đơn COD và với bản ghi CANCELLED
--    tạo từ OrderCancelled đến trước OrderCreated (FR-153)
ALTER TABLE payments ADD COLUMN payment_deadline TIMESTAMPTZ;

COMMENT ON COLUMN payments.payment_deadline IS
    'Hạn thanh toán VNPay của đơn (bản sao orders.payment_deadline từ OrderCreated); liên kết hết hạn đúng thời điểm này; NULL với COD';
