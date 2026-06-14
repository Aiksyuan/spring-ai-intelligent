import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';

export default defineConfig({
  plugins: [vue()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: 'http://localhost:8080',
        changeOrigin: true,
      },
    },
  },
  test: {
    environment: 'happy-dom',
    globals: true,
    setupFiles: ['./test/setup.js'],
    poolOptions: {
      threads: {
        execArgv: ['--localstorage-file=/tmp/vitest-ls.json'],
      },
      forks: {
        execArgv: ['--localstorage-file=/tmp/vitest-ls.json'],
      },
    },
  },
});
