import type { Config } from "tailwindcss";

// Tailwind v4 uses CSS @theme blocks; config kept minimal for IDE support.
const config: Config = {
  content: [
    "./src/app/**/*.{ts,tsx}",
    "./src/components/**/*.{ts,tsx}",
    "./src/lib/**/*.{ts,tsx}",
  ],
  theme: { extend: {} },
  plugins: [],
};

export default config;
