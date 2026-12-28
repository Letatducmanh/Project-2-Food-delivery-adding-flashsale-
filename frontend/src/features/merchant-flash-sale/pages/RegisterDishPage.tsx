import { ArrowLeft, CalendarX, SearchX } from "lucide-react"
import { useState, type ReactNode } from "react"
import { Link, useParams } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { ErrorState } from "@/components/ErrorState"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { parseItemId } from "@/features/flash-sale/routeParams"
import { sessionWindow } from "@/features/flash-sale/sessionView"
import { useAllMerchantDishes } from "@/features/merchant-dishes/hooks/useMerchantDishes"
import type { MerchantSession } from "@/features/merchant-flash-sale/api/types"
import { RegistrationForm } from "@/features/merchant-flash-sale/components/RegistrationForm"
import { useOpenSessions, useSessionRegistrations } from "@/features/merchant-flash-sale/hooks/useMerchantFlashSale"
import { merchantFlashSalePath } from "@/features/merchant-flash-sale/merchantFlashSaleParams"
import { RestaurantGate } from "@/features/merchant-restaurant/components/RestaurantGate"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

/** `/nha-hang/flash-sale/dang-ky/:sessionId` (017): đăng ký món của quán vào một phiên. */
export function RegisterDishPage() {
  const { sessionId: rawId } = useParams()
  const sessionId = parseItemId(rawId)
  if (sessionId === null) {
    return (
      <Panel>
        <h1 className="sr-only">Không tìm thấy phiên</h1>
        <EmptyState icon={SearchX} title="Không tìm thấy phiên này" action={<BackButton />} />
      </Panel>
    )
  }
  return (
    <RestaurantGate header={<PageHeader />}>
      <RegisterDishView key={sessionId} sessionId={sessionId} />
    </RestaurantGate>
  )
}

function RegisterDishView({ sessionId }: { sessionId: number }) {
  const { isPending: restaurantPending } = useMyRestaurant()
  const sessions = useOpenSessions()
  const dishes = useAllMerchantDishes()
  const registrations = useSessionRegistrations(sessionId)

  // Nhớ phiên đã thấy: phiên đóng trong lúc đang nhập thì tên phiên và biểu mẫu vẫn còn (điều chỉnh state khi render).
  const found = sessions.data?.find((item) => item.id === sessionId)
  const [lastSeen, setLastSeen] = useState(found)
  if (found && found !== lastSeen) setLastSeen(found)
  const session = found ?? lastSeen

  const failed = [sessions, dishes, registrations].filter((query) => query.data === undefined && query.errorUpdateCount > 0)

  function content(): ReactNode {
    // Danh sách còn trong bộ nhớ đệm có thể cũ hơn phiên này: chờ lượt tải của chính trang rồi mới kết luận.
    if (sessions.data && !session && sessions.isFetchedAfterMount) {
      return (
        <Panel>
          <EmptyState icon={CalendarX} title="Phiên này không còn nhận đăng ký" action={<BackButton />} />
        </Panel>
      )
    }
    if (session && dishes.data && registrations.data) {
      return (
        <RegistrationForm
          sessionId={sessionId}
          sessionClosed={found === undefined}
          dishes={dishes.data}
          registrations={registrations.data}
        />
      )
    }
    if (failed.length === 0 || restaurantPending) return <FormSkeleton />
    const raw = failed.find((query) => query.error)?.error
    const error = raw ? normalizeAxiosError(raw) : undefined
    return (
      <Panel>
        <ErrorState
          title="Không tải được trang đăng ký"
          message={error ? commerceErrorMessage(error, "browse") : "Đang thử tải lại"}
          traceId={error?.traceId}
          onRetry={() => failed.forEach((query) => void query.refetch())}
          className="max-w-md items-center py-10 text-center"
        />
      </Panel>
    )
  }

  return (
    <section className="flex flex-col gap-6">
      <PageHeader session={session} />
      {content()}
    </section>
  )
}

function PageHeader({ session }: { session?: MerchantSession }) {
  return (
    <div className="flex flex-col gap-2">
      <Link
        to={merchantFlashSalePath()}
        className="inline-flex items-center gap-1.5 self-start text-sm leading-5 text-foreground-muted hover:text-foreground hover:underline"
      >
        <ArrowLeft className="size-4" aria-hidden="true" />
        Quay lại Flash Sale
      </Link>
      <h1 className="text-3xl leading-9 font-bold tracking-tight">Đăng ký món</h1>
      {session ? (
        <p className="text-base leading-6 break-words text-foreground-muted tabular-nums">
          {`${session.name} · ${sessionWindow(session.startAt, session.endAt)}`}
        </p>
      ) : null}
    </div>
  )
}

function BackButton() {
  return (
    <Button asChild variant="outline">
      <Link to={merchantFlashSalePath()}>Về trang Flash Sale</Link>
    </Button>
  )
}

function Panel({ children }: { children: ReactNode }) {
  return <div className="rounded-card border border-border bg-surface">{children}</div>
}

function FormSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải biểu mẫu" className="grid grid-cols-[minmax(0,1fr)_360px] items-start gap-6">
      <Skeleton className="h-[30rem] rounded-card" />
      <Skeleton className="h-[30rem] rounded-card" />
    </div>
  )
}
