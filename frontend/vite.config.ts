import { fileURLToPath } from 'node:url'
import { defineConfig } from 'vitest/config'
import vue from '@vitejs/plugin-vue'

// `npm run build` writes straight into the backend's static folder, so the
// Spring Boot jar serves the app, the API and the inboxes from one port.
export default defineConfig({
  plugins: [vue()],
  build: {
    outDir: fileURLToPath(new URL('../backend/src/main/resources/static', import.meta.url)),
    emptyOutDir: true,
  },
  server: {
    // `npm run dev` next to `./gradlew bootRun`.
    proxy: { '/api': 'http://localhost:8080', '/h': 'http://localhost:8080' },
  },
  test: {
    environment: 'happy-dom',
  },
})
