/// <reference types="vite/client" />

declare module '*.vue' {
  import type { DefineComponent } from 'vue'
  const component: DefineComponent<object, object, unknown>
  export default component
}

declare module 'grapesjs/locale/zh.js' {
  const messages: Record<string, unknown>
  export default messages
}
