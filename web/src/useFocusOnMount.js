import { useEffect, useRef } from 'react'

// Moves keyboard and screen reader users to a new view's heading, since the button they used is gone.
export function useFocusOnMount(enabled = true) {
  const ref = useRef(null)
  useEffect(() => {
    if (enabled) {
      ref.current.focus()
    }
  }, [enabled])
  return ref
}
