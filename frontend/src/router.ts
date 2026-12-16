import { useEffect, useState } from 'react'

// A tiny hash router: "#/shops/3?q=fade" -> path ["shops", "3"], query { q: "fade" }. No extra library.
// Hash URLs also work when the built app is served as plain static files, with no server-side routing.

export interface Route {
  path: string[]
  query: URLSearchParams
}

function currentRoute(): Route {
  const raw = window.location.hash.replace(/^#\/?/, '')
  const [pathPart, queryPart = ''] = raw.split('?', 2)
  return { path: pathPart.split('/').filter(Boolean), query: new URLSearchParams(queryPart) }
}

export function useRoute(): Route {
  const [route, setRoute] = useState(currentRoute)
  useEffect(() => {
    const onChange = () => {
      setRoute(currentRoute())
      window.scrollTo({ top: 0 })
    }
    window.addEventListener('hashchange', onChange)
    return () => window.removeEventListener('hashchange', onChange)
  }, [])
  return route
}

export function go(path: string) {
  window.location.hash = `#${path}`
}

/** Changes the query string without adding a history entry or scrolling (for live search filters). */
export function replaceQuery(path: string, params: Record<string, string | null>) {
  const query = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) if (value) query.set(key, value)
  const text = query.toString()
  history.replaceState(null, '', `#${path}${text ? `?${text}` : ''}`)
}
