import { Link } from "react-router"
import { restaurantDishesPath } from "@/features/admin-dishes/adminDishesParams"

export function RestaurantDishesLink({ restaurantId }: { restaurantId: number }) {
  return (
    <Link
      to={restaurantDishesPath(restaurantId)}
      className="self-start text-base leading-6 font-semibold text-action underline-offset-4 hover:text-action-hover hover:underline"
    >
      Xem các món của quán
    </Link>
  )
}
