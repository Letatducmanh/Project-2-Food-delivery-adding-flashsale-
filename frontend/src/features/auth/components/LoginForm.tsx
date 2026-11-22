import { zodResolver } from "@hookform/resolvers/zod"
import { CircleAlert } from "lucide-react"
import { useEffect, useState } from "react"
import { useForm, useWatch } from "react-hook-form"
import { useNavigate } from "react-router"
import { FormField } from "@/components/FormField"
import { PasswordField } from "@/components/PasswordField"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { applyServerError } from "@/features/auth/formErrors"
import { useLogin } from "@/features/auth/hooks/useLogin"
import { loginSchema, type LoginValues } from "@/features/auth/schemas"
import { normalizeAxiosError } from "@/lib/errors"

const FIELDS = ["email", "password"] as const
const PASSWORD_CLEARED_NOTE = "Vì an toàn, bạn nhập lại mật khẩu."

/**
 * Form đăng nhập. Lỗi theo ô hiện dưới đúng ô; lỗi chung trong `Alert` đầu form.
 * Sai thông tin: xóa ô mật khẩu và đưa con trỏ vào đó, giữ email. Đang gửi: nút khóa và hiện "Đang xử lý…".
 */
export function LoginForm({ prefillEmail }: { prefillEmail?: string }) {
  const navigate = useNavigate()
  const { submit } = useLogin()
  const [formError, setFormError] = useState<string | null>(null)
  const [traceId, setTraceId] = useState<string | undefined>()
  const [passwordCleared, setPasswordCleared] = useState(false)

  const form = useForm<LoginValues>({
    resolver: zodResolver(loginSchema),
    mode: "onTouched",
    defaultValues: { email: prefillEmail ?? "", password: "" },
  })
  const { register, handleSubmit, formState, setValue, setFocus } = form
  const { errors, isSubmitting } = formState
  const passwordValue = useWatch({ control: form.control, name: "password" })

  // Sau đăng ký thành công: điền sẵn email và đưa con trỏ vào ô mật khẩu (idempotent, an toàn với StrictMode).
  useEffect(() => {
    if (!prefillEmail) return
    setValue("email", prefillEmail)
    setFocus("password")
  }, [prefillEmail, setValue, setFocus])

  const onSubmit = handleSubmit(async (values) => {
    setFormError(null)
    setTraceId(undefined)
    setPasswordCleared(false)
    try {
      const destination = await submit(values)
      navigate(destination, { replace: true })
    } catch (error) {
      const applied = applyServerError(normalizeAxiosError(error), form, FIELDS)
      setFormError(applied.formError)
      setTraceId(applied.traceId)
      setPasswordCleared(applied.passwordCleared)
    }
  })

  return (
    <form onSubmit={onSubmit} noValidate className="flex flex-col gap-4">
      {formError ? (
        <Alert variant="destructive">
          <CircleAlert aria-hidden="true" />
          <AlertDescription>
            {formError}
            {traceId ? <span className="mt-1 block text-xs leading-4">Mã tham chiếu: {traceId}</span> : null}
          </AlertDescription>
        </Alert>
      ) : null}
      <FormField
        id="login-email"
        label="Email"
        type="email"
        inputMode="email"
        autoComplete="username"
        autoCapitalize="none"
        spellCheck={false}
        placeholder="ten@example.com"
        error={errors.email?.message}
        {...register("email")}
      />
      <PasswordField
        id="login-password"
        label="Mật khẩu"
        autoComplete="current-password"
        placeholder="Nhập mật khẩu"
        error={errors.password?.message}
        note={passwordCleared && passwordValue === "" ? PASSWORD_CLEARED_NOTE : undefined}
        {...register("password")}
      />
      <Button type="submit" size="lg" className="mt-2 w-full" loading={isSubmitting}>
        Đăng nhập
      </Button>
    </form>
  )
}
