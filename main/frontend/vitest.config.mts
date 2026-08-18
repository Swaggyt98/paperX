import { fileURLToPath } from "node:url";
import { defineConfig } from "vitest/config";

export default defineConfig({
  esbuild: {
    jsx: "automatic",
  },
  test: {
    exclude: ["**/node_modules/**", "**/.git/**", "**/test-results*/**", "src/tests/e2e/**"],
    setupFiles: ["src/tests/setup.ts"],
  },
  resolve: {
    alias: {
      "pdfjs-dist": fileURLToPath(new URL("./src/tests/__mocks__/pdfjs-dist.ts", import.meta.url)),
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
});
