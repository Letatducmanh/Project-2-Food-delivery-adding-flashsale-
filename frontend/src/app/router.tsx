import { createBrowserRouter, type RouteObject } from "react-router"
import { StageAPlaceholder } from "@/app/StageAPlaceholder"
import { PageSkeleton } from "@/components/PageSkeleton"

// Giai đoạn A: chỉ có khung chờ `/` (mảng route rỗng làm React Router báo lỗi, trang trắng) và trang dev.
const routes: RouteObject[] = [{ path: "/", Component: StageAPlaceholder }]

// Trang dev CHỈ được đăng ký khi chạy `npm run dev`. Ở `npm run build`, Vite thay `import.meta.env.DEV` bằng `false`
// nên nhánh này (kể cả import động bên trong) bị loại khỏi bản phát hành.
if (import.meta.env.DEV) {
  routes.push({
    path: "/dev/thanh-phan",
    lazy: async () => {
      const module = await import("@/dev/DevComponentsPage")
      return { Component: module.default }
    },
    HydrateFallback: PageSkeleton,
  })
}

export const router = createBrowserRouter(routes)
