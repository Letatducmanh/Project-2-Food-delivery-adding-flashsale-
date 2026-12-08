import { useEffect, useMemo, useState } from "react"
import { Plus, Store } from "lucide-react"
import { Link, useLocation, useNavigate, useParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { useCustomer } from "@/features/auth/hooks/useCustomer"
import { loginRedirectState } from "@/features/auth/redirect"
import type { AddToCartBody } from "@/features/cart/api/types"
import { AddToCartDialog } from "@/features/cart/components/AddToCartDialog"
import { CartConflictDialog } from "@/features/cart/components/CartConflictDialog"
import { MiniCart } from "@/features/cart/components/MiniCart"
import { blocksAddToCart, useAddToCart, type AddResult } from "@/features/cart/hooks/useAddToCart"
import { useCart } from "@/features/cart/hooks/useCart"
import type { Menu, MenuDish } from "@/features/restaurants/api/types"
import { CategoryNav } from "@/features/restaurants/components/CategoryNav"
import { MenuSections, type MenuSection } from "@/features/restaurants/components/MenuSections"
import { RestaurantHero } from "@/features/restaurants/components/RestaurantHero"
import { useMenu, useRestaurant } from "@/features/restaurants/hooks/useRestaurant"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError, normalizeAxiosError } from "@/lib/errors"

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

/** Tài khoản không phải khách hàng bấm "Thêm": câu tại chỗ cạnh nút, không gọi server (T034). */
interface RoleNotice {
  dishId: number
  text: string
}

const ADDED_NOTICE_MS = 3000

/**
 * Trang quán `/quan/:id` (ảnh 03; FR-004, FR-012, FR-017–FR-024; US1 kịch bản 12–18; US2 kịch bản 1–10).
 * Bố cục 3 cột `[220px_1fr_300px]`: danh mục, thực đơn, khung giỏ (chỉ khách hàng).
 * "Thêm": chưa đăng nhập → đăng nhập rồi quay lại; khách hàng → hộp thoại thêm món; giỏ quán khác → hộp thoại đổi quán.
 */
export function RestaurantPage() {
  const { id: rawId } = useParams()
  const id = parseRestaurantId(rawId)
  const restaurant = useRestaurant(id)
  const menu = useMenu(id)
  const customer = useCustomer()
  const cart = useCart()
  const add = useAddToCart(id ?? 0)
  const navigate = useNavigate()
  const location = useLocation()
  const [roleNotice, setRoleNotice] = useState<RoleNotice | null>(null)
  const [addTarget, setAddTarget] = useState<MenuDish | null>(null)
  const [addError, setAddError] = useState<string | null>(null)
  /** Món hết hoặc quán nghỉ khi thêm: khóa nút của hộp thoại đang mở; mở lại thì bỏ khóa. */
  const [addBlocked, setAddBlocked] = useState(false)
  const [replaceError, setReplaceError] = useState<string | undefined>(undefined)
  /** Tên món đang chờ đổi quán, để báo "Đã thêm" sau khi đồng ý. */
  const [replacingName, setReplacingName] = useState<string | null>(null)
  const [added, setAdded] = useState<{ seq: number; text: string } | null>(null)
  const sections = useMemo(() => (menu.data ? buildSections(menu.data) : []), [menu.data])

  // "Đã thêm {món} vào giỏ" tự ẩn sau 3 giây (T041).
  useEffect(() => {
    if (!added) return
    const timer = window.setTimeout(() => setAdded(null), ADDED_NOTICE_MS)
    return () => window.clearTimeout(timer)
  }, [added])

  function announce(name: string) {
    setAdded((prev) => ({ seq: (prev?.seq ?? 0) + 1, text: `Đã thêm ${name} vào giỏ` }))
  }

  function afterAdd(result: AddResult | undefined, name: string) {
    if (!result) return
    if (result.kind === "added") {
      setAddTarget(null)
      announce(name)
    } else {
      // Xung đột: đóng hộp thoại thêm món, `CartConflictDialog` mở theo `add.conflict`.
      setAddTarget(null)
      setReplaceError(undefined)
      setReplacingName(name)
    }
  }

  function submitAdd(body: AddToCartBody) {
    const name = addTarget?.name ?? ""
    setAddError(null)
    add.submit(body).then(
      (result) => afterAdd(result, name),
      (error: unknown) => {
        const apiError = normalizeAxiosError(error)
        setAddError(commerceErrorMessage(apiError, "addToCart"))
        setAddBlocked(blocksAddToCart(apiError))
      }
    )
  }

  function confirmReplace() {
    setReplaceError(undefined)
    add.confirmReplace().then(
      (result) => {
        if (result?.kind === "added") announce(replacingName ?? "")
        setReplacingName(null)
      },
      (error: unknown) => setReplaceError(commerceErrorMessage(normalizeAxiosError(error), "addToCart"))
    )
  }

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

  /** Chưa đăng nhập → đăng nhập rồi quay lại đúng trang quán; khách hàng → hộp thoại thêm món. */
  function onAdd(dish: MenuDish) {
    if (customer.status === "restoring") return
    if (customer.status !== "authenticated") {
      navigate("/dang-nhap", { state: loginRedirectState(location) })
      return
    }
    if (!customer.isCustomer) {
      setRoleNotice({ dishId: dish.id, text: "Chỉ tài khoản khách hàng mới đặt món được" })
      return
    }
    setAddError(null)
    setAddBlocked(false)
    setAddTarget(dish)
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
                  {roleNotice?.dishId === dish.id ? roleNotice.text : ""}
                </span>
                <Button variant="outline" size="sm" disabled={paused} onClick={() => onAdd(dish)}>
                  <Plus aria-hidden="true" />
                  Thêm
                  <span className="sr-only"> {dish.name}</span>
                </Button>
              </div>
            )}
          />
          {/* Cột phải: khung giỏ (chỉ khách hàng); `self-stretch` để khung `sticky` dính khi cuộn. */}
          <div className="self-stretch">
            {customer.isCustomer ? (
              <MiniCart
                restaurantId={id}
                cart={cart.data}
                isLoading={cart.isPending}
                isError={cart.isError}
                onRetry={() => void cart.refetch()}
                notice={added?.text ?? null}
              />
            ) : null}
          </div>
        </div>
      )}

      <AddToCartDialog
        dish={addTarget}
        onOpenChange={(open) => {
          if (!open) setAddTarget(null)
        }}
        onSubmit={submitAdd}
        pending={add.isPending}
        error={addError}
        blocked={addBlocked}
      />
      <CartConflictDialog
        open={add.conflict !== null}
        currentRestaurant={add.conflict?.currentRestaurant ?? null}
        pending={add.isPending}
        error={replaceError}
        onConfirm={confirmReplace}
        onCancel={() => {
          add.cancelReplace()
          setReplacingName(null)
        }}
      />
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
