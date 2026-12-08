<template>
  <div class="fp-gjs">
    <div class="fp-gjs__toolbar">
      <button type="button" :disabled="!canUndo" @click="undo">撤销</button>
      <button type="button" :disabled="!canRedo" @click="redo">重做</button>
      <span class="fp-gjs__sep"></span>
      <button type="button" :class="{ 'is-active': device === 'desktop' }" @click="setDevice('desktop')">桌面</button>
      <button type="button" :class="{ 'is-active': device === 'tablet' }" @click="setDevice('tablet')">平板</button>
      <button type="button" :class="{ 'is-active': device === 'mobile' }" @click="setDevice('mobile')">手机</button>
      <span style="margin-left: auto"></span>
      <HelpTip :text="HELP.prototypeCanvas" />
    </div>
    <div ref="editorEl" class="fp-gjs__editor"></div>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { Editor } from 'grapesjs'
import { composePrototypeHtml, parsePrototypeHtml } from '@/domain/prototypeCanvas'
import HelpTip from '@/components/HelpTip.vue'
import { HELP } from '@/domain/help'

const props = defineProps<{
  html: string
  blocksHost?: HTMLElement | null
  assets?: Array<{ id: string; name: string; preview?: string | null; content?: string | null; kind: string }>
  activePage?: string
}>()

const emit = defineEmits<{
  change: [html: string]
  dirty: [value: boolean]
  select: [value: {
    tag: string
    id: string
    className: string
    dataPage: string
    selector: string
    label: string
    outerHTML: string
  } | null]
}>()

const editorEl = ref<HTMLElement | null>(null)
const canUndo = ref(false)
const canRedo = ref(false)
const device = ref('desktop')

let editor: Editor | null = null
let lastLoaded = ''
let lastExported = ''
let applying = false
let scripts: string[] = []
let title = '原型'

function refreshHistory() {
  if (!editor) return
  canUndo.value = editor.UndoManager.hasUndo()
  canRedo.value = editor.UndoManager.hasRedo()
}

function exportHtml(): string {
  if (!editor) return props.html
  const parsed = parsePrototypeHtml(props.html || lastLoaded)
  const body = editor.getHtml() || parsed.body
  const css = editor.getCss({ avoidProtected: true }) || parsed.css
  let projectJson: string | null = null
  try {
    projectJson = JSON.stringify(editor.getProjectData())
  } catch {
    projectJson = parsed.projectJson
  }
  return composePrototypeHtml({
    title: parsed.title || title,
    css,
    body,
    scripts,
    projectJson,
  })
}

function emitChange() {
  if (!editor || applying) return
  const html = exportHtml()
  lastExported = html
  emit('change', html)
  emit('dirty', true)
  refreshHistory()
}

function loadHtml(html: string) {
  if (!editor) return
  applying = true
  const parsed = parsePrototypeHtml(html || '')
  title = parsed.title || '原型'
  scripts = parsed.scripts
  lastLoaded = html
  lastExported = html
  try {
    if (parsed.projectJson) {
      editor.loadProjectData(JSON.parse(parsed.projectJson))
    } else {
      editor.setStyle(parsed.css || '')
      editor.setComponents(parsed.body || '<div></div>')
    }
  } finally {
    applying = false
    editor.UndoManager.clear()
    refreshHistory()
    emit('dirty', false)
    void nextTick(() => editor?.refresh())
  }
}

function addAssets() {
  if (!editor) return
  const manager = editor.AssetManager
  manager.getAll().reset()
  for (const asset of props.assets || []) {
    const src = asset.preview || asset.content
    if (!src || !src.startsWith('data:') && !src.startsWith('http') && !src.startsWith('/')) {
      if (src && src.startsWith('<svg')) continue
      if (!src) continue
    }
    if (src && (src.startsWith('data:') || src.startsWith('http') || src.startsWith('/'))) {
      manager.add({ src, name: asset.name, type: 'image' })
    }
  }
}

function registerBlocks() {
  if (!editor) return
  const bm = editor.BlockManager
  const existing = ['fp-section', 'fp-heading', 'fp-text', 'fp-button', 'fp-input', 'fp-image', 'fp-divider']
  for (const id of existing) {
    if (bm.get(id)) bm.remove(id)
  }
  bm.add('fp-section', {
    label: '区块',
    category: '基础组件',
    content: '<section data-page="section" style="padding:24px;border:1px dashed #D2D2D7;border-radius:12px;background:#FFFFFF"><h2>区块标题</h2><p style="color:#6E6E73">在这里补充内容</p></section>',
  })
  bm.add('fp-heading', {
    label: '标题',
    category: '基础组件',
    content: '<h1 style="margin:0;font-size:22px;color:#1D1D1F">标题</h1>',
  })
  bm.add('fp-text', {
    label: '文本',
    category: '基础组件',
    content: '<p style="margin:0;color:#1D1D1F;line-height:1.6">一段说明文字</p>',
  })
  bm.add('fp-button', {
    label: '按钮',
    category: '基础组件',
    content:
      '<button type="button" style="height:36px;padding:0 16px;border:0;border-radius:8px;background:#007AFF;color:#fff;font-weight:650">主要操作</button>',
  })
  bm.add('fp-input', {
    label: '输入框',
    category: '基础组件',
    content:
      '<label style="display:flex;flex-direction:column;gap:6px;color:#6E6E73;font-size:13px">标签<input type="text" placeholder="请输入" style="height:36px;padding:0 12px;border:1px solid #D2D2D7;border-radius:8px;background:#FAFAFC" /></label>',
  })
  bm.add('fp-image', {
    label: '图片',
    category: '基础组件',
    content: { type: 'image' },
  })
  bm.add('fp-divider', {
    label: '分割线',
    category: '基础组件',
    content: '<hr style="border:0;border-top:1px solid #D2D2D7;margin:16px 0" />',
  })
}


function describeComponent(component: any) {
  const el = component?.getEl?.() as HTMLElement | undefined
  const attrs = component?.getAttributes?.() || {}
  const tag = String(component?.get?.('tagName') || el?.tagName || 'div').toLowerCase()
  const id = String(attrs.id || el?.id || '')
  const className = String(attrs.class || (typeof el?.className === 'string' ? el.className : '') || '')
  const dataPage = String(attrs['data-page'] || el?.getAttribute?.('data-page') || '')
  const label = String((el?.innerText || attrs['aria-label'] || attrs.title || tag || '').trim().replace(/\s+/g, ' ').slice(0, 80))
  const selector = id
    ? `#${id}`
    : dataPage
      ? `[data-page="${dataPage}"]`
      : className
        ? `${tag}.${className.trim().split(/\s+/)[0]}`
        : tag
  const outerHTML = String((el?.outerHTML || component?.toHTML?.() || '').slice(0, 2500))
  return { tag, id, className, dataPage, selector, label: label || tag, outerHTML }
}

function emitSelection(component: any | undefined) {
  if (!component) {
    emit('select', null)
    return
  }
  emit('select', describeComponent(component))
}

async function initEditor() {
  if (!editorEl.value) return
  const [{ default: grapesjs }, { default: zh }] = await Promise.all([
    import('grapesjs'),
    import('grapesjs/locale/zh.js'),
    import('grapesjs/dist/css/grapes.min.css'),
  ])
  editor = grapesjs.init({
    container: editorEl.value,
    height: '100%',
    width: '100%',
    fromElement: false,
    storageManager: false,
    noticeOnUnload: false,
    telemetry: false,
    cssIcons: '',
    showDevices: false,
    showToolbar: true,
    panels: { defaults: [] },
    i18n: { locale: 'zh', localeFallback: 'en', messages: { zh } },
    deviceManager: {
      devices: [
        { id: 'desktop', name: '桌面', width: '' },
        { id: 'tablet', name: '平板', width: '768px' },
        { id: 'mobile', name: '手机', width: '390px', widthMedia: '480px' },
      ],
    },
    canvas: {
      scripts: [],
      styles: [],
    },
    parser: {
      optionsHtml: {
        allowScripts: false,
        allowUnsafeAttr: false,
        allowUnsafeAttrValue: false,
      },
    },
    blockManager: {
      appendTo: props.blocksHost || undefined,
      blocks: [],
    },
    assetManager: {
      embedAsBase64: true,
      autoAdd: false,
    },
    protectedCss: '* { box-sizing: border-box; } body { margin: 0; background: #F5F5F7; color: #1D1D1F; font-family: "PingFang SC", "Hiragino Sans GB", "Microsoft YaHei", system-ui, sans-serif; }',
  })
  registerBlocks()
  addAssets()
  editor.on('update', () => emitChange())
  editor.on('component:selected', (component) => emitSelection(component))
  editor.on('component:deselected', () => emitSelection(undefined))
  editor.on('undo', () => refreshHistory())
  editor.on('redo', () => refreshHistory())
  editor.on('change:device', () => {
    device.value = editor?.getDevice() || 'desktop'
  })
  if (props.html) loadHtml(props.html)
}

function undo() {
  editor?.UndoManager.undo()
  emitChange()
}

function redo() {
  editor?.UndoManager.redo()
  emitChange()
}

function setDevice(id: string) {
  editor?.setDevice(id)
  device.value = id
}

function selectPage(id: string) {
  if (!editor || !id) return
  const wrapper = editor.getWrapper()
  const found = wrapper?.find(`#${cssEscape(id)}, [data-page="${cssEscape(id)}"]`)?.[0]
  if (found) {
    editor.select(found)
    const el = found.getEl()
    el?.scrollIntoView?.({ block: 'start', behavior: 'smooth' })
  }
}

function cssEscape(value: string) {
  return value.replace(/["\\]/g, '\\$&')
}

function currentHtml() {
  return editor ? exportHtml() : props.html
}

watch(
  () => props.html,
  (value) => {
    if (!value || value === lastExported || value === lastLoaded) return
    loadHtml(value)
  },
)

watch(
  () => props.assets,
  () => addAssets(),
  { deep: true },
)

watch(
  () => props.activePage,
  (id) => {
    if (id) selectPage(id)
  },
)

watch(
  () => props.blocksHost,
  (host) => {
    if (!editor || !host) return
    const rendered = editor.BlockManager.render()
    if (rendered && rendered.parentElement !== host) {
      host.appendChild(rendered)
    }
  },
)

onMounted(async () => {
  await nextTick()
  await initEditor()
})

onBeforeUnmount(() => {
  editor?.destroy()
  editor = null
})

defineExpose({ currentHtml, loadHtml, selectPage })
</script>
