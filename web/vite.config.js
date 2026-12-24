import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  // Relative asset paths, so the build works under any address, such as a GitHub Pages project site.
  base: './',
  server: {
    // In development, API calls go to the Spring Boot app. The object form keeps the Host header, so the
    // backend sees them as same-origin.
    proxy: { '/api': { target: 'http://localhost:8080' } },
  },
  test: { environment: 'jsdom' },
})
