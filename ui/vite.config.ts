import { fileURLToPath } from "node:url";
import { defineConfig } from "vite";
const bridge = fileURLToPath(new URL("./src/tauri.ts", import.meta.url));
export default defineConfig({
  base: "./",
  esbuild: { jsx: "automatic" },
  resolve: { alias: { "@tauri-apps/api/core": bridge, "@tauri-apps/api/event": bridge, "@tauri-apps/api/app": bridge } },
  build: { outDir: "../app/src/main/assets/ui", emptyOutDir: true },
});
