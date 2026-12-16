// Chuyển cả trang sang liên kết thanh toán (specs/012-giao-dien-thanh-toan/research.md D170).
// Không dùng `window.open` hay `navigate()` của router, để liên kết không vào lịch sử hay vị trí của ứng dụng.

export const gatewayNavigator = {
  /** Bước chuyển trang thật; thay thế được trong test. */
  assign(url: string): void {
    window.location.assign(url)
  },

  /** Chỉ cho `https:` hoặc `http:`; khác thì ném lỗi và không chuyển. Thông báo lỗi không chứa liên kết. */
  go(url: string): void {
    let protocol: string
    try {
      protocol = new URL(url).protocol
    } catch {
      throw new Error("Liên kết thanh toán không hợp lệ")
    }
    if (protocol !== "https:" && protocol !== "http:") {
      throw new Error("Liên kết thanh toán không hợp lệ")
    }
    gatewayNavigator.assign(url)
  },
}
