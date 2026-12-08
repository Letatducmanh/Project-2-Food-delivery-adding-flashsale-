import { useMemo, useState } from "react"
import { Plus, Store } from "lucide-react"
import { Link, useLocation, useNavigate, useParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { useSession } from "@/features/auth/hooks/useSession"
import { loginRedirectState } from "@/features/auth/redirect"
import { isCustomer } from "@/features/auth/roles"
import type { Menu, MenuDish } from "@/features/restaurants/api/types"
import { CategoryNav } from "@/features/restaurants/components/CategoryNav"
import { MenuSections, type MenuSection } from "@/features/restaurants/components/MenuSections"
import { RestaurantHero } from "@/features/restaurants/components/RestaurantHero"
import { useMenu, useRestaurant } from "@/features/restaurants/hooks/useRestaurant"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"

/** Mã quán trên URL: số nguyên dương (an toàn trong JavaScript); sai → `null`, không gọi server. */
function parseRestaurantId(raw: string | undefined): number | null {
  if (!raw || !/^[1-9]\d{0,15}$/.test(raw)) return null
  const id = Number(raw)
  return Number.isSafeInteger(id) ? id : null
}

/** Danh mục theo thứ tự server; nhóm `id: null` (hoặc không tên) là "Món khác" và đứng cuối; bỏ nhóm rỗng. */
function buildSections(menu: Menu): MenuSection[] {
  const named = menu.categories.filter((category) => category.id !== null)
  const others = menu.categories.filter((category) => category.id === null)
  return [...named, ...others]
    .filter((category) => category.dishes.length > 0)
    .map((category) => ({
      domId: `danh-muc-${category.id ?? "khac"}`,
      title: category.id === null || !category.name ? "Món khác" : category.name,
      dishes: category.dishes,
    }))
}

function isNotFound(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 404 || error.code === "RESTAURANT_NOT_FOUND")
}

/** Câu hiện tại chỗ cạnh nút "Thêm" ở P1 (T034); T041 thay bằng lời gọi thêm giỏ thật. */
interface AddNotice {
  dishId: number
  text: string
}

/**
 * Trang quán `/quan/:id` (ảnh 03; FR-004, FR-012, FR-017–FR-019; US1 kịch bản 12–18; US2 kịch bản 1, 6).
 * Bố cục 3 cột `[220px_1fr_300px]`: danh mục, thực đơn, cột phải để dành cho khung giỏ (T042).
 */
export function RestaurantPage() {
  const { id: rawId } = useParams()
  const id = parseRestaurantId(rawId)
  const restaurant = useRestaurant(id)
  const menu = useMenu(id)
  const session = useSession()
  const navigate = useNavigate()
  const location = useLocation()
  const [notice, setNotice] = useState<AddNotice | null>(null)
  const sections = useMemo(() => (menu.data ? buildSections(menu.data) : []), [menu.data])

  if (id === null || isNotFound(restaurant.error) || isNotFound(menu.error)) {
    return (
      <div className="rounded-card border border-border bg-surface">
        <EmptyState
          icon={Store}
          title="Không tìm thấy quán"
          description="Quán có thể đã ngừng hoạt động hoặc địa chỉ trang không đúng."
          action={
            <Button asChild>
              <Link to="/">Về trang chủ</Link>
            </Button>
          }
        />
      </div>
    )
  }

  const failed = restaurant.isError ? restaurant.error : menu.isError ? menu.error : null
  if (failed) {
    return (
      <div className="rounded-card border border-border bg-surface">
        <ErrorState
          title="Không tải được quán"
          message={
            failed instanceof ApiError ? commerceErrorMessage(failed, "browse") : "Không tải được quán, vui lòng thử lại"
          }
          traceId={failed instanceof ApiError ? failed.traceId : undefined}
          onRetry={() => {
            if (restaurant.isError) void restaurant.refetch()
            if (menu.isError) void menu.refetch()
          }}
          className="max-w-md items-center py-10 text-center"
        />
      </div>
    )
  }

  if (!restaurant.data || !menu.data) return <RestaurantSkeleton />

  const paused = restaurant.data.operatingStatus === "PAUSED"

  /** P1: chưa đặt món thật. Chưa đăng nhập → đăng nhập rồi quay lại đúng trang quán. */
  function onAdd(dish: MenuDish) {
    if (session.status === "restoring") return
    if (session.status !== "authenticated") {
      navigate("/dang-nhap", { state: loginRedirectState(location) })
      return
    }
    setNotice({
      dishId: dish.id,
      text: isCustomer(session.roles)
        ? "Đặt món sẽ có ở bước sau"
        : "Chỉ tài khoản khách hàng mới đặt món được",
    })
  }

  return (
    <div className="flex flex-col gap-6">
      <RestaurantHero restaurant={restaurant.data} />
      {sections.length === 0 ? (
        // Không có món: không cột danh mục (US1 kịch bản 17); thẻ rỗng trải hết bề ngang thay vì lệch ở cột giữa.
        <MenuSections sections={sections} renderAction={() => null} />
      ) : (
        <div className="grid grid-cols-[220px_1fr_300px] items-start gap-6">
          {/* `self-stretch`: lưới dùng `items-start`, khối bọc phải cao hết cột thì danh mục `sticky` mới dính khi cuộn. */}
          <div className="self-stretch">
            <CategoryNav sections={sections} />
          </div>
          <MenuSections
            sections={sections}
            renderAction={(dish) => (
              <div className="flex items-center gap-3">
                <span aria-live="polite" className="text-sm leading-5 text-foreground-muted">
                  {notice?.dishId === dish.id ? notice.text : ""}
                </span>
                <Button variant="outline" size="sm" disabled={paused} onClick={() => onAdd(dish)}>
                  <Plus aria-hidden="true" />
                  Thêm
                  <span className="sr-only"> {dish.name}</span>
                </Button>
              </div>
            )}
          />
          {/* Cột phải: khung giỏ hàng ở P2 (T042). */}
          <div />
        </div>
      )}
    </div>
  )
}

function RestaurantSkeleton() {
  return (
    <div className="flex flex-col gap-6" aria-busy="true" aria-label="Đang tải quán">
      <div className="overflow-hidden rounded-card border border-border bg-surface">
        <Skeleton className="h-36 rounded-none" />
        <div className="flex gap-5 p-5">
          <Skeleton className="size-18 shrink-0 rounded-control" />
          <div className="flex flex-1 flex-col gap-2">
            <Skeleton className="h-8 w-1/3" />
            <Skeleton className="h-4 w-1/4" />
            <Skeleton className="h-4 w-1/2" />
            <Skeleton className="h-5 w-2/3" />
          </div>
        </div>
      </div>
      <div className="grid grid-cols-[220px_1fr_300px] items-start gap-6">
        <div className="flex flex-col gap-2 rounded-card border border-border bg-surface p-2">
          {Array.from({ length: 4 }, (_, index) => (
            <Skeleton key={index} className="h-10" />
          ))}
        </div>
        <div className="flex flex-col gap-2">
          <Skeleton className="mb-1 h-7 w-40" />
          {Array.from({ length: 5 }, (_, index) => (
            <Skeleton key={index} className="h-28 rounded-card" />
          ))}
        </div>
        <div />
      </div>
    </div>
  )
}
