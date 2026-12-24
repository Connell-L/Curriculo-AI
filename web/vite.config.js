import react from '@vitejs/plugin-react'
import { defineConfig, loadEnv } from 'vite'

/**
 * Adds a content security policy to the built page, as a <meta> tag because GitHub Pages can't set headers.
 * The development server has none, as Vite's hot reload needs inline scripts and styles.
 */
function contentSecurityPolicy(apiUrl) {
  // Any other address, including an empty one, is on the page's own origin.
  const backend = /^https?:\/\//i.test(apiUrl) ? ` ${new URL(apiUrl).origin}` : ''
  const policy = [
    "default-src 'none'",
    "script-src 'self'",
    "style-src 'self'",
    "font-src 'self'",
    "img-src 'self'",
    `connect-src 'self'${backend}`,
    // Only blob: workers take this policy, so no other kind is allowed. See readPdf.js.
    'worker-src blob:',
    "base-uri 'none'",
    "form-action 'none'",
  ].join('; ')
  return {
    name: 'content-security-policy',
    apply: 'build',
    // Prepended last, so that it comes before every script: it doesn't apply to what is above it.
    transformIndexHtml: {
      order: 'post',
      handler: () => [
        { tag: 'meta', attrs: { 'http-equiv': 'Content-Security-Policy', content: policy }, injectTo: 'head-prepend' },
      ],
    },
  }
}

export default defineConfig(({ mode }) => ({
  plugins: [react(), contentSecurityPolicy(loadEnv(mode, import.meta.dirname).VITE_API_URL ?? '')],
  // Relative asset paths, so the build works under any address, such as a GitHub Pages project site.
  base: './',
  server: {
    // In development, API calls go to the Spring Boot app. The object form keeps the Host header, so the
    // backend sees them as same-origin.
    proxy: { '/api': { target: 'http://localhost:8080' } },
  },
  test: { environment: 'jsdom' },
}))
