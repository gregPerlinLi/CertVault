/// <reference types="vite/client" />

declare module "vue" {
  interface GlobalDirectives {
    vAutoHeight: typeof import("@/utils/auto-height").vAutoHeight;
  }
}

export {};
