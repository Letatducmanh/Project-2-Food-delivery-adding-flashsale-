import { SearchX, Store, UtensilsCrossed } from "lucide-react"
import { Link } from "react-router"
import { EmptyState } from "@/components/EmptyState"
import { StatusBadge } from "@/components/StatusBadge"
import { TabButton } from "@/components/TabButton"
import { Button } from "@/components/ui/button"
import { Skeleton } from "@/components/ui/skeleton"
import { adminDishesPath, adminDishPath, DISH_STATUSES, type AdminDishesParams } from "@/features/admin-dishes/adminDishesParams"
import { canDecideDish } from "@/features/admin-dishes/dishReviewRules"
import { RefreshFailed } from "@/features/admin-dishes/components/RefreshFailed"
import type { DishReview } from "@/features/admin-dishes/hooks/useDishReview"
import { useChosenRestaurant, useRestaurantDishes } from "@/features/admin-dishes/hooks/useRestaurantDishes"
import { QueueView } from "@/features/admin-shared/components/QueueView"
import { REJECT_BUTTON, TABLE_CELL, TABLE_HEAD } from "@/features/admin-shared/styles"
import { ApiError } from "@/lib/errors"
import { formatDateTime, formatMoney } from "@/lib/format"
import { getStatusInfo } from "@/lib/status"
import { cn } from "@/lib/utils"

const COLUMNS = [
  { title: "Món", width: "w-[27%]" },
  { title: "Giá", width: "w-[11%]" },
  { title: "Trạng thái", width: "w-[13%]" },
  { title: "Còn món", width: "w-[11%]" },
  { title: "Cập nhật lúc", width: "w-[16%]" },
] as const

const isMissing = (error: Error | null) => error instanceof ApiError && error.status === 404

export interface RestaurantDishesProps {
  restaurantId: number
  /** Chỗ đang đứng, để trang chi tiết quay về đúng chỗ. */
  place: AdminDishesParams
  review: DishReview
  onMove: (place: Partial<AdminDishesParams>) => void
}

/** Món của một quán ở mọi trạng thái, để tìm và gỡ món vi phạm. */
export function RestaurantDishes({ restaurantId, place, review, onMove }: RestaurantDishesProps) {
  const { status, q, page } = place
  const restaurant = useChosenRestaurant(restaurantId)
  const list = useRestaurantDishes(restaurantId, status, page)
  const here = { tab: "by-restaurant", restaurant: restaurantId, q } as const
  const chooseAnother = () => onMove({ tab: "by-restaurant", q })

  if (isMissing(restaurant.error) || isMissing(list.error)) return <RestaurantMissing onChooseAnother={chooseAnother} />
  return (
    <>
      <section aria-label="Quán đang chọn" className="flex items-center gap-4 rounded-card border border-border bg-surface px-6 py-4">
        <Store className="size-6 shrink-0 text-foreground-muted" aria-hidden="true" strokeWidth={1.75} />
        <div className="min-w-0 flex-1">
          {restaurant.data ? (
            <h2 className="text-xl leading-7 font-semibold wrap-anywhere">{restaurant.data.name}</h2>
          ) : restaurant.errorUpdateCount > 0 ? (
            <p className="text-base leading-6 text-foreground-muted">Chưa tải được tên quán.</p>
          ) : (
            <Skeleton className="h-7 w-64" />
          )}
        </div>
        <Button variant="outline" onClick={chooseAnother}>
          Chọn quán khác
        </Button>
      </section>
      <ul className="flex gap-3" aria-label="Lọc theo trạng thái">
        {[null, ...DISH_STATUSES].map((value) => (
          <li key={value ?? "all"}>
            <TabButton
              label={value ? getStatusInfo("approval", value).label : "Tất cả"}
              active={status === value}
              onClick={() => onMove({ ...here, status: value })}
            />
          </li>
        ))}
      </ul>
      <RefreshFailed list={list} />
      <QueueView
        list={list}
        page={page}
        pagePath={(next) => adminDishesPath({ ...here, status, page: next })}
        onPageChange={(next) => onMove({ ...here, status, page: next })}
        empty={<EmptyState icon={UtensilsCrossed} title={status ? "Không có món nào ở trạng thái này" : "Quán này chưa có món nào"} />}
      >
        {(data) => (
          <div className="overflow-hidden rounded-card border border-border bg-surface">
            <table className="w-full table-fixed text-left" aria-busy={list.isPlaceholder || undefined}>
              <thead className="bg-background">
                <tr>
                  {COLUMNS.map(({ title, width }) => (
                    <th key={title} scope="col" className={`${width} ${TABLE_HEAD}`}>
                      {title}
                    </th>
                  ))}
                  <th scope="col" className={TABLE_HEAD}>
                    <span className="sr-only">Thao tác</span>
                  </th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((dish) => (
                  <tr key={dish.id} className="border-t border-border">
                    <td className={TABLE_CELL}>
                      <span className="line-clamp-2 font-semibold wrap-anywhere" title={dish.name}>
                        {dish.name}
                      </span>
                    </td>
                    <td className={`${TABLE_CELL} tabular-nums`}>{formatMoney(dish.price)}</td>
                    <td className={TABLE_CELL}>
                      <StatusBadge domain="approval" value={dish.approvalStatus} />
                    </td>
                    <td className={cn(TABLE_CELL, !dish.available && "text-foreground-muted")}>{dish.available ? "Còn món" : "Hết món"}</td>
                    <td className={`${TABLE_CELL} tabular-nums`}>{formatDateTime(dish.updatedAt)}</td>
                    <td className={TABLE_CELL}>
                      <div className="flex justify-end gap-3">
                        <Button asChild variant="outline">
                          <Link to={adminDishPath(dish.id, place)}>
                            <span>
                              Xem <span className="sr-only">{dish.name}</span>
                            </span>
                          </Link>
                        </Button>
                        {canDecideDish("remove", dish.approvalStatus) ? (
                          <Button
                            variant="outline"
                            className={REJECT_BUTTON}
                            disabled={review.sending !== null}
                            onClick={(event) => review.start({ kind: "remove", id: dish.id, name: dish.name }, true, event.currentTarget)}
                          >
                            <span>
                              Gỡ món <span className="sr-only">{dish.name}</span>
                            </span>
                          </Button>
                        ) : null}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </QueueView>
    </>
  )
}

/** Mã quán trên địa chỉ sai hoặc không có. */
export function RestaurantMissing({ onChooseAnother }: { onChooseAnother: () => void }) {
  return (
    <div className="rounded-card border border-border bg-surface">
      <EmptyState
        icon={SearchX}
        title="Không tìm thấy quán này"
        action={
          <Button variant="outline" onClick={onChooseAnother}>
            Chọn quán khác
          </Button>
        }
      />
    </div>
  )
}
