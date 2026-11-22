import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider } from 'react-router/dom'
import './index.css'
import { router } from '@/app/router'
import { Providers } from '@/app/providers'
import { ErrorState } from '@/components/ErrorState'
import { expire, getAccessToken, refreshOnce, restoreSession } from '@/features/auth/session/sessionStore'
import { ConfigError, readApiBaseUrl } from '@/lib/env'
import { configureHttp, installAuthInterceptors } from '@/lib/http'

const root = createRoot(document.getElementById('root')!)

try {
  // Thiếu hoặc sai cấu hình thì hiện màn hình lỗi, không im lặng.
  configureHttp(readApiBaseUrl())
  // Nối bộ chặn với kho phiên: gắn token, làm mới một lần khi gặp 401 UNAUTHENTICATED, hết phiên thì expire.
  installAuthInterceptors({ getAccessToken, refresh: refreshOnce, expire })
  // Khôi phục phiên từ localStorage ĐÚNG MỘT LẦN lúc khởi động, trước và ngoài vòng đời React (StrictMode không nhân đôi).
  void restoreSession()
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
