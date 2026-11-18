import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider } from 'react-router/dom'
import './index.css'
import { router } from '@/app/router'
import { Providers } from '@/app/providers'
import { ErrorState } from '@/components/ErrorState'
import { getAccessToken } from '@/features/auth/session/sessionStore'
import { ConfigError, readApiBaseUrl } from '@/lib/env'
import { configureHttp, installAuthInterceptors } from '@/lib/http'

const root = createRoot(document.getElementById('root')!)

try {
  // Thiếu hoặc sai cấu hình thì hiện màn hình lỗi, không im lặng.
  configureHttp(readApiBaseUrl())
  // Chỉ có getAccessToken ở bước này; làm mới token và hết phiên được nối thêm ở T081.
  installAuthInterceptors({ getAccessToken })
  root.render(
    <StrictMode>
      <Providers>
        <RouterProvider router={router} />
      </Providers>
    </StrictMode>,
  )
} catch (error) {
  if (!(error instanceof ConfigError)) throw error
  root.render(
    <StrictMode>
      <ErrorState title="Chưa cấu hình được ứng dụng" message={error.message} />
    </StrictMode>,
  )
}
