import { defineConfig } from 'vitest/config';
import tsconfigPaths from 'vite-tsconfig-paths';

export default defineConfig({
  plugins: [tsconfigPaths()],
  test: {
    globals: true,
    root: './',
    include: ['**/*.e2e-spec.ts'],
    setupFiles: ['./test/setup-e2e.ts'],
    // One Nest app + PGlite at a time (avoids overlapping in-process e2e workers).
    fileParallelism: false,
    maxWorkers: 1,
    pool: 'forks',
  },
});