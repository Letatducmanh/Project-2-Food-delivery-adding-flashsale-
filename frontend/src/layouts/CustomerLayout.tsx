import { Outlet } from "react-router"
import { NoticeBanner } from "@/components/NoticeBanner"
import { CustomerFooter } from "@/layouts/CustomerFooter"
import { CustomerHeader } from "@/layouts/CustomerHeader"

/**
 * Khung khách hàng (tính năng 009, D116): thanh trên dùng chung `CustomerHeader`, thông báo phiên, nội dung, chân trang.
 * Chỉ thiết kế cho máy tính khoảng 1280px (ghi chú mục 0 của docs/frontend-quy-luat-giao-dien.md); nội dung rộng tối đa `max-w-6xl`.
 */
export function CustomerLayout() {
  return (
    <div className="flex min-h-dvh flex-col bg-background">
      <CustomerHeader />
      <main className="mx-auto flex w-full max-w-6xl flex-1 flex-col gap-4 px-6 py-6">
        <NoticeBanner />
        <Outlet />
      </main>
      <CustomerFooter />
    </div>
  )
}
