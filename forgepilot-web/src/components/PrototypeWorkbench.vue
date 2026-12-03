<template>
  <div class="fp-proto">
    <el-alert
      v-if="workbench?.fallback || workbench?.notice"
      class="block"
      :type="workbench?.fallback ? 'warning' : 'info'"
      show-icon
      :closable="false"
      :title="workbench?.notice || '当前是本地整理的可点击草稿'"
    />
    <div class="fp-proto__workspace">
      <aside class="fp-proto__rail">
        <div class="fp-proto__pane-head">
          <div class="fp-proto__tabs">
            <button type="button" :class="{ 'is-active': leftTab === 'pages' }" @click="leftTab = 'pages'">页面</button>
            <button type="button" :class="{ 'is-active': leftTab === 'blocks' }" @click="leftTab = 'blocks'">组件</button>
            <button type="button" :class="{ 'is-active': leftTab === 'assets' }" @click="leftTab = 'assets'">素材库</button>
          </div>
        </div>
        <div v-show="leftTab === 'pages'" class="fp-proto__scroll">
          <button
            v-for="page in pages"
            :key="page.id"
            type="button"
            class="fp-proto__page"
            :class="{ 'is-active': activePage === page.id }"
            @click="selectPage(page.id)"
          >
            {{ page.label }}
          </button>
          <p v-if="!pages.length" class="hint">还没有识别到页面分区。</p>
        </div>
        <div v-show="leftTab === 'blocks'" class="fp-proto__scroll">
          <p class="hint" style="margin-top: 0">把基础组件拖到中间画布里，再保存为一版。确认后仍只进入设计稿。</p>
          <div ref="blocksHost" class="fp-proto__blocks"></div>
        </div>
        <div v-show="leftTab === 'assets'" class="fp-proto__scroll">
          <p class="hint" style="margin-top: 0">生成和修改会优先使用这些素材。点击即可写入当前原型；图片会以内嵌方式放入预览。</p>
          <section v-for="group in assetGroups" :key="group.kind" class="fp-proto__asset-group">
            <h4>{{ group.label }}</h4>
            <div class="fp-proto__asset-list">
              <button
                v-for="asset in group.items"
                :key="asset.id"
                type="button"
                class="fp-proto__asset"
                :class="`is-${asset.kind.toLowerCase()}`"
                :title="asset.description || asset.name"
                :disabled="busy || !current"
                @click="insertAsset(asset)"
              >
                <span v-if="asset.kind === 'COLOR'" class="fp-proto__swatch" :style="{ background: asset.content || asset.preview || '#007AFF' }"></span>
                <span v-else-if="isSvg(asset.preview)" class="fp-proto__thumb" v-html="asset.preview"></span>
                <img v-else-if="asset.preview" class="fp-proto__thumb-img" :src="asset.preview" :alt="asset.name" />
                <span class="fp-proto__asset-name">{{ asset.name }}</span>
                <span class="fp-proto__asset-insert">插入到原型</span>
              </button>
            </div>
          </section>
          <p v-if="!assets.length && !loadingAssets" class="hint">素材库还是空的。</p>
          <div class="fp-proto__upload">
            <input ref="fileInput" type="file" accept="image/png,image/jpeg,image/gif,image/webp,image/svg+xml" hidden @change="onUpload" />
            <el-button size="small" :disabled="!projectId || uploading || generating" :loading="uploading" @click="fileInput?.click()">上传素材</el-button>
            <span class="hint">图片不超过 2MB。组件和色板目前由平台或项目预置。</span>
          </div>
        </div>
      </aside>

      <section class="fp-proto__preview">
        <div class="fp-proto__pane-head">
          <div>
            <div class="fp-proto__kicker">{{ midMode === 'canvas' && showingCurrent ? '画布' : midMode === 'source' ? '源码' : '预览' }}</div>
            <div class="fp-proto__title">第{{ viewingVersion || workbench?.currentVersionNo || 1 }}版</div>
          </div>
          <div class="fp-proto__head-actions">
            <div class="fp-proto__tabs">
              <button
                type="button"
                :class="{ 'is-active': midMode === 'canvas' }"
                :disabled="!showingCurrent"
                @click="midMode = 'canvas'"
              >
                画布编辑
              </button>
              <button type="button" :class="{ 'is-active': midMode === 'preview' }" @click="midMode = 'preview'">可点击预览</button>
            </div>
            <div class="fp-proto__versions">
              <button
                v-for="version in versions"
                :key="version.versionNo"
                type="button"
                :class="{ 'is-active': viewingVersion === version.versionNo }"
                @click="viewVersion(version.versionNo)"
              >
                第{{ version.versionNo }}版
              </button>
            </div>
          </div>
        </div>
        <div v-if="midMode === 'source' && showingCurrent" class="fp-proto__editor">
          <el-input v-model="editHtml" type="textarea" :disabled="generating" :autosize="{ minRows: 16, maxRows: 32 }" />
        </div>
        <PrototypeCanvasEditor
          v-else-if="midMode === 'canvas' && showingCurrent && current"
          ref="canvasEditor"
          :html="canvasHtml"
          :assets="assets"
          :blocks-host="blocksHost"
          :active-page="activePage"
          @change="onCanvasChange"
          @dirty="canvasDirty = $event"
        />
        <iframe
          v-else
          class="fp-proto__frame"
          sandbox="allow-scripts"
          :srcdoc="previewHtml"
          title="原型图预览"
        ></iframe>
      </section>

      <aside class="fp-proto__thread">
        <div class="fp-proto__pane-head">
          <div>
            <div class="fp-proto__kicker">对话</div>
            <div class="fp-proto__title">修改意见会改当前原型</div>
          </div>
        </div>
        <div class="fp-proto__messages">
          <div v-for="message in messages" :key="message.id" class="fp-proto__msg" :class="`is-${message.role}`">
            <div class="fp-proto__msg-role">{{ message.role === 'user' ? '你' : '系统' }}</div>
            <div class="fp-proto__msg-body">{{ sanitizeDisplayedNotice(message.body) }}</div>
            <div v-if="message.versionNo" class="hint">对应第{{ message.versionNo }}版</div>
          </div>
          <p v-if="!messages.length" class="hint">还没有对话。生成后的说明会出现在这里，你也可以继续提修改意见。</p>
        </div>
        <div class="fp-proto__composer">
          <el-input
            v-model="draft"
            type="textarea"
            :rows="3"
            :disabled="!current || busy"
            placeholder="例如：把棋盘再画清楚一点，并加上悔棋"
            @keydown.enter.exact.prevent="revise"
          />
          <el-button type="primary" :disabled="!current || !draft.trim() || busy" :loading="revising || generating" @click="revise">发送并更新原型</el-button>
        </div>
      </aside>
    </div>

    <div class="fp-artifact-bar">
      <el-button v-if="showingCurrent && midMode === 'canvas'" :disabled="!current || !canvasDirty || generating" :loading="saving" @click="saveCanvas">
        保存画布
      </el-button>
      <el-button :disabled="!current || generating" :type="midMode === 'source' ? 'success' : 'default'" :loading="saving" @click="toggleEdit">
        {{ midMode === 'source' ? '完成编辑' : '编辑源码' }}
      </el-button>
      <el-button
        v-if="canRegenerate"
        :disabled="generating"
        :loading="regenerating || generating"
        @click="regenerateFromSpec"
      >
        {{ regenerateFailed ? '重试：根据需求说明重新生成' : '根据需求说明重新生成' }}
      </el-button>
      <span style="flex: 1"></span>
      <HelpTip :text="HELP.prototypeActions" />
      <el-button v-if="current && item.confirmable" type="primary" :disabled="generating" :loading="confirming" @click="confirm">
        {{ item.confirmLabel || '确认原型图，进入设计稿' }}
      </el-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { apiFetch } from '@/api/http'
import { isFailureNotice, isRegenerateJob, sanitizeDisplayedNotice } from '@/domain/generationNotices'
import { SYNC_GENERATION_TIMEOUT_MS } from '@/domain/generationLock'
import HelpTip from '@/components/HelpTip.vue'
import { HELP } from '@/domain/help'
import PrototypeCanvasEditor from '@/components/PrototypeCanvasEditor.vue'

interface ArtifactVersion {
  versionNo: number
  title?: string
  source?: string
  notice?: string
  createdAt?: string
  current?: boolean
  confirmed?: boolean
  body?: string
}

interface ArtifactMessage {
  id: string
  role: 'user' | 'system' | string
  body: string
  versionNo?: number
  createdAt?: string
}

interface Workbench {
  currentVersionNo?: number
  source?: string
  notice?: string
  fallback?: boolean
  html?: string
  versions?: ArtifactVersion[]
  messages?: ArtifactMessage[]
  pages?: Array<{ id: string; label: string }>
}

interface ArtifactItem {
  key: string
  label: string
  body: string
  confirmable?: boolean
  confirmLabel?: string
  workbench?: Workbench | null
}

interface AssetItem {
  id: string
  kind: string
  name: string
  description?: string
  mimeType?: string
  content?: string | null
  preview?: string | null
  platform?: boolean
}

interface GenerationState {
  jobId?: string
  jobType?: string
  status?: string
  fromArtifactKey?: string
  toArtifactKey?: string
  message?: string
  error?: string
}

interface BoardPayload {
  board: {
    artifacts: ArtifactItem[]
    currentArtifactKey: string
    notices?: string[]
    generation?: GenerationState | null
    status?: string
  }
  notices?: string[]
}

const props = defineProps<{
  requirementId: string
  projectId: string
  item: ArtifactItem
  currentArtifactKey?: string
  requirementStatus?: string
  generation?: GenerationState | null
}>()

const emit = defineEmits<{
  updated: [payload: { board: any; notices?: string[] }]
}>()

const leftTab = ref<'pages' | 'blocks' | 'assets'>('pages')
const midMode = ref<'canvas' | 'preview' | 'source'>('canvas')
const activePage = ref('')
const viewingVersion = ref<number | null>(null)
const editHtml = ref('')
const draft = ref('')
const assets = ref<AssetItem[]>([])
const loadingAssets = ref(false)
const uploading = ref(false)
const revising = ref(false)
const saving = ref(false)
const confirming = ref(false)
const regenerating = ref(false)
const canvasDirty = ref(false)
const canvasHtml = ref('')
const fileInput = ref<HTMLInputElement | null>(null)
const blocksHost = ref<HTMLElement | null>(null)
const canvasEditor = ref<{ currentHtml: () => string } | null>(null)

const workbench = computed(() => props.item.workbench || null)
const versions = computed(() => workbench.value?.versions || [])
const messages = computed(() => workbench.value?.messages || [])
const pages = computed(() => workbench.value?.pages || [{ id: 'main', label: '主页面' }])
const current = computed(() => Boolean(workbench.value?.html || props.item.body))
const generating = computed(
  () => props.generation?.status === 'PENDING' || props.generation?.status === 'RUNNING',
)
const regenerateFailed = computed(
  () => props.generation?.status === 'FAILED' && isRegenerateJob(props.generation?.jobType),
)
const canRegenerate = computed(() => {
  if (props.currentArtifactKey && props.currentArtifactKey !== 'PROTOTYPE') return false
  if (props.requirementStatus === '已关闭' || props.requirementStatus === '已发布' || props.requirementStatus === '已取消') return false
  return Boolean(current.value)
})
const busy = computed(() => revising.value || saving.value || confirming.value || uploading.value || regenerating.value || generating.value)
const showingCurrent = computed(() => {
  const currentNo = workbench.value?.currentVersionNo
  return viewingVersion.value == null || currentNo == null || viewingVersion.value === currentNo
})

const previewHtml = computed(() => {
  if (!showingCurrent.value && viewingVersion.value != null) {
    const match = versions.value.find((item) => item.versionNo === viewingVersion.value)
    if (match?.body) return match.body
  }
  return canvasHtml.value || workbench.value?.html || props.item.body || ''
})

const currentHtml = computed(() => canvasHtml.value || workbench.value?.html || props.item.body || '')

const assetGroups = computed(() => {
  const labels: Record<string, string> = {
    ICON: '图标',
    MARK: '产品标识',
    ILLUSTRATION: '插图',
    IMAGE: '图片',
    COMPONENT: '组件',
    COLOR: '色板',
  }
  const order = ['ICON', 'MARK', 'ILLUSTRATION', 'IMAGE', 'COMPONENT', 'COLOR']
  return order
    .map((kind) => ({
      kind,
      label: labels[kind],
      items: assets.value.filter((item) => item.kind === kind),
    }))
    .filter((group) => group.items.length > 0)
})

function isSvg(value?: string | null) {
  return Boolean(value && value.trim().startsWith('<svg'))
}

function selectPage(id: string) {
  activePage.value = id
}

function viewVersion(versionNo: number) {
  viewingVersion.value = versionNo
  if (versionNo !== workbench.value?.currentVersionNo) {
    midMode.value = 'preview'
  }
}

function onCanvasChange(html: string) {
  canvasHtml.value = html
}

async function loadAssets() {
  if (!props.projectId) return
  loadingAssets.value = true
  try {
    assets.value = await apiFetch<AssetItem[]>(`/api/v1/projects/${props.projectId}/assets`)
  } catch (err) {
    assets.value = []
    ElMessage.error(err instanceof Error ? err.message : '无法加载素材库')
  } finally {
    loadingAssets.value = false
  }
}

async function insertAsset(asset: AssetItem) {
  if (generating.value) return
  try {
    if (canvasDirty.value) {
      await saveCanvas()
    }
    const result = await apiFetch<BoardPayload>(`/api/v1/requirements/${props.requirementId}/artifacts/PROTOTYPE/insert-asset`, {
      method: 'POST',
      body: JSON.stringify({ assetId: asset.id }),
    })
    emit('updated', result)
    ElMessage.success(result.notices?.[0] || result.board?.notices?.[0] || `已处理「${asset.name}」`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '无法写入素材')
  }
}

async function onUpload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file || !props.projectId || generating.value) return
  if (file.size > 2 * 1024 * 1024) {
    ElMessage.warning('图片不能超过 2MB')
    return
  }
  uploading.value = true
  try {
    const data = new FormData()
    data.append('file', file)
    data.append('name', file.name.replace(/\.[^.]+$/, ''))
    const uploaded = await apiFetch<AssetItem>(`/api/v1/projects/${props.projectId}/assets`, { method: 'POST', body: data })
    assets.value = [...assets.value, uploaded]
    ElMessage.success(`已上传「${uploaded.name}」，点击即可插入到当前原型`)
    leftTab.value = 'assets'
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '上传失败')
  } finally {
    uploading.value = false
  }
}

function bodyForRequest() {
  if (midMode.value === 'source') return editHtml.value
  return canvasEditor.value?.currentHtml() || currentHtml.value
}

async function revise() {
  if (generating.value || revising.value) return
  const text = draft.value.trim()
  if (!text) {
    ElMessage.warning('请先写一句修改意见')
    return
  }
  revising.value = true
  try {
    const result = await apiFetch<BoardPayload>(`/api/v1/requirements/${props.requirementId}/artifacts/PROTOTYPE/revise`, {
      method: 'POST',
      body: JSON.stringify({ instruction: text, body: bodyForRequest() }),
      timeoutMs: SYNC_GENERATION_TIMEOUT_MS,
    })
    draft.value = ''
    canvasDirty.value = false
    emit('updated', result)
    const notice = result.notices?.[0] || '原型已按意见更新'
    if (isFailureNotice(notice)) {
      ElMessage.error(notice)
    } else {
      ElMessage.success(notice)
    }
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '未能按意见更新原型')
  } finally {
    revising.value = false
  }
}

async function regenerateFromSpec() {
  if (!canRegenerate.value || generating.value) return
  regenerating.value = true
  try {
    const result = await apiFetch<BoardPayload>(`/api/v1/requirements/${props.requirementId}/artifacts/PROTOTYPE/regenerate`, {
      method: 'POST',
    })
    canvasDirty.value = false
    emit('updated', result)
    ElMessage.success(result.notices?.[0] || '已开始根据需求说明重新生成原型图')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '未能重新生成原型图')
  } finally {
    regenerating.value = false
  }
}

async function saveCanvas() {
  if (generating.value) return
  saving.value = true
  try {
    const result = await apiFetch<BoardPayload>(`/api/v1/requirements/${props.requirementId}/artifacts/PROTOTYPE/save`, {
      method: 'POST',
      body: JSON.stringify({ body: bodyForRequest() }),
    })
    canvasDirty.value = false
    midMode.value = midMode.value === 'source' ? 'canvas' : midMode.value
    emit('updated', result)
    ElMessage.success(result.notices?.[0] || '已保存画布')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function toggleEdit() {
  if (generating.value) return
  if (midMode.value === 'source') {
    await saveCanvas()
    midMode.value = 'canvas'
    return
  }
  editHtml.value = bodyForRequest()
  midMode.value = 'source'
}

async function confirm() {
  if (generating.value) return
  if (midMode.value === 'source' || canvasDirty.value) {
    await saveCanvas()
  }
  confirming.value = true
  try {
    const result = await apiFetch<BoardPayload>(`/api/v1/requirements/${props.requirementId}/artifacts/PROTOTYPE/confirm`, {
      method: 'POST',
      body: JSON.stringify({ body: bodyForRequest() }),
    })
    emit('updated', result)
    ElMessage.success(result.notices?.[0] || '原型图已确认，进入设计稿')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '确认失败')
  } finally {
    confirming.value = false
  }
}

watch(
  () => workbench.value?.currentVersionNo,
  (value) => {
    viewingVersion.value = value ?? null
  },
  { immediate: true },
)

watch(
  () => workbench.value?.html || props.item.body,
  (value) => {
    canvasHtml.value = value || ''
    canvasDirty.value = false
    if (showingCurrent.value && midMode.value !== 'source' && midMode.value !== 'preview') {
      midMode.value = 'canvas'
    }
  },
  { immediate: true },
)

watch(
  () => props.projectId,
  () => {
    void loadAssets()
  },
)

onMounted(() => {
  void loadAssets()
})
</script>
