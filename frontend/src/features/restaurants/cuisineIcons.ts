import {
  CakeSlice,
  Coffee,
  CookingPot,
  CupSoda,
  Drumstick,
  Fish,
  Flame,
  Leaf,
  Pizza,
  Popcorn,
  Sandwich,
  Soup,
  UtensilsCrossed,
  type LucideIcon,
} from "lucide-react"

// Biểu tượng loại hình theo slug của database/restaurant-service/V2__seed_cuisine_types.sql (D115).
// Không dùng trường `icon` của API: đường /icons/cuisine/*.svg không được phục vụ ở đâu.
const CUISINE_ICONS: Record<string, LucideIcon> = {
  com: CookingPot,
  "bun-pho-mien": Soup,
  "banh-mi-xoi": Sandwich,
  "do-an-vat": Popcorn,
  "tra-sua-do-uong": CupSoda,
  "ca-phe": Coffee,
  "lau-nuong": Flame,
  "ga-ran-fastfood": Drumstick,
  "pizza-mon-au": Pizza,
  "mon-chay": Leaf,
  "banh-ngot": CakeSlice,
  "hai-san": Fish,
}

/** Biểu tượng của loại hình; slug lạ → `UtensilsCrossed`. */
export function cuisineIcon(slug: string): LucideIcon {
  return CUISINE_ICONS[slug] ?? UtensilsCrossed
}
