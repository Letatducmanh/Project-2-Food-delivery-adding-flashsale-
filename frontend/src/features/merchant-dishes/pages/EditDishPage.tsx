import { CircleAlert, CircleCheck, Lock, SearchX } from "lucide-react"
import { useState, type ReactNode } from "react"
import { Link, useParams, useSearchParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { parseItemId } from "@/features/flash-sale/routeParams"
import { editDish } from "@/features/merchant-dishes/api/merchantDishesApi"
import type { MerchantDish } from "@/features/merchant-dishes/api/types"
import { DishForm, type DishFormOutcome } from "@/features/merchant-dishes/components/DishForm"
import { DishPageHeader } from "@/features/merchant-dishes/components/DishPageHeader"
import { toEditBody, type DishFormValues } from "@/features/merchant-dishes/dishForm"
import { useDishWriter } from "@/features/merchant-dishes/hooks/useDishWriter"
import { useMerchantDish } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import { merchantDishesPath, parseDishesPage } from "@/features/merchant-dishes/merchantDishesParams"
import { RestaurantGate } from "@/features/merchant-restaurant/components/RestaurantGate"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { commerceErrorMessage, DISH_LOCK_MESSAGES } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

/** `/nha-hang/mon-an/:id/sua` (017): sửa tên, mô tả, ảnh rồi gửi duyệt lại. `?trang=` là trang danh sách để quay về. */
export function EditDishPage() {
  const { id: rawId } = useParams()
  const [searchParams] = useSearchParams()
  const id = parseItemId(rawId)
  const backTo = merchantDishesPath(parseDishesPage(searchParams))
  if (id === null) {
    return (
      <>
        <h1 className="sr-only">Sửa món</h1>
        <NotFound backTo={backTo} />
      </>
    )
  }
  return (
    <RestaurantGate header={<DishPageHeader title="Sửa món" backTo={backTo} />}>
      <EditDishView key={id} id={id} backTo={backTo} />
    </RestaurantGate>
  )
}

function EditDishView({ id, backTo }: { id: number; backTo: string }) {
  const { isPending: restaurantPending } = useMyRestaurant()
  const query = useMerchantDish(id)
  /**
   * Bản món đang sửa. Chỉ đổi khi người dùng bấm tải lại, để dữ liệu về sau không ghi đè nội dung đang nhập. Bản còn trong
   * bộ nhớ đệm có thể cũ nên chờ lượt tải của chính trang (điều chỉnh state khi render).
   */
  const [loaded, setLoaded] = useState<MerchantDish | null>(null)
  if (loaded === null && query.isSuccess && query.isFetchedAfterMount) setLoaded(query.data)
  const [savedName, setSavedName] = useState<string | null>(null)

  function content(): ReactNode {
    if (savedName !== null) {
      return (
        <Panel>
          <div role="status">
            <EmptyState
              icon={CircleCheck}
              title={`Đã gửi duyệt lại ${savedName}.`}
              description="Khách chưa thấy món cho tới khi quản trị viên duyệt."
              action={<BackButton to={backTo} />}
            />
          </div>
        </Panel>
      )
    }
    if (loaded) {
      const { approvalStatus: status } = loaded
      if (status === "PENDING" || status === "REMOVED") {
        return (
          <Panel>
            <EmptyState
              icon={Lock}
              title={DISH_LOCK_MESSAGES[status]}
              description={loaded.reviewNote ? `Lý do: ${loaded.reviewNote}` : undefined}
              action={<BackButton to={backTo} />}
            />
          </Panel>
        )
      }
      return <EditDishForm key={loaded.version} dish={loaded} backTo={backTo} onReloaded={setLoaded} onSaved={setSavedName} />
    }
    const error = query.isError && !restaurantPending ? normalizeAxiosError(query.error) : undefined
    if (!error) return <FormSkeleton />
    if (error.code === "DISH_NOT_FOUND") return <NotFound backTo={backTo} />
    return (
      <Panel>
        <ErrorState
          title="Không tải được món"
          message={commerceErrorMessage(error, "browse")}
          traceId={error.traceId}
          onRetry={() => void query.refetch()}
          className="max-w-md items-center py-10 text-center"
        />
      </Panel>
    )
  }

  return (
    <section className="flex flex-col gap-6">
      <DishPageHeader title="Sửa món" dishName={savedName === null ? loaded?.name : undefined} backTo={backTo} />
      {content()}
    </section>
  )
}

interface EditDishFormProps {
  dish: MerchantDish
  backTo: string
  onReloaded: (dish: MerchantDish) => void
  /** Tên món vừa gửi duyệt lại. */
  onSaved: (name: string) => void
}

function EditDishForm({ dish, backTo, onReloaded, onSaved }: EditDishFormProps) {
  const writer = useDishWriter()

  async function save(values: DishFormValues): Promise<DishFormOutcome> {
    try {
      const saved = await writer.save(() => editDish(dish.id, toEditBody(values, dish.version)))
      onSaved(saved.name)
      return { kind: "saved" }
    } catch (raw) {
      const error = normalizeAxiosError(raw)
      const text = commerceErrorMessage(error, "merchantDish")
      switch (error.code) {
        case "STALE_VERSION":
        case "DISH_LOCKED":
        case "DISH_REMOVED":
          return { kind: "blocked", notice: { tone: "error", text, action: <ReloadButton id={dish.id} onReloaded={onReloaded} /> } }
        case "DISH_NOT_FOUND":
          return { kind: "blocked", notice: { tone: "error", text } }
        default:
          return { kind: "failed", error }
      }
    }
  }

  return (
    <>
      {dish.approvalStatus === "REJECTED" ? (
        <Alert variant="destructive" role="note" className="gap-y-0">
          <CircleAlert aria-hidden="true" />
          <AlertDescription className="break-words">
            {dish.reviewNote ? `Món bị từ chối. Lý do: ${dish.reviewNote}` : "Món bị từ chối."}
          </AlertDescription>
        </Alert>
      ) : null}
      <DishForm
        dish={dish}
        submitLabel="Lưu và gửi duyệt"
        cancelTo={backTo}
        reminder="Lưu xong món quay về chờ duyệt. Trong lúc chờ, bạn chưa sửa được món."
        confirm={
          dish.approvalStatus === "APPROVED"
            ? {
                title: `Gửi duyệt lại ${dish.name}?`,
                description: "Món sẽ tạm ẩn với khách cho tới khi được duyệt lại.",
                confirmLabel: "Gửi duyệt lại",
              }
            : undefined
        }
        onSave={save}
      />
    </>
  )
}

/** Nạp bản mới vào biểu mẫu, thay nội dung đang nhập. */
function ReloadButton({ id, onReloaded }: { id: number; onReloaded: (dish: MerchantDish) => void }) {
  const writer = useDishWriter()
  const [pending, setPending] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)

  async function reload() {
    setPending(true)
    setProblem(null)
    try {
      onReloaded(await writer.reload(id))
    } catch (raw) {
      setProblem(commerceErrorMessage(normalizeAxiosError(raw), "merchantDish"))
      setPending(false)
    }
  }

  return (
    <>
      <Button variant="outline" size="sm" disabled={pending} onClick={() => void reload()}>
        Tải lại món
      </Button>
      {problem ? <span>{problem}</span> : null}
    </>
  )
}

function NotFound({ backTo }: { backTo: string }) {
  return (
    <Panel>
      <EmptyState icon={SearchX} title="Không tìm thấy món này" description="Món có thể đã bị xóa." action={<BackButton to={backTo} />} />
    </Panel>
  )
}

function BackButton({ to }: { to: string }) {
  return (
    <Button asChild variant="outline">
      <Link to={to}>Về danh sách món</Link>
    </Button>
  )
}

function Panel({ children }: { children: ReactNode }) {
  return <div className="rounded-card border border-border bg-surface">{children}</div>
}

function FormSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải món" className="grid grid-cols-[20rem_minmax(0,1fr)] items-start gap-6">
      <Skeleton className="h-[30rem] rounded-card" />
      <Skeleton className="h-[30rem] rounded-card" />
    </div>
  )
}
