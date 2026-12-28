import type { ReactNode } from "react"
import { ErrorState } from "@/components/ErrorState"
import { Skeleton } from "@/components/ui/skeleton"
import { RestaurantProfile } from "@/features/merchant-restaurant/components/RestaurantProfile"
import { SubmitProfileForm } from "@/features/merchant-restaurant/components/SubmitProfileForm"
import { useMyRestaurant } from "@/features/merchant-restaurant/hooks/useMyRestaurant"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

/** `/nha-hang/ho-so` (017): chưa có hồ sơ thì khai, có rồi thì xem và sửa theo trạng thái. */
export function MerchantProfilePage() {
  const { data: restaurant, isError, error: raw, refetch } = useMyRestaurant({ watch: true })
  if (restaurant === null) return <SubmitProfileForm />
  if (restaurant) return <RestaurantProfile restaurant={restaurant} />

  if (!isError) {
    return (
      <Frame>
        <ProfileSkeleton />
      </Frame>
    )
  }
  const error = normalizeAxiosError(raw)
  return (
    <Frame>
      <div className="rounded-card border border-border bg-surface">
        <ErrorState
          title="Không tải được hồ sơ quán"
          message={commerceErrorMessage(error, "browse")}
          traceId={error.traceId}
          onRetry={() => void refetch()}
          className="max-w-md items-center py-10 text-center"
        />
      </div>
    </Frame>
  )
}

function Frame({ children }: { children: ReactNode }) {
  return (
    <section className="flex flex-col gap-6">
      <h1 className="text-3xl leading-9 font-bold tracking-tight">Hồ sơ quán</h1>
      {children}
    </section>
  )
}

function ProfileSkeleton() {
  return (
    <div role="status" aria-label="Đang tải hồ sơ quán" className="flex flex-col gap-6">
      <Skeleton className="h-96 rounded-card" />
      <div className="grid grid-cols-[minmax(0,2fr)_minmax(0,1fr)] gap-6">
        <Skeleton className="h-64 rounded-card" />
        <Skeleton className="h-64 rounded-card" />
      </div>
    </div>
  )
}
