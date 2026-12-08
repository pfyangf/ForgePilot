<template>
  <div v-if="board" class="fp-artifact-page" :class="{ 'is-prototype': isHtmlWorkbench }" v-loading="loading">
    <div class="fp-artifact-chrome">
    <div class="fp-crumb">
      <button type="button" @click="router.push('/')">返回</button>
      <span>/</span>
      <button type="button" @click="router.push('/')">工作台</button>
      <span>/</span>
      <span>需求详情</span>
      <span v-if="board.requirementCode" class="fp-code-chip">{{ board.requirementCode }}</span>
    </div>
    <el-alert v-if="error" class="block" type="error" show-icon :closable="false" :title="error" />
    <el-alert
      v-for="notice in notices"
      :key="notice"
      class="block"
      type="success"
      show-icon
      :closable="false"
      :title="notice"
    />
    <el-alert
      v-if="isGenerating"
      class="block"
      type="info"
      show-icon
      :closable="false"
      :title="board.generation?.message || '正在后台生成下一环节，完成后会自动进入。你可以继续浏览工作台。'"
    />
    <el-alert
      v-else-if="generationFailed"
      class="block"
      type="error"
      show-icon
      :closable="false"
      :title="board.generation?.message || board.generation?.error || '生成下一环节失败，仍停在当前已确认节点。'"
    />
    <el-alert
      v-if="board.bindingGaps.length"
      class="block"
      type="warning"
      show-icon
      :closable="false"
      :title="'场景绑定还不完整：' + board.bindingGaps.join('；')"
    >
      <el-button v-if="projectId" link type="primary" @click="router.push(`/projects/${projectId}`)">去项目管理里补全</el-button>
    </el-alert>

    <header class="fp-issue">
      <div class="fp-issue__row">
        <div>
          <span v-if="board.requirementCode" class="fp-code-chip fp-code-chip--req fp-code-chip--lg">{{ board.requirementCode }}</span>
          <span class="fp-status-tag" :class="statusToneClass(board.status)" style="margin-left: 8px">{{ board.status }}</span>
          <span class="fp-status-tag is-primary" style="margin-left: 8px">{{ sceneLabel }}</span>
          <h1 class="fp-issue__title">{{ board.title }}</h1>
          <div class="fp-issue__meta">
            <span>{{ projectName }}</span>
            <template v-if="board.coding?.branchName">
              <span class="dot"></span>
              <span>工作分支</span>
              <BranchPill :name="board.coding.branchName" />
            </template>
            <template v-if="board.scene?.releaseTargetBranch">
              <span class="dot"></span>
              <span>将合并到</span>
              <BranchPill :name="board.scene.releaseTargetBranch" />
            </template>
          </div>
        </div>
        <div v-if="board.closeAction?.closable || board.closeAction?.reopenable" class="fp-issue__actions">
          <el-button v-if="board.closeAction.closable" :disabled="isGenerating" :loading="closing" @click="showCloseDialog = true">
            关闭需求
          </el-button>
          <HelpTip v-if="board.closeAction.closable" :text="HELP.closeRequirement" />
          <el-button v-if="board.closeAction.reopenable" type="primary" :loading="reopening" @click="showReopenDialog = true">
            重新打开
          </el-button>
          <HelpTip v-if="board.closeAction.reopenable" :text="HELP.reopenRequirement" />
        </div>
      </div>
    </header>
    <el-alert
      v-if="board.closeAction?.reopenable"
      class="block"
      type="info"
      show-icon
      :closable="false"
      :title="board.closeAction.hint || '这条需求已关闭。可以重新打开，不会自动开工或自动进入下一环节。'"
    />

    <FlowBoard
      :current-stage="focusedKey"
      :status="board.status"
      :scene="board.sceneKey"
      :artifact-keys="board.scene?.artifactKeys"
      :generating-key="isGenerating ? board.generation?.toArtifactKey : ''"
      :generation-failed-key="generationFailed ? board.generation?.toArtifactKey : ''"
      @select="onSelectArtifact"
    />

    </div>

    <el-card class="block" shadow="never">
      <template #header>
        <div class="row-between">
          <span>{{ focused?.label || '当前生成物' }}</span>
          <span class="hint" style="margin: 0">{{ focused?.hint }}</span>
        </div>
      </template>

      <div class="fp-bind-chips" v-if="board.scene">
        <span class="fp-bind-chip">工具与模型已预绑定</span>
        <span class="fp-bind-chip">仓库 {{ board.scene.defaultRepositoryName || '沿用项目仓库' }}</span>
        <span class="fp-bind-chip">分支 {{ board.scene.branchNamePreview }}</span>
        <span class="fp-bind-chip">发布到 {{ board.scene.releaseTargetBranch }}</span>
      </div>

      <div class="fp-artifact-layout" :class="{ 'is-stacked': isHtmlWorkbench || isCoding || isTest || isRelease }">
      <div class="fp-artifact-main">
      <PrototypeWorkbench
        v-if="isHtmlWorkbench && focused"
        :requirement-id="id"
        :project-id="projectId"
        :artifact-key="focused!.key"
        :item="focused!"
        :generation="board.generation"
        @updated="onWorkbenchUpdated"
      />

      <div v-else-if="isCoding" class="fp-artifact-doc">
        <p>{{ board.coding?.caption || '编码完成后会出现 Draft PR。' }}</p>
        <p v-if="board.coding?.status">任务状态：{{ board.coding.status }} <span v-if="board.coding.taskCode" class="fp-code-chip">{{ board.coding.taskCode }}</span></p>
        <el-table v-if="board.coding?.pullRequests?.length" :data="board.coding.pullRequests" class="block">
          <el-table-column prop="branchName" label="分支" width="200" />
          <el-table-column prop="state" label="状态" width="120" />
          <el-table-column label="链接">
            <template #default="{ row }">
              <a v-if="row.url" :href="row.url" target="_blank" rel="noreferrer">{{ row.url }}</a>
              <span v-else>尚未生成链接</span>
            </template>
          </el-table-column>
        </el-table>
        <p v-else class="hint">还没有 Draft PR。编码仍在进行或尚未启动时，这里会如实显示，不会假装已经完成。</p>
        <el-button v-if="board.coding?.taskId" link type="primary" @click="router.push(`/tasks/${board.coding.taskId}`)">打开任务详情</el-button>
      </div>

      <div v-else-if="isTest" class="fp-artifact-doc">
        <p>{{ board.test?.caption }}</p>
        <p>验证{{ board.test?.verificationPassed ? '已通过' : '尚未通过或尚未完成' }}。</p>
      </div>

      <div v-else-if="isRelease" class="fp-artifact-doc">
        <p>发布不会自动合并。目标分支已按场景预填，确认发布时才会合并。</p>
        <el-form label-width="108px" class="block">
          <el-form-item label="版本号">
            <el-input v-model="releaseVersion" placeholder="例如 v-REQ-DEMO-1" />
          </el-form-item>
          <el-form-item label="发布说明">
            <el-input v-model="releaseNotes" type="textarea" :rows="3" />
          </el-form-item>
          <el-form-item v-for="repo in releaseRepos" :key="repo.projectRepositoryId" :label="repo.displayName || '目标分支'">
            <el-input v-model="releaseTargets[repo.projectRepositoryId]" />
          </el-form-item>
        </el-form>
      </div>

      <div v-else class="fp-artifact-doc" :class="{ 'is-editing': editing }">
        <el-input
          v-if="editing"
          v-model="editBody"
          type="textarea"
          :disabled="isGenerating"
          :autosize="{ minRows: 12, maxRows: 28 }"
        />
        <div v-else class="fp-markdown-body" v-html="previewHtml"></div>
      </div>
      </div>
      <aside v-if="documentReferences.length" class="fp-doc-refs">
        <h2 class="fp-doc-refs__title">文档引用</h2>
        <p class="fp-doc-refs__hint">仅展示全局和当前环节适用的平台、公司、本项目规约。生成时会作为上下文，但不写入正文。</p>
        <button
          v-for="item in documentReferences"
          :key="item.id || `${item.scope}-${item.title}`"
          type="button"
          class="fp-doc-ref"
          @click="openDocumentReference(item)"
        >
          <div class="fp-doc-ref__tags">
            <span class="fp-doc-ref__tag" :class="scopeTagClass(item.scope)">{{ referenceScopeLabel(item.scope) }}</span>
            <span class="fp-doc-ref__tag is-kind">{{ referenceKindLabel(item.kind) }}</span>
            <span class="fp-doc-ref__tag is-kind">{{ effectiveNodeLabel(item.effectiveNode) }}</span>
          </div>
          <div class="fp-doc-ref__title">{{ item.title }}</div>
          <p v-if="referenceExcerpt(item.body)" class="fp-doc-ref__excerpt">{{ referenceExcerpt(item.body) }}</p>
        </button>
      </aside>
      </div>
    </el-card>

    <div v-if="showActionBar" class="fp-artifact-bar">
      <el-button v-if="focused?.editable" :type="editing ? 'success' : 'default'" :disabled="actionLocked" :loading="saving" @click="toggleEdit">
        {{ editing ? '完成编辑' : '直接编辑' }}
      </el-button>
      <el-input
        v-if="focused?.editable"
        v-model="revision"
        :disabled="actionLocked"
        placeholder="写一句修改意见，例如：请把登录改成 SSO"
        @keydown.enter.prevent="applyRevision"
      />
      <el-button v-if="focused?.editable" :disabled="actionLocked || !revision.trim()" :loading="revising || isGenerating" @click="applyRevision">按意见更新</el-button>
      <el-button
        v-if="focused?.confirmable"
        type="primary"
        :disabled="actionLocked"
        :loading="saving || isGenerating"
        @click="confirmCurrent"
      >
        {{ focused.confirmLabel }}
      </el-button>
    </div>
    <p v-else-if="focused && focused.state === 'todo'" class="hint">尚未到达该环节。请先确认当前生成物。</p>
    <p v-else-if="focused && focused.state === 'done'" class="hint">这是已确认的生成物，可回看。当前要处理的动作仍在当前环节。</p>
  </div>
  <el-empty v-else-if="!loading" description="没有这个需求或无权查看">
    <el-button @click="router.push('/')">返回工作台</el-button>
  </el-empty>
  <el-dialog v-model="showCloseDialog" title="关闭需求" width="520px" destroy-on-close>
    <p class="hint" style="margin-top: 0">{{ closeDialogText }}</p>
    <el-input
      v-model="closeReason"
      type="textarea"
      :rows="3"
      maxlength="2000"
      show-word-limit
      placeholder="可选：填写关闭原因"
    />
    <template #footer>
      <el-button @click="showCloseDialog = false">取消</el-button>
      <el-button type="danger" :loading="closing" @click="confirmClose">关闭需求</el-button>
    </template>
  </el-dialog>
  <el-dialog v-model="showReopenDialog" title="重新打开" width="480px" destroy-on-close>
    <p class="hint" style="margin-top: 0">{{ reopenDialogText }}</p>
    <template #footer>
      <el-button @click="showReopenDialog = false">取消</el-button>
      <el-button type="primary" :loading="reopening" @click="confirmReopen">重新打开</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import DOMPurify from 'dompurify'
import { marked } from 'marked'
import BranchPill from '@/components/BranchPill.vue'
import FlowBoard from '@/components/FlowBoard.vue'
import HelpTip from '@/components/HelpTip.vue'
import PrototypeWorkbench from '@/components/PrototypeWorkbench.vue'
import { isFailureNotice, isRegenerateJob } from '@/domain/generationNotices'
import { isNodeActionLocked, msUntilGenerationDeadline, SYNC_GENERATION_TIMEOUT_MS } from '@/domain/generationLock'
import { apiFetch } from '@/api/http'
import { confirmLabel, sceneName, type ArtifactKey } from '@/domain/artifacts'
import { HELP } from '@/domain/help'
import { closeDialogCopy, reopenDialogCopy } from '@/domain/requirementClose'
import { effectiveNodeLabel } from '@/domain/effectiveNode'
import {
  guidanceItemPath,
  referenceExcerpt,
  referenceKindLabel,
  referenceScopeLabel,
  type DocumentReference,
} from '@/domain/documentReferences'
import { statusTone } from '@/domain/labels'

marked.setOptions({ gfm: true, breaks: true })

const props = defineProps<{ id: string }>()
const router = useRouter()

interface PullRequestView {
  directoryName?: string
  url?: string
  externalId?: string
  branchName?: string
  state?: string
  headSha?: string
}

interface ArtifactItem {
  key: ArtifactKey | string
  label: string
  group: string
  state: 'done' | 'current' | 'todo'
  title: string
  body: string
  contentType?: string
  editable: boolean
  confirmable: boolean
  confirmLabel: string
  hint: string
  workbench?: {
    currentVersionNo?: number
    source?: string
    notice?: string
    fallback?: boolean
    html?: string
    versions?: Array<{ versionNo: number; body?: string; current?: boolean; source?: string; notice?: string }>
    messages?: Array<{ id: string; role: string; body: string; versionNo?: number }>
    pages?: Array<{ id: string; label: string }>
  } | null
}

interface ReleaseRepo {
  projectRepositoryId: string
  displayName?: string
  defaultTargetBranch?: string
}

interface ArtifactBoard {
  requirementId: string
  requirementCode: string
  title: string
  status: string
  sceneKey: string
  currentArtifactKey: string
  bindingGaps: string[]
  documentReferences?: DocumentReference[]
  notices?: string[]
  scene?: {
    name: string
    defaultRepositoryName?: string | null
    branchNamePreview: string
    releaseTargetBranch: string
    artifactKeys?: string[]
  }
  current?: ArtifactItem
  artifacts: ArtifactItem[]
  coding?: {
    taskId?: string
    taskCode?: string
    title?: string
    status?: string
    branchName?: string
    pullRequests?: PullRequestView[]
    caption?: string
  }
  test?: {
    caption?: string
    verificationPassed?: boolean
    readyToConfirm?: boolean
  }
  closeAction?: {
    closable: boolean
    reopenable: boolean
    closedFromStatus?: string | null
    closedReason?: string | null
    activeTaskCount?: number
    runningTaskCount?: number
    hint?: string
  }
  generation?: {
    jobId?: string
    jobType?: string
    status?: string
    fromArtifactKey?: string
    toArtifactKey?: string
    message?: string
    error?: string
    startedAt?: string
    finishedAt?: string
    createdAt?: string
    timeoutAt?: string
  } | null
}

const loading = ref(false)
const saving = ref(false)
const revising = ref(false)
const closing = ref(false)
const reopening = ref(false)
const showCloseDialog = ref(false)
const showReopenDialog = ref(false)
const closeReason = ref('')
const error = ref('')
const notices = ref<string[]>([])
const board = ref<ArtifactBoard | null>(null)
const projectId = ref('')
const projectName = ref('')
const focusedKey = ref('')
const editing = ref(false)
const editBody = ref('')
const revision = ref('')
const releaseVersion = ref('')
const releaseNotes = ref('')
const releaseTargets = ref<Record<string, string>>({})
const releaseRepos = ref<ReleaseRepo[]>([])

const focused = computed(() => board.value?.artifacts.find((item) => item.key === focusedKey.value) || board.value?.current || null)
const isCoding = computed(() => focused.value?.key === 'CODING_PR' || focused.value?.key === 'FIX_PR')
const isTest = computed(() => focused.value?.key === 'TEST' || focused.value?.key === 'REGRESSION')
const isRelease = computed(() => focused.value?.key === 'RELEASE')
const isPrototype = computed(() => focused.value?.key === 'PROTOTYPE')
const isHtmlWorkbench = computed(() => {
  const item = focused.value
  if (!item) return false
  if (item.key === 'PROTOTYPE') return true
  if (item.key !== 'VISUAL_DESIGN') return false
  const ct = (item.contentType || '').toLowerCase()
  if (ct.includes('markdown')) return false
  if (ct.includes('html')) return true
  const body = (item.body || '').trimStart().toLowerCase()
  return (
    body.startsWith('<!doctype html') ||
    body.startsWith('<html') ||
    (body.includes('<body') && body.includes('</body>'))
  )
})
const showActionBar = computed(() =>
  Boolean(focused.value && (focused.value.confirmable || focused.value.editable) && !isHtmlWorkbench.value),
)
const isGenerating = computed(
  () => board.value?.generation?.status === 'PENDING' || board.value?.generation?.status === 'RUNNING',
)
const generationFailed = computed(() => board.value?.generation?.status === 'FAILED')
const actionLocked = computed(() =>
  isNodeActionLocked({
    generationStatus: board.value?.generation?.status,
    localBusy: saving.value || revising.value || closing.value,
  }),
)
const POLL_MS = 2500
let pollTimer: ReturnType<typeof setInterval> | null = null
let timeoutTimer: ReturnType<typeof setTimeout> | null = null

function stopPolling() {
  if (pollTimer != null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function startPolling() {
  if (pollTimer != null) return
  pollTimer = setInterval(() => {
    void refreshBoardSilent()
  }, POLL_MS)
}

function stopTimeoutWatch() {
  if (timeoutTimer != null) {
    clearTimeout(timeoutTimer)
    timeoutTimer = null
  }
}

function armTimeoutRefresh() {
  stopTimeoutWatch()
  if (!isGenerating.value) return
  const remaining = msUntilGenerationDeadline(board.value?.generation)
  if (remaining == null) return
  timeoutTimer = setTimeout(() => {
    void refreshBoardSilent()
  }, Math.max(0, remaining))
}
const sceneLabel = computed(() => sceneName(board.value?.sceneKey))
const previewHtml = computed(() => DOMPurify.sanitize(marked.parse(editBody.value || focused.value?.body || '') as string))
const documentReferences = computed(() => board.value?.documentReferences || [])
const closeDialogText = computed(() =>
  board.value?.closeAction?.hint ||
  closeDialogCopy({
    activeTaskCount: board.value?.closeAction?.activeTaskCount,
    runningTaskCount: board.value?.closeAction?.runningTaskCount,
  }),
)
const reopenDialogText = computed(() => board.value?.closeAction?.hint || reopenDialogCopy())

function scopeTagClass(scope: string) {
  if (scope === 'PLATFORM') return 'is-platform'
  if (scope === 'PROJECT') return 'is-project'
  return 'is-tenant'
}

function openDocumentReference(item: DocumentReference) {
  if (!item.id) {
    ElMessage.warning('这条规约还没有可打开的原文')
    return
  }
  void router.push(guidanceItemPath(item.id, projectId.value))
}

function statusToneClass(status: string) {
  const tone = statusTone(status)
  return tone ? `is-${tone}` : 'is-primary'
}

function onSelectArtifact(key: string) {
  focusedKey.value = key
  const item = board.value?.artifacts.find((entry) => entry.key === key)
  editBody.value = item?.body || ''
  editing.value = false
  if (key === 'RELEASE') {
    void loadReleasePlan()
  }
}

async function reload() {
  loading.value = true
  error.value = ''
  try {
    const [detail, next] = await Promise.all([
      apiFetch<{ requirement: { projectId: string; projectName: string; status: string } }>(`/api/v1/requirements/${props.id}`),
      apiFetch<ArtifactBoard>(`/api/v1/requirements/${props.id}/artifact-board`),
    ])
    applyBoard(next, { jumpToCurrent: true })
    projectId.value = detail.requirement.projectId
    projectName.value = detail.requirement.projectName
  } catch (err) {
    board.value = null
    error.value = err instanceof Error ? err.message : '加载失败'
  } finally {
    loading.value = false
  }
}

function applyBoard(next: ArtifactBoard, opts?: { jumpToCurrent?: boolean; announce?: boolean }) {
  const previousStatus = board.value?.generation?.status
  const previousJobType = board.value?.generation?.jobType
  board.value = next
  if (opts?.jumpToCurrent || !focusedKey.value) {
    focusedKey.value = next.currentArtifactKey
  }
  const current = next.artifacts.find((item) => item.key === focusedKey.value) || next.current
  if (!editing.value) {
    editBody.value = current?.body || ''
  }
  if (next.currentArtifactKey === 'RELEASE' || next.status === '已完成') {
    void loadReleasePlan()
  }
  const nextStatus = next.generation?.status
  if (opts?.announce && previousStatus && previousStatus !== 'SUCCEEDED' && previousStatus !== 'FAILED') {
    if (!nextStatus || nextStatus === 'SUCCEEDED') {
      const regenerated = isRegenerateJob(previousJobType)
      notices.value = next.notices?.length
        ? next.notices
        : [
            regenerated
              ? '已根据需求说明重新生成新版原型，上一版仍可在版本切换中查看。'
              : `已生成${current?.label || '下一环节'}，请确认或修改。`,
          ]
      error.value = ''
      focusedKey.value = next.currentArtifactKey
      editBody.value = (next.artifacts.find((item) => item.key === next.currentArtifactKey) || next.current)?.body || ''
      ElMessage.success(notices.value[0])
    } else if (nextStatus === 'FAILED') {
      error.value = next.generation?.message || next.generation?.error || '生成失败'
      ElMessage.error(error.value)
    }
  }
}

async function refreshBoardSilent() {
  try {
    const next = await apiFetch<ArtifactBoard>(`/api/v1/requirements/${props.id}/artifact-board`)
    applyBoard(next, { jumpToCurrent: Boolean(isGenerating.value), announce: true })
  } catch {
    // keep the last board while polling
  }
}

async function loadReleasePlan() {
  try {
    const plan = await apiFetch<{ repositories: ReleaseRepo[] }>(`/api/v1/requirements/${props.id}/release-plan`)
    releaseRepos.value = plan.repositories || []
    const next: Record<string, string> = {}
    for (const repo of releaseRepos.value) {
      next[repo.projectRepositoryId] = releaseTargets.value[repo.projectRepositoryId] || repo.defaultTargetBranch || board.value?.scene?.releaseTargetBranch || 'main'
    }
    releaseTargets.value = next
    if (!releaseVersion.value && board.value?.requirementCode) {
      releaseVersion.value = `v-${board.value.requirementCode}`
    }
    if (!releaseNotes.value && board.value) {
      releaseNotes.value = `发布 ${board.value.requirementCode}：${board.value.title}`
    }
  } catch (err) {
    releaseRepos.value = []
    if (!error.value) {
      error.value = err instanceof Error ? err.message : '无法加载发布计划'
    }
  }
}

async function toggleEdit() {
  if (!focused.value || isGenerating.value) return
  if (editing.value) {
    saving.value = true
    try {
      const result = await apiFetch<{ board: ArtifactBoard; notices?: string[] }>(
        `/api/v1/requirements/${props.id}/artifacts/${focused.value.key}/save`,
        { method: 'POST', body: JSON.stringify({ body: editBody.value }) },
      )
      board.value = result.board
      notices.value = result.notices || ['已保存你在原稿上的修改']
      ElMessage.success(notices.value[0])
      editing.value = false
    } catch (err) {
      error.value = err instanceof Error ? err.message : '保存失败'
      ElMessage.error(error.value)
    } finally {
      saving.value = false
    }
    return
  }
  editing.value = true
  ElMessage.success('已进入直接编辑，改完后可点确认进入下一环节')
}

async function applyRevision() {
  if (actionLocked.value) return
  const text = revision.value.trim()
  if (!text) {
    ElMessage.warning('请先写一句修改意见，例如：请把登录改成 SSO')
    return
  }
  if (!focused.value) return
  revising.value = true
  error.value = ''
  try {
    const result = await apiFetch<{ board: ArtifactBoard; notices?: string[] }>(
      `/api/v1/requirements/${props.id}/artifacts/${focused.value.key}/revise`,
      { method: 'POST', body: JSON.stringify({ instruction: text, body: editBody.value }), timeoutMs: SYNC_GENERATION_TIMEOUT_MS },
    )
    board.value = result.board
    notices.value = result.notices || []
    const current = result.board.artifacts.find((item) => item.key === focused.value?.key)
    editBody.value = current?.body || editBody.value
    revision.value = isFailureNotice(notices.value[0]) ? revision.value : ''
    const notice = notices.value[0] || '生成物已按意见更新'
    if (isFailureNotice(notice)) {
      error.value = notice
      ElMessage.error(notice)
    } else {
      error.value = ''
      ElMessage.success(notice)
    }
  } catch (err) {
    error.value = err instanceof Error ? err.message : '未能按意见重新生成'
    ElMessage.error(error.value)
  } finally {
    revising.value = false
  }
}

async function confirmCurrent() {
  if (!focused.value || isGenerating.value) return
  if (editing.value) {
    await toggleEdit()
  }
  saving.value = true
  error.value = ''
  try {
    const payload: Record<string, unknown> = {
      body: editBody.value,
      title: focused.value.title,
    }
    if (focused.value.key === 'RELEASE') {
      payload.version = releaseVersion.value
      payload.notes = releaseNotes.value
      payload.targets = releaseRepos.value.map((repo) => ({
        projectRepositoryId: repo.projectRepositoryId,
        targetBranch: releaseTargets.value[repo.projectRepositoryId] || repo.defaultTargetBranch || 'main',
      }))
    }
    const result = await apiFetch<{ board: ArtifactBoard; notices?: string[]; startedTaskId?: string }>(
      `/api/v1/requirements/${props.id}/artifacts/${focused.value.key}/confirm`,
      { method: 'POST', body: JSON.stringify(payload) },
    )
    applyBoard(result.board, { jumpToCurrent: true })
    notices.value = result.notices || []
    if (result.board.generation?.status === 'PENDING' || result.board.generation?.status === 'RUNNING') {
      error.value = ''
      ElMessage.success(notices.value[0] || '已确认，正在后台处理下一环节')
    } else {
      ElMessage.success(notices.value[0] || confirmLabel(result.board.currentArtifactKey))
    }
  } catch (err) {
    error.value = err instanceof Error ? err.message : '确认失败'
    ElMessage.error(error.value)
  } finally {
    saving.value = false
  }
}

async function confirmClose() {
  if (!board.value || isGenerating.value) {
    if (isGenerating.value) {
      ElMessage.warning('正在生成中，请待本次完成后再关闭需求')
    }
    return
  }
  closing.value = true
  error.value = ''
  try {
    const result = await apiFetch<{ message?: string; uncancelledTasks?: Array<{ taskCode?: string; message?: string }> }>(
      `/api/v1/requirements/${props.id}/close`,
      {
        method: 'POST',
        body: JSON.stringify({ reason: closeReason.value.trim() || undefined }),
      },
    )
    showCloseDialog.value = false
    closeReason.value = ''
    ElMessage.success(result.message || '需求已关闭')
    if (result.uncancelledTasks?.length) {
      ElMessage.warning(
        result.uncancelledTasks
          .map((item) => item.message || item.taskCode || '有任务未能取消')
          .join('；'),
      )
    }
    await reload()
  } catch (err) {
    error.value = err instanceof Error ? err.message : '关闭需求失败'
    ElMessage.error(error.value)
  } finally {
    closing.value = false
  }
}

async function confirmReopen() {
  if (!board.value) return
  reopening.value = true
  error.value = ''
  try {
    await apiFetch(`/api/v1/requirements/${props.id}/reopen`, { method: 'POST' })
    showReopenDialog.value = false
    ElMessage.success('需求已重新打开，不会自动开工或自动进入下一环节')
    await reload()
  } catch (err) {
    error.value = err instanceof Error ? err.message : '重新打开失败'
    ElMessage.error(error.value)
  } finally {
    reopening.value = false
  }
}

function onWorkbenchUpdated(payload: { board: ArtifactBoard; notices?: string[] }) {
  applyBoard(payload.board)
  notices.value = payload.notices || payload.board.notices || []
  const notice = notices.value[0]
  if (notice && isFailureNotice(notice)) {
    error.value = notice
  } else if (notice) {
    error.value = ''
  }
  editing.value = false
}

watch(
  () => props.id,
  () => {
    stopPolling()
    void reload()
  },
)

watch(
  isGenerating,
  (generating) => {
    if (generating) startPolling()
    else stopPolling()
  },
)

watch(
  () => [isGenerating.value, board.value?.generation?.timeoutAt, board.value?.generation?.startedAt, board.value?.generation?.createdAt],
  () => armTimeoutRefresh(),
)

onMounted(() => {
  void reload()
})

onUnmounted(() => {
  stopPolling()
  stopTimeoutWatch()
})
</script>

<style scoped>
.fp-issue__actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
  padding-top: 4px;
}
</style>
