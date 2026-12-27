import { ChevronLeft, CircleAlert, Loader2 } from "lucide-react"
import { useEffect, useRef, useState, type ReactNode } from "react"
import { Link, useNavigate, useParams } from "react-router"
import { ErrorState } from "@/components/ErrorState"
import { ImageWithFallback } from "@/components/ImageWithFallback"
import { PriceTag } from "@/components/PriceTag"
import { QuantityStepper } from "@/components/QuantityStepper"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import type { SessionsData } from "@/features/flash-sale/api/types"
import { AlreadyReservedCard, ClosedCard, EntryCard, SoldOutCard } from "@/features/flash-sale/components/PurchaseCards"
import { SessionCountdown } from "@/features/flash-sale/components/SessionCountdown"
import { StockText } from "@/features/flash-sale/components/StockText"
import type { HeldItem } from "@/features/flash-sale/heldItem"
import { SESSIONS_POLL_MS, useFlashSaleSessions } from "@/features/flash-sale/hooks/useFlashSaleSessions"
import { useReserve } from "@/features/flash-sale/hooks/useReserve"
import { useServerCountdown } from "@/features/flash-sale/hooks/useServerCountdown"
import {
  entryState,
  findItem,
  lockReason,
  maxQuantity,
  type FoundItem,
  type LockReason,
  type ReserveFailure,
} from "@/features/flash-sale/purchaseView"
import { parseItemId } from "@/features/flash-sale/routeParams"
import { isSoldOut } from "@/features/flash-sale/sessionView"
import { toRecipientBody, type CheckoutValues } from "@/features/orders/checkoutSchema"
import { RecipientFields } from "@/features/orders/components/RecipientFields"
import { useRecipientForm } from "@/features/orders/hooks/useRecipientForm"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { ApiError } from "@/lib/errors"
import { formatMoney } from "@/lib/format"
import { gatewayUrl } from "@/lib/imageUrls"

const FORM_ID = "flash-sale-form"

/** `/flash-sale/mua/:itemId`: mua một món Flash Sale (khu khách hàng). */
export function PurchasePage() {
  const itemId = parseItemId(useParams().itemId)
  if (itemId === null) return <ClosedCard reason="notFound" />
  return <Purchase key={itemId} itemId={itemId} />
}

function Purchase({ itemId }: { itemId: number }) {
  const { data, error, refetch } = useFlashSaleSessions(SESSIONS_POLL_MS)
  const found = data ? findItem(data.sessions, itemId) : undefined
  /** Món cuối cùng đã biết: hỏi lại mà món biến mất thì trang vẫn còn thông tin để hiện. */
  const [known, setKnown] = useState<FoundItem | undefined>(found)
  if (found && (found.item !== known?.item || found.session !== known.session)) setKnown(found)
  const expired = useServerCountdown((found ?? known)?.session.endAt, data).status === "expired"
  const state = data ? entryState(data.sessions, itemId, expired) : undefined
  /** Biểu mẫu đã mở thì không gỡ nữa: khách có thể đang nhập dở. */
  const [opened, setOpened] = useState(false)
  if (state === "open" && !opened) setOpened(true)

  if (!data) {
    if (!error) return <PurchaseSkeleton />
    return (
      <div className="rounded-card border border-border bg-surface">
        <ErrorState
          title="Không tải được món"
          message={error instanceof ApiError ? commerceErrorMessage(error, "browse") : "Không tải được món, vui lòng thử lại"}
          traceId={error instanceof ApiError ? error.traceId : undefined}
          onRetry={() => void refetch()}
          className="max-w-md items-center py-10 text-center"
        />
      </div>
    )
  }

  if (opened && known) {
    return (
      <PurchaseForm
        known={known}
        data={data}
        lock={lockReason(data.sessions, known, expired)}
        reload={async () => {
          const result = await refetch()
          return result.isError ? undefined : result.data
        }}
      />
    )
  }
  return state && state !== "open" ? <EntryCard state={state} found={found} clock={data} /> : null
}

const LOCK_TEXT: Record<LockReason, string> = {
  soldOut: "Món vừa hết suất. Nếu có suất được trả lại, bạn đặt tiếp được ngay tại đây.",
  ended: "Phiên đã kết thúc.",
  notLoaded: "Chưa tải được số suất. Trang sẽ tự thử lại.",
  withdrawn: "Món này không còn bán trong phiên.",
}

interface PurchaseFormProps {
  known: FoundItem
  data: SessionsData
  lock: LockReason | null
  /** Tải lại danh sách phiên; lỗi thì trả `undefined`. */
  reload: () => Promise<SessionsData | undefined>
}

function PurchaseForm({ known, data, lock, reload }: PurchaseFormProps) {
  const { session, item } = known
  const navigate = useNavigate()
  const { send, isPending } = useReserve()
  const [quantity, setQuantity] = useState(1)
  const [failure, setFailure] = useState<ApiError | null>(null)
  /** Kết quả gửi làm trang không mua tiếp được nữa: thay biểu mẫu bằng thẻ. */
  const [outcome, setOutcome] = useState<Extract<ReserveFailure, { kind: "already" | "closed" | "soldOut" }> | null>(null)
  const [reloading, setReloading] = useState(false)
  const mounted = useRef(true)
  useEffect(() => {
    mounted.current = true
    return () => {
      mounted.current = false
    }
  }, [])

  const short = lock === null && item.remaining !== undefined && item.remaining < quantity
  const blocked = lock !== null || short
  const busy = isPending || reloading

  function openReservation(reservationId: string, held: HeldItem | null) {
    navigate(`/flash-sale/giu-suat/${reservationId}`, { replace: true, state: held })
  }

  function heldItem(heldQuantity: number, unitPrice: number): HeldItem {
    const { itemId, dishName, restaurantName, imageUrl } = item
    return { itemId, dishName, restaurantName, imageUrl, quantity: heldQuantity, unitPrice }
  }

  async function onPlace(values: CheckoutValues): Promise<ApiError | null> {
    if (blocked || busy) return null
    setFailure(null)
    const result = await send({ itemId: item.itemId, quantity, ...toRecipientBody(values) })
    // Khách đã rời trang trong lúc chờ thì không kéo khách sang trang khác.
    if (!result || !mounted.current) return null
    switch (result.kind) {
      case "reserved":
        openReservation(result.reservation.reservationId, heldItem(result.reservation.quantity, result.reservation.unitPrice))
        return null
      case "recovered":
        openReservation(result.reservationId, result.quantity === null ? null : heldItem(result.quantity, item.salePrice))
        return null
      case "already":
      case "closed":
        setOutcome(result)
        return null
      case "soldOut": {
        setReloading(true)
        const fresh = await reload()
        if (!mounted.current) return null
        setReloading(false)
        const now = fresh ? findItem(fresh.sessions, item.itemId)?.item : undefined
        if (now && isSoldOut(now)) setOutcome({ kind: "soldOut" })
        // Còn ít hơn số đang chọn thì "Chỉ còn N suất" đã nói đủ; các trường hợp khác báo lỗi của lần gửi.
        else if (!(now?.remaining !== undefined && now.remaining < quantity)) setFailure(result.error)
        return null
      }
      case "failed":
        if (result.error.code === "VALIDATION_ERROR" && Object.keys(result.error.fieldErrors).length > 0) return result.error
        setFailure(result.error)
        return null
    }
  }

  const { form, formError, onSubmit } = useRecipientForm(onPlace)

  if (outcome?.kind === "already") return <AlreadyReservedCard reservationId={outcome.reservationId} />
  if (outcome?.kind === "closed") return <ClosedCard reason={outcome.reason} />
  if (outcome?.kind === "soldOut") return <SoldOutCard found={known} />

  const notice = lock
    ? LOCK_TEXT[lock]
    : short
      ? `Chỉ còn ${item.remaining} suất. Giảm số lượng rồi thử lại.`
      : failure
        ? commerceErrorMessage(failure, "flashSale")
        : null
  const traceId = !blocked && (failure?.status ?? 0) >= 500 ? failure?.traceId : undefined

  return (
    <div className="flex flex-col gap-6">
      <div className="flex flex-col gap-2">
        <Link
          to="/flash-sale"
          className="inline-flex items-center gap-1.5 self-start rounded-control text-sm leading-5 text-foreground-muted hover:text-foreground hover:underline focus-visible:outline-2 focus-visible:outline-ring"
        >
          <ChevronLeft className="size-4" aria-hidden="true" />
          Quay lại Flash Sale
        </Link>
        <div className="flex min-h-9 items-center justify-between gap-4">
          <h1 className="text-3xl leading-9 font-bold tracking-tight">Mua Flash Sale</h1>
          <SessionCountdown session={session} clock={data} />
        </div>
      </div>

      <div className="grid grid-cols-[1fr_340px] items-start gap-6">
        <div className="flex flex-col gap-6">
          <article className="flex gap-6 rounded-card border border-border bg-surface p-5">
            <ImageWithFallback src={gatewayUrl(item.imageUrl)} alt={item.dishName} className="size-52 shrink-0 rounded-control" />
            <div className="flex min-w-0 flex-col items-start gap-1">
              <h2 className="text-xl leading-7 font-semibold break-words">{item.dishName}</h2>
              <p className="text-sm leading-5 text-foreground-muted">{item.restaurantName}</p>
              <PriceTag
                amount={item.salePrice}
                originalAmount={item.originalPrice}
                discountPercent={item.discountPercent}
                className="mt-2"
              />
              {item.remaining !== undefined ? (
                <p className="text-sm leading-5">
                  <StockText remaining={item.remaining} />
                </p>
              ) : null}
              <p className="mt-3 text-base leading-6 font-semibold">Số lượng</p>
              <div className="flex items-center gap-4">
                <QuantityStepper value={quantity} max={maxQuantity(item)} disabled={busy} onChange={setQuantity} />
                <span className="text-sm leading-5 text-foreground-muted tabular-nums">{`Tối đa ${item.maxPerCustomer} suất mỗi khách`}</span>
              </div>
            </div>
          </article>

          <form id={FORM_ID} onSubmit={onSubmit} noValidate>
            <RecipientFields form={form} formError={formError} disabled={busy} />
          </form>
        </div>

        <aside aria-label="Tóm tắt" className="sticky top-4 flex flex-col gap-4 rounded-card border border-border bg-surface p-5">
          <h2 className="border-b border-border pb-4 text-xl leading-7 font-semibold">Tóm tắt</h2>
          {notice ? (
            <Alert variant="destructive">
              <CircleAlert aria-hidden="true" />
              <AlertDescription className="flex flex-col items-start gap-2">
                <span>{notice}</span>
                {traceId ? <span className="text-xs leading-4">Mã tham chiếu: {traceId}</span> : null}
              </AlertDescription>
            </Alert>
          ) : null}
          <dl className="flex flex-col gap-2 border-b border-border pb-4 text-base leading-6">
            <SummaryLine label="Giá sale">
              <span className="font-semibold text-flash">{`${formatMoney(item.salePrice)} / suất`}</span>
            </SummaryLine>
            <SummaryLine label="Số lượng">{quantity}</SummaryLine>
            <SummaryLine label="Phí giao">
              <span className="text-foreground-muted">Tính khi tạo đơn</span>
            </SummaryLine>
            <SummaryLine label="Thanh toán">
              <span className="font-semibold">VNPay</span>
            </SummaryLine>
          </dl>
          <Button type="submit" form={FORM_ID} size="lg" disabled={blocked || busy} data-loading={busy} aria-busy={busy || undefined}>
            {busy ? (
              <>
                <Loader2 className="animate-spin" aria-hidden="true" />
                Đang giữ suất…
              </>
            ) : (
              "Giữ suất và đặt đơn"
            )}
          </Button>
          <p className="text-center text-sm leading-5 text-foreground-muted">
            Suất được giữ trong ít phút để bạn thanh toán. Quá hạn, suất sẽ được trả lại.
          </p>
        </aside>
      </div>
    </div>
  )
}

function SummaryLine({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex items-baseline justify-between gap-4">
      <dt className="text-foreground-muted">{label}</dt>
      <dd className="tabular-nums">{children}</dd>
    </div>
  )
}

function PurchaseSkeleton() {
  return (
    <div role="status" aria-busy="true" aria-label="Đang tải món" className="flex flex-col gap-6">
      <Skeleton className="h-16 w-72" />
      <div className="grid grid-cols-[1fr_340px] items-start gap-6">
        <div className="flex flex-col gap-6">
          <Skeleton className="h-62 rounded-card" />
          <Skeleton className="h-96 rounded-card" />
        </div>
        <Skeleton className="h-80 rounded-card" />
      </div>
    </div>
  )
}
