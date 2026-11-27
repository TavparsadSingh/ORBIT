import react from '@vitejs/plugin-react'
import { defineConfig } from 'vitest/config'

export default defineConfig({
  plugins: [react()],
  test: {
    environment: 'jsdom',
    include: ['src/**/*.test.{ts,tsx}'],
    // Pin timezone so date-format assertions are deterministic on any machine.
    env: { TZ: 'UTC' },
  },
})
