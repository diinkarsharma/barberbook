import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { App } from './App'
import { AuthProvider } from './auth'
import { LiveProvider } from './live'
import { ToastProvider } from './toast'
import './index.css'

// Apply the saved theme before the first paint, so a light-theme user doesn't see a dark flash.
// (An inline <script> in index.html would be faster, but the CSP allows only our own script files.)
document.documentElement.dataset.theme = localStorage.getItem('barberbook.theme') === 'light' ? 'light' : 'dark'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ToastProvider>
      <AuthProvider>
        <LiveProvider>
          <App />
        </LiveProvider>
      </AuthProvider>
    </ToastProvider>
  </StrictMode>,
)
