import { createBrowserRouter, Navigate, type RouteObject } from "react-router"
import { GuestOnly } from "@/app/guards/GuestOnly"
import { RequireAuth } from "@/app/guards/RequireAuth"
import { RequireRole } from "@/app/guards/RequireRole"
import { NotFoundPage } from "@/app/pages/NotFoundPage"
import { RouteErrorPage } from "@/app/pages/RouteErrorPage"
import { PageSkeleton } from "@/components/PageSkeleton"
import { AdminDishesPage } from "@/features/admin-dishes/pages/AdminDishesPage"
import { AdminDishPage } from "@/features/admin-dishes/pages/AdminDishPage"
import { AdminSessionPage } from "@/features/admin-flash-sale/pages/AdminSessionPage"
import { AdminSessionsPage } from "@/features/admin-flash-sale/pages/AdminSessionsPage"
import { AdminRefundsPage } from "@/features/admin-refunds/pages/AdminRefundsPage"
import { AdminRestaurantPage } from "@/features/admin-restaurants/pages/AdminRestaurantPage"
import { AdminRestaurantsPage } from "@/features/admin-restaurants/pages/AdminRestaurantsPage"
import { LoginPage } from "@/features/auth/pages/LoginPage"
import { RegisterPartnerPage } from "@/features/auth/pages/RegisterPartnerPage"
import { RegisterCustomerPage } from "@/features/auth/pages/RegisterCustomerPage"
import { CartPage } from "@/features/cart/pages/CartPage"
import { FlashSalePage } from "@/features/flash-sale/pages/FlashSalePage"
import { PurchasePage } from "@/features/flash-sale/pages/PurchasePage"
import { ReservationPage } from "@/features/flash-sale/pages/ReservationPage"
import { AddDishPage } from "@/features/merchant-dishes/pages/AddDishPage"
import { EditDishPage } from "@/features/merchant-dishes/pages/EditDishPage"
import { MerchantDishesPage } from "@/features/merchant-dishes/pages/MerchantDishesPage"
import { MerchantFlashSalePage } from "@/features/merchant-flash-sale/pages/MerchantFlashSalePage"
import { RegisterDishPage } from "@/features/merchant-flash-sale/pages/RegisterDishPage"
import { MerchantOrderPage } from "@/features/merchant-orders/pages/MerchantOrderPage"
import { MerchantOrdersPage } from "@/features/merchant-orders/pages/MerchantOrdersPage"
import { MerchantProfilePage } from "@/features/merchant-restaurant/pages/MerchantProfilePage"
import { CheckoutPage } from "@/features/orders/pages/CheckoutPage"
import { OrderDetailPage } from "@/features/orders/pages/OrderDetailPage"
import { OrdersPage } from "@/features/orders/pages/OrdersPage"
import { MockGatewayPage } from "@/features/payments/pages/MockGatewayPage"
import { PaymentResultPage } from "@/features/payments/pages/PaymentResultPage"
import { HomePage } from "@/features/restaurants/pages/HomePage"
import { RestaurantPage } from "@/features/restaurants/pages/RestaurantPage"
import { SearchPage } from "@/features/restaurants/pages/SearchPage"
import { AdminLayout } from "@/layouts/AdminLayout"
import { AuthLayout } from "@/layouts/AuthLayout"
import { CustomerLayout } from "@/layouts/CustomerLayout"
import { MerchantLayout } from "@/layouts/MerchantLayout"

// Bảng đường dẫn: specs/003-giao-dien-xac-thuc/contracts/ui-routes.md và phần thêm của 009
// (specs/009-giao-dien-dat-hang-cod/contracts/ui-routes-delta.md). Không thêm đường nào ngoài hai bảng đó
// (ngoài đường dev bên dưới).
// "Không có quyền" không có đường riêng: RequireRole hiện nó ngay tại đường đang mở.
const routes: RouteObject[] = [
  {
    errorElement: <RouteErrorPage />,
    children: [
      // Công khai: trang chủ, tìm kiếm, chi tiết quán, Flash Sale và mọi đường không khớp (404).
      {
        Component: CustomerLayout,
        children: [
          { index: true, Component: HomePage },
          { path: "tim-kiem", Component: SearchPage },
          { path: "quan/:id", Component: RestaurantPage },
          // 016: danh sách phiên Flash Sale
          { path: "flash-sale", Component: FlashSalePage },
          { path: "*", Component: NotFoundPage },
        ],
      },
      // Khu khách hàng (009): RequireAuth rồi RequireRole CUSTOMER, khung khách hàng nằm bên trong
      // (cùng mẫu với /nha-hang, vì khung chờ khôi phục phiên tự có thanh trên).
      {
        element: <RequireAuth />,
        children: [
          {
            element: <RequireRole role="CUSTOMER" />,
            children: [
              {
                Component: CustomerLayout,
                children: [
                  { path: "gio-hang", Component: CartPage },
                  { path: "thanh-toan", Component: CheckoutPage },
                  // 012: kết quả thanh toán và cổng giả lập (cùng khu khách hàng, contracts/ui-routes-delta.md)
                  { path: "thanh-toan/ket-qua", Component: PaymentResultPage },
                  { path: "thanh-toan/cong-gia-lap", Component: MockGatewayPage },
                  { path: "don-hang", Component: OrdersPage },
                  { path: "don-hang/:id", Component: OrderDetailPage },
                  // 016: mua một món Flash Sale và theo dõi lượt giữ suất
                  { path: "flash-sale/mua/:itemId", Component: PurchasePage },
                  { path: "flash-sale/giu-suat/:reservationId", Component: ReservationPage },
                ],
              },
            ],
          },
        ],
      },
      // Chỉ khách: đã đăng nhập thì chuyển về khu mặc định.
      {
        Component: GuestOnly,
        children: [
          {
            Component: AuthLayout,
            children: [
              { path: "dang-nhap", Component: LoginPage },
              { path: "dang-ky", Component: RegisterCustomerPage },
              { path: "dang-ky-doi-tac", Component: RegisterPartnerPage },
            ],
          },
        ],
      },
      // Khu chủ nhà hàng: RequireAuth rồi RequireRole. 017 thêm trang đơn hàng, món ăn và Flash Sale của quán; hồ sơ quán còn giữ chỗ.
      {
        path: "nha-hang",
        element: <RequireAuth />,
        children: [
          {
            element: <RequireRole role="MERCHANT" />,
            children: [
              {
                Component: MerchantLayout,
                children: [
                  { index: true, element: <Navigate to="/nha-hang/don-hang" replace /> },
                  { path: "don-hang", Component: MerchantOrdersPage },
                  { path: "don-hang/:id", Component: MerchantOrderPage },
                  { path: "mon-an", Component: MerchantDishesPage },
                  { path: "mon-an/them", Component: AddDishPage },
                  { path: "mon-an/:id/sua", Component: EditDishPage },
                  { path: "flash-sale", Component: MerchantFlashSalePage },
                  { path: "flash-sale/dang-ky/:sessionId", Component: RegisterDishPage },
                  { path: "ho-so", Component: MerchantProfilePage },
                  { path: "*", Component: NotFoundPage },
                ],
              },
            ],
          },
        ],
      },
      // Khu quản trị (018): duyệt nhà hàng và giấy tờ. `tong-quan` là đường cũ của trang giữ chỗ.
      {
        path: "quan-tri",
        element: <RequireAuth />,
        children: [
          {
            element: <RequireRole role="ADMIN" />,
            children: [
              {
                Component: AdminLayout,
                children: [
                  { index: true, element: <Navigate to="/quan-tri/nha-hang" replace /> },
                  { path: "tong-quan", element: <Navigate to="/quan-tri/nha-hang" replace /> },
                  { path: "nha-hang", Component: AdminRestaurantsPage },
                  { path: "nha-hang/:id", Component: AdminRestaurantPage },
                  { path: "mon-an", Component: AdminDishesPage },
                  { path: "mon-an/:id", Component: AdminDishPage },
                  { path: "flash-sale", Component: AdminSessionsPage },
                  { path: "flash-sale/:id", Component: AdminSessionPage },
                  { path: "hoan-tien", Component: AdminRefundsPage },
                  { path: "*", Component: NotFoundPage },
                ],
              },
            ],
          },
        ],
      },
    ],
  },
]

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
    errorElement: <RouteErrorPage />,
  })
}

export const router = createBrowserRouter(routes)
