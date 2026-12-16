import { useEffect, useState } from 'react'

export type Theme = 'dark' | 'light'

const KEY = 'barberbook.theme'

function initialTheme(): Theme {
  return localStorage.getItem(KEY) === 'light' ? 'light' : 'dark'
}

/** Dark by default; the choice is remembered in localStorage and applied as <html data-theme="...">. */
export function useTheme(): [Theme, () => void] {
  const [theme, setTheme] = useState<Theme>(initialTheme)
  useEffect(() => {
    document.documentElement.dataset.theme = theme
    localStorage.setItem(KEY, theme)
  }, [theme])
  return [theme, () => setTheme((t) => (t === 'dark' ? 'light' : 'dark'))]
}
