import { useMemo, useSyncExternalStore } from "react"

/** Địa chỉ chỉ tồn tại khi có nơi đang hiện ảnh. */
function objectUrlStore(blob: Blob | null | undefined) {
  let url: string | undefined
  return {
    subscribe(notify: () => void) {
      if (!blob) return () => {}
      const created = URL.createObjectURL(blob)
      url = created
      notify()
      return () => {
        url = undefined
        URL.revokeObjectURL(created)
      }
    },
    getSnapshot: () => url,
  }
}

/** Địa chỉ `blob:` để hiện ảnh đang có trong bộ nhớ; thu hồi khi đổi sang ảnh khác hoặc rời trang. */
export function useObjectUrl(blob: Blob | null | undefined): string | undefined {
  const store = useMemo(() => objectUrlStore(blob), [blob])
  return useSyncExternalStore(store.subscribe, store.getSnapshot)
}
