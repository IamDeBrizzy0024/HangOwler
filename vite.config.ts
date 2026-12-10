import { defineConfig, type Plugin } from "vite";
import react from "@vitejs/plugin-react";
import { readFileSync, writeFileSync, existsSync } from "node:fs";
import { resolve } from "node:path";

// One id per build. The client embeds it, /version.json publishes it and sw.js carries it, so a new deploy is
// detectable (in the app and by the browser's service-worker update check) even when no other byte changed.
const BUILD_ID = (process.env.GITHUB_SHA ?? "").slice(0, 12) + "-" + Date.now().toString(36);

function buildVersion(): Plugin {
  let outDir = "dist";
  return {
    name: "hangowler-build-version",
    configResolved(config) { outDir = resolve(config.root, config.build.outDir); },
    generateBundle() {
      this.emitFile({ type: "asset", fileName: "version.json", source: JSON.stringify({ id: BUILD_ID, builtAt: new Date().toISOString() }) });
    },
    closeBundle() {
      const sw = resolve(outDir, "sw.js");
      if (existsSync(sw)) writeFileSync(sw, readFileSync(sw, "utf8").replace("__BUILD_ID__", BUILD_ID));
    }
  };
}

export default defineConfig({ plugins: [react(), buildVersion()], define: { __BUILD_ID__: JSON.stringify(BUILD_ID) } });
