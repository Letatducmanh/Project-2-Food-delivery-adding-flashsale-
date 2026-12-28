import { notifyManager, QueryClient } from "@tanstack/react-query"

/** Cấu hình React Query của cả ứng dụng; test dựng trang cũng dùng hàm này để chạy đúng cấu hình thật. */
export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: false, refetchOnWindowFocus: false },
      // Mutation (đăng nhập, đăng ký) không tự thử lại: gửi lại đăng nhập là việc của người dùng.
      // `networkMode` mặc định tạm dừng mutation khi trình duyệt ngoại tuyến rồi tự gửi khi có mạng lại: người dùng không
      // thấy lỗi, không hủy được, mà thao tác vẫn xảy ra. "always" thì gửi ngay và báo lỗi mạng.
      mutations: { retry: false, networkMode: "always" },
    },
  })
}

/**
 * Chờ các thành phần nhận dữ liệu vừa ghi vào bộ nhớ đệm (TanStack Query báo cho chúng ở lượt sau). Không chờ thì có một
 * khung hình đã hết "đang gửi" mà màn hình còn giá trị cũ.
 */
export function cacheDelivered(): Promise<void> {
  return new Promise((resolve) => notifyManager.schedule(resolve))
}
