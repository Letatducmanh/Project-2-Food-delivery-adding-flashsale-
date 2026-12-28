import { UtensilsCrossed } from "lucide-react"
import { useRef, useState, type ReactNode, type Ref } from "react"
import { Link, Navigate, useNavigate, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Pagination } from "@/components/Pagination"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { ChangeCategoryDialog } from "@/features/merchant-dishes/components/ChangeCategoryDialog"
import { ChangePriceDialog } from "@/features/merchant-dishes/components/ChangePriceDialog"
import { DeleteDishDialog } from "@/features/merchant-dishes/components/DeleteDishDialog"
import type { DishDialogControl } from "@/features/merchant-dishes/components/DishDialog"
import { DishNoticeAlert, type DishNotice } from "@/features/merchant-dishes/components/DishNoticeAlert"
import { DishTable, type DishDialogKind } from "@/features/merchant-dishes/components/DishTable"
import { useMerchantDishPage } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import { addDishPath, merchantDishesPath, parseDishesPage } from "@/features/merchant-dishes/merchantDishesParams"
import { CategoryDialog } from "@/features/merchant-menu-categories/components/CategoryDialog"
import { RestaurantGate } from "@/features/merchant-restaurant/components/RestaurantGate"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

/** `/nha-hang/mon-an` (017): món của quán ở mọi trạng thái duyệt; hộp thoại danh mục mở trên trang này. */
export function MerchantDishesPage() {
  return (
    <RestaurantGate header={<PageTitle />}>
      <DishBoard />
    </RestaurantGate>
  )
}

function PageTitle() {
  return (
    <div className="flex flex-col gap-2">
      <h1 className="text-3xl leading-9 font-bold tracking-tight">Món ăn</h1>
      <p className="text-base leading-6 text-foreground-muted">
        Món mới hoặc món vừa sửa phải được quản trị viên duyệt trước khi khách nhìn thấy.
      </p>
    </div>
  )
}

const DIALOGS = { price: ChangePriceDialog, category: ChangeCategoryDialog, delete: DeleteDishDialog }

interface DialogTarget {
  kind: DishDialogKind
  dish: MerchantDish
  opener: HTMLElement
  /** Mỗi lần mở là một hộp thoại mới, không nhớ nội dung lần trước. */
  key: number
}

function DishBoard() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const page = parseDishesPage(searchParams)
  // Chưa biết quán có dùng được không thì chưa báo trống hay lỗi: thẻ trạng thái quán có thể sắp thay cả trang.
  const { isPending: restaurantPending } = useMyRestaurant()
  const { data, error, errorUpdateCount, isError, isPlaceholderData, refetch } = useMerchantDishPage(page)

  const [notice, setNotice] = useState<DishNotice | null>(null)
  const [target, setTarget] = useState<DialogTarget | null>(null)
  /** Tách khỏi `target` để hộp thoại giữ nội dung trong lúc mờ dần. */
  const [dialogOpen, setDialogOpen] = useState(false)
  /** `key` 0: chưa mở lần nào nên chưa tải danh mục. */
  const [categoryDialog, setCategoryDialog] = useState({ key: 0, open: false })
  const addLink = useRef<HTMLAnchorElement>(null)
  const categoriesButton = useRef<HTMLButtonElement>(null)

  const empty = data !== undefined && data.content.length === 0
  /** Trang này hết món mà danh sách còn; dữ liệu của trang trước (đang giữ tạm) thì chưa kết luận. */
  const pastEnd = empty && !isPlaceholderData && data.totalPages > 0 && page !== data.totalPages

  function openDialog(kind: DishDialogKind, dish: MerchantDish, opener: HTMLElement) {
    setNotice(null)
    setTarget((previous) => ({ kind, dish, opener, key: (previous?.key ?? 0) + 1 }))
    setDialogOpen(true)
  }

  function dialogControl({ dish, opener }: DialogTarget): DishDialogControl {
    return {
      open: dialogOpen,
      onClose: (problem) => {
        setDialogOpen(false)
        if (problem) setNotice({ tone: "error", dishName: dish.name, text: problem })
      },
      onCloseAutoFocus: (event) => {
        event.preventDefault()
        // Món vừa xóa, hoặc vừa về chờ duyệt: nút đã mở hộp thoại không còn nhận con trỏ được.
        const usable = opener.isConnected && !opener.matches(":disabled")
        ;(usable ? opener : addLink.current)?.focus()
      },
    }
  }

  function content(): ReactNode {
    if (data === undefined || (empty && (restaurantPending || isPlaceholderData || data.totalPages > 0))) {
      if (data !== undefined || errorUpdateCount === 0 || restaurantPending) return <TableSkeleton />
      // Đã lỗi thì giữ thẻ lỗi trong lúc nhịp hỏi lại tự chạy, không nháy về khung xương.
      const failure = error ? normalizeAxiosError(error) : undefined
      return (
        <Panel>
          <ErrorState
            title="Không tải được món"
            message={failure ? commerceErrorMessage(failure, "browse") : "Đang thử tải lại"}
            traceId={failure?.traceId}
            onRetry={() => void refetch()}
            className="max-w-md items-center py-8 text-center"
          />
        </Panel>
      )
    }
    if (empty) {
      return (
        <Panel>
          <EmptyState icon={UtensilsCrossed} title="Quán chưa có món nào" action={<AddDishLink />} />
        </Panel>
      )
    }
    return (
      <>
        <DishTable dishes={data.content} page={page} busy={isPlaceholderData} onOpen={openDialog} onNotice={setNotice} />
        <Pagination page={page} totalPages={data.totalPages} onPageChange={(next) => void navigate(merchantDishesPath(next))} className="mt-2" />
      </>
    )
  }

  const Dialog = target ? DIALOGS[target.kind] : null
  return (
    <section className="flex flex-col gap-6">
      {pastEnd ? <Navigate to={merchantDishesPath(data.totalPages)} replace /> : null}
      <div className="flex items-start justify-between gap-6">
        <PageTitle />
        <div className="flex shrink-0 items-center gap-3">
          <Button ref={categoriesButton} variant="outline" onClick={() => setCategoryDialog(({ key }) => ({ key: key + 1, open: true }))}>
            Quản lý danh mục
          </Button>
          <AddDishLink ref={addLink} />
        </div>
      </div>
      {notice ? <DishNoticeAlert notice={notice} onClose={() => setNotice(null)} /> : null}
      {isError && data !== undefined ? (
        <p role="status" className="text-sm leading-5 text-foreground-muted">
          Chưa cập nhật được danh sách, sẽ tự thử lại.
        </p>
      ) : null}
      <div className="flex flex-col gap-4">{content()}</div>
      {target && Dialog ? <Dialog key={`dish-${target.key}`} initial={target.dish} {...dialogControl(target)} /> : null}
      {categoryDialog.key > 0 ? (
        <CategoryDialog
          key={`categories-${categoryDialog.key}`}
          open={categoryDialog.open}
          onOpenChange={(open) => setCategoryDialog(({ key }) => ({ key, open }))}
          onClosed={() => categoriesButton.current?.focus()}
        />
      ) : null}
    </section>
  )
}

function AddDishLink({ ref }: { ref?: Ref<HTMLAnchorElement> }) {
  return (
    <Button asChild>
      <Link to={addDishPath()} ref={ref}>
        Thêm món
      </Link>
    </Button>
  )
}

function Panel({ children }: { children: ReactNode }) {
  return <div className="rounded-card border border-border bg-surface">{children}</div>
}

function TableSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải món" className="flex flex-col rounded-card border border-border bg-surface px-6">
      {Array.from({ length: 5 }, (_, index) => (
        <div key={index} className="flex items-center gap-3 border-border py-3 not-first:border-t">
          <Skeleton className="size-14" />
          <Skeleton className="h-6 w-56" />
          <Skeleton className="ml-auto h-6 w-[32rem]" />
        </div>
      ))}
    </div>
  )
}
