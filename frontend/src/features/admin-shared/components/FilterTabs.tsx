import { TabButton } from "@/components/TabButton"

export interface FilterTabsProps<S> {
  options: ReadonlyArray<{ value: S; label: string }>
  value: S
  onChange: (value: S) => void
}

/** Hàng nút lọc theo trạng thái. */
export function FilterTabs<S extends string | null>({ options, value, onChange }: FilterTabsProps<S>) {
  return (
    <ul className="flex gap-3" aria-label="Lọc theo trạng thái">
      {options.map((option) => (
        <li key={option.value ?? "all"}>
          <TabButton label={option.label} active={option.value === value} onClick={() => onChange(option.value)} />
        </li>
      ))}
    </ul>
  )
}
