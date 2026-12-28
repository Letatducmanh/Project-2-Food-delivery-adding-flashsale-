import { ArrowDown, ArrowUp, Pencil, Trash2 } from "lucide-react"
import { useEffect, useRef, useState, type FormEvent } from "react"
import { ConfirmDialog } from "@/components/ConfirmDialog"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from "@/components/ui/dialog"
import { Input } from "@/components/ui/input"
import { Skeleton } from "@/components/ui/skeleton"
import type { MenuCategory } from "@/features/merchant-menu-categories/api/types"
import { categoryNameError, movedCategoryIds, type MoveDirection } from "@/features/merchant-menu-categories/categoryRules"
import { useMenuCategories, useMenuCategoryWriter } from "@/features/merchant-menu-categories/hooks/useMenuCategories"
import { commerceErrorMessage } from "@/lib/commerceErrors"
import { normalizeAxiosError } from "@/lib/errors"

export interface CategoryDialogProps {
  open: boolean
  onOpenChange: (open: boolean) => void
  /** Hộp thoại đã đóng: đưa con trỏ về nút đã mở nó. */
  onClosed: () => void
}

interface NameDraft {
  name: string
  error?: string
}

const NEW_NAME = "new"

/** Thêm, đổi tên, sắp xếp, xóa danh mục món. Mỗi lúc một thao tác; danh sách chỉ đổi khi máy chủ đã nhận. */
export function CategoryDialog({ open, onOpenChange, onClosed }: CategoryDialogProps) {
  const { data: categories, isError, isFetching, refetch } = useMenuCategories()
  const writer = useMenuCategoryWriter()
  const [pending, setPending] = useState(false)
  /** Khóa tức thì: hai lần bấm có thể tới trước khi nút kịp vẽ lại. */
  const busy = useRef(false)
  const [problem, setProblem] = useState<string | undefined>(undefined)
  const [draft, setDraft] = useState<NameDraft>({ name: "" })
  const [editing, setEditing] = useState<(NameDraft & { id: number }) | null>(null)
  const [deleting, setDeleting] = useState<MenuCategory | null>(null)
  const [deleteOpen, setDeleteOpen] = useState(false)
  const [deleteError, setDeleteError] = useState<string | undefined>(undefined)

  const content = useRef<HTMLDivElement>(null)
  /** Các điều khiển nên nhận con trỏ, lấy cái đầu tiên còn bấm được. */
  const [focus, setFocus] = useState<string[]>([])
  useEffect(() => {
    focusFirst(content.current, focus)
  }, [focus])

  async function run(action: () => Promise<unknown>): Promise<{ code?: string; text: string } | null> {
    busy.current = true
    setPending(true)
    setProblem(undefined)
    try {
      await action()
      return null
    } catch (raw) {
      const error = normalizeAxiosError(raw)
      return { code: error.code, text: commerceErrorMessage(error, "merchantCategory") }
    } finally {
      busy.current = false
      setPending(false)
    }
  }

  async function move(id: number, direction: MoveDirection) {
    const order = movedCategoryIds((categories ?? []).map((category) => category.id), id, direction)
    if (busy.current || !order) return
    const failure = await run(() => writer.reorder(order))
    if (failure) setProblem(failure.text)
    setFocus(direction === "up" ? [`up-${id}`, `down-${id}`, NEW_NAME] : [`down-${id}`, `up-${id}`, NEW_NAME])
  }

  async function add(event: FormEvent) {
    event.preventDefault()
    if (busy.current) return
    const error = categoryNameError(draft.name)
    const failure = error ? null : await run(() => writer.create(draft.name.trim()))
    if (error) setDraft({ ...draft, error })
    else if (!failure) setDraft({ name: "" })
    else if (isNameError(failure.code)) setDraft({ ...draft, error: failure.text })
    else setProblem(failure.text)
    setFocus([NEW_NAME])
  }

  function stopEditing(id: number) {
    setEditing(null)
    setFocus([`rename-${id}`, NEW_NAME])
  }

  async function rename(event: FormEvent, category: MenuCategory) {
    event.preventDefault()
    if (busy.current || !editing) return
    const name = editing.name.trim()
    if (name === category.name) {
      stopEditing(category.id)
      return
    }
    const error = categoryNameError(name)
    const failure = error ? null : await run(() => writer.rename(category.id, name))
    if (!error && !failure) {
      stopEditing(category.id)
      return
    }
    if (error || isNameError(failure?.code)) setEditing({ ...editing, error: error ?? failure?.text })
    else setProblem(failure?.text)
    setFocus([`edit-${category.id}`, NEW_NAME])
  }

  async function remove() {
    if (busy.current || !deleting || !deleteOpen) return
    setDeleteError(undefined)
    const failure = await run(() => writer.remove(deleting.id))
    if (failure) setDeleteError(failure.text)
    else setDeleteOpen(false)
  }

  function row(category: MenuCategory, index: number, count: number) {
    const { id, name } = category
    const edit = editing?.id === id ? editing : null
    return (
      <li key={id} aria-label={name} className="flex flex-col gap-2 rounded-control border border-border px-3 py-2.5">
        <div className="flex items-center gap-2">
          <Button variant="outline" size="icon" className="size-9" aria-label={`Chuyển ${name} lên`} data-focus={`up-${id}`} disabled={pending || index === 0} onClick={() => void move(id, "up")}>
            <ArrowUp className="size-4" aria-hidden="true" />
          </Button>
          <Button variant="outline" size="icon" className="size-9" aria-label={`Chuyển ${name} xuống`} data-focus={`down-${id}`} disabled={pending || index === count - 1} onClick={() => void move(id, "down")}>
            <ArrowDown className="size-4" aria-hidden="true" />
          </Button>
          {edit ? (
            <form noValidate className="flex min-w-0 flex-1 items-center gap-2" onSubmit={(event) => void rename(event, category)}>
              <Input
                className="h-9"
                aria-label={`Tên mới của ${name}`}
                aria-invalid={edit.error ? true : undefined}
                aria-describedby={edit.error ? "doi-ten-danh-muc-error" : undefined}
                autoComplete="off"
                data-focus={`edit-${id}`}
                disabled={pending}
                value={edit.name}
                onChange={(event) => setEditing({ id, name: event.target.value })}
              />
              <Button type="submit" size="sm" disabled={pending}>
                Lưu
              </Button>
              <Button variant="outline" size="sm" type="button" disabled={pending} onClick={() => stopEditing(id)}>
                Hủy
              </Button>
            </form>
          ) : (
            <>
              <span className="ml-1 line-clamp-2 min-w-0 flex-1 text-base leading-6 font-medium break-words">{name}</span>
              <Button
                variant="ghost"
                size="icon"
                className="size-9 text-foreground-muted"
                aria-label={`Đổi tên ${name}`}
                data-focus={`rename-${id}`}
                disabled={pending}
                onClick={() => {
                  setProblem(undefined)
                  setEditing({ id, name })
                  setFocus([`edit-${id}`])
                }}
              >
                <Pencil className="size-4" aria-hidden="true" />
              </Button>
              <Button
                variant="ghost"
                size="icon"
                className="size-9 text-foreground-muted"
                aria-label={`Xóa ${name}`}
                data-focus={`delete-${id}`}
                disabled={pending}
                onClick={() => {
                  setProblem(undefined)
                  setDeleteError(undefined)
                  setDeleting(category)
                  setDeleteOpen(true)
                }}
              >
                <Trash2 aria-hidden="true" />
              </Button>
            </>
          )}
        </div>
        {edit?.error ? (
          <div className="pl-22">
            <FieldError id="doi-ten-danh-muc-error" text={edit.error} />
          </div>
        ) : null}
      </li>
    )
  }

  return (
    <>
      <Dialog open={open} onOpenChange={(next) => (pending ? undefined : onOpenChange(next))}>
        <DialogContent
          ref={content}
          className="max-w-[30rem] gap-5 p-6"
          onCloseAutoFocus={(event) => {
            event.preventDefault()
            onClosed()
          }}
          onEscapeKeyDown={(event) => {
            // Đang đổi tên thì Esc chỉ hủy việc đổi tên.
            if (!editing) return
            event.preventDefault()
            if (!pending) stopEditing(editing.id)
          }}
        >
          <DialogHeader className="gap-1 pr-10">
            <DialogTitle className="text-xl">Danh mục món</DialogTitle>
            <DialogDescription>Khách thấy thực đơn theo đúng thứ tự này.</DialogDescription>
          </DialogHeader>
          {problem ? (
            <Alert variant="destructive">
              <AlertDescription>{problem}</AlertDescription>
            </Alert>
          ) : null}
          {categories === undefined ? (
            isError ? (
              <div className="flex items-center justify-between gap-3 rounded-control border border-border px-4 py-3">
                <p className="text-base leading-6">Chưa tải được danh mục.</p>
                <Button variant="outline" size="sm" disabled={isFetching} onClick={() => void refetch()}>
                  Thử lại
                </Button>
              </div>
            ) : (
              <div role="status" aria-busy="true" aria-label="Đang tải danh mục" className="flex flex-col gap-2">
                <Skeleton className="h-14" />
                <Skeleton className="h-14" />
              </div>
            )
          ) : categories.length === 0 ? (
            <p className="rounded-control border border-dashed border-input px-4 py-6 text-center text-base leading-6 text-foreground-muted">Chưa có danh mục nào</p>
          ) : (
            // Đệm và lề âm bằng nhau: vòng focus của nút ở mép không bị khung cuộn cắt.
            <ul className="-m-1 flex max-h-[min(22rem,45dvh)] flex-col gap-2 overflow-y-auto p-1">
              {categories.map((category, index) => row(category, index, categories.length))}
            </ul>
          )}
          <div className="flex flex-col gap-2">
            <form noValidate className="flex items-center gap-3" onSubmit={(event) => void add(event)}>
              <Input
                aria-label="Tên danh mục mới"
                placeholder="Tên danh mục mới"
                aria-invalid={draft.error ? true : undefined}
                aria-describedby={draft.error ? "danh-muc-moi-error" : undefined}
                autoComplete="off"
                data-focus={NEW_NAME}
                disabled={pending}
                value={draft.name}
                onChange={(event) => setDraft({ name: event.target.value })}
              />
              <Button type="submit" variant="outline" disabled={pending}>
                Thêm
              </Button>
            </form>
            {draft.error ? <FieldError id="danh-muc-moi-error" text={draft.error} /> : null}
            <p className="text-sm leading-5 text-foreground-muted">Xóa danh mục không xóa món. Món sẽ chuyển sang chưa có danh mục.</p>
          </div>
        </DialogContent>
      </Dialog>
      {deleting ? (
        <ConfirmDialog
          open={deleteOpen}
          onOpenChange={setDeleteOpen}
          title={`Xóa danh mục ${deleting.name}?`}
          description="Món trong danh mục không bị xóa, chỉ chuyển sang chưa có danh mục."
          confirmLabel="Xóa danh mục"
          destructive
          pending={pending}
          error={deleteError}
          onConfirm={() => void remove()}
          onCloseAutoFocus={(event) => {
            event.preventDefault()
            focusFirst(content.current, [`delete-${deleting.id}`, NEW_NAME])
          }}
        />
      ) : null}
    </>
  )
}

function isNameError(code: string | undefined): boolean {
  return code === "CATEGORY_NAME_TAKEN" || code === "VALIDATION_ERROR"
}

function focusFirst(root: HTMLElement | null, keys: string[]) {
  for (const key of keys) {
    const target = root?.querySelector<HTMLElement>(`[data-focus="${key}"]:not(:disabled)`)
    if (target) {
      target.focus()
      return
    }
  }
}

function FieldError({ id, text }: { id: string; text: string }) {
  return (
    <p id={id} role="alert" className="text-sm leading-5 text-destructive">
      {text}
    </p>
  )
}
