<template>
  <div class="page-stack workbench">
    <div class="page-header">
      <div class="page-header__titles">
        <h1 class="page-header__title">{{ headingCount ? `今天有 ${headingCount} 件事等你处理` : '今天没有需要你处理的事' }}</h1>
        <p class="page-header__subtitle">场景和绑定已预先配好。你只要确认生成物，或直接改、写一句修改意见。</p>
      </div>
      <div class="page-header__actions">
        <el-input
          v-model="store.searchQuery"
          clearable
          style="width: 240px"
          placeholder="编号、需求或任务"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
        <el-button :loading="store.loading" @click="store.load()">
          <el-icon class="btn-icon"><Refresh /></el-icon>
          刷新
        </el-button>
        <el-button type="primary" @click="openCreate">
          <el-icon class="btn-icon"><Plus /></el-icon>
          提出需求
        </el-button>
      </div>
    </div>

    <div class="toolbar">
      <el-radio-group :model-value="store.scope" @change="onScopeChange">
        <el-radio-button value="waiting">
          待我处理
          <span v-if="store.waitingActionCount" class="tab-badge">{{ store.waitingActionCount }}</span>
        </el-radio-button>
        <el-radio-button value="mine">我的</el-radio-button>
        <el-radio-button value="member">项目内全部</el-radio-button>
      </el-radio-group>
      <span v-if="store.error" class="error">{{ store.error }}</span>
    </div>

    <div class="fp-hero-stats">
      <button
        v-for="tile in tiles"
        :key="tile.key"
        type="button"
        class="fp-hero-stat"
        :class="{ 'is-selected': store.selectedStat === tile.key }"
        @click="toggleStat(tile.key)"
      >
        <span>
          <el-icon><component :is="tile.icon" /></el-icon>
          {{ tile.label }}
        </span>
        <strong>{{ tile.value }}</strong>
      </button>
    </div>

    <section v-if="pipelineRequirements.length" class="fp-card" aria-label="进行中的研发">
      <div class="fp-card__head">
        <span class="fp-card__title">进行中的研发</span>
        <span class="fp-card__hint">每个需求都是一条可视化流水线，当前节点高亮，点击即可打开。</span>
      </div>
      <div class="fp-card__body fp-pipe-list">
        <button
          v-for="row in pipelineRequirements"
          :key="row.id"
          type="button"
          class="fp-pipe-card"
          :class="{ 'is-current': isCurrentCard(row) }"
          @click="openRequirement(row)"
        >
          <div class="fp-pipe-card__top">
            <div>
              <div class="fp-pipe-card__title">
                {{ row.title }}
                <span v-if="row.code" class="fp-code-chip fp-code-chip--req">{{ row.code }}</span>
              </div>
              <div class="fp-pipe-card__meta">
                <span>{{ row.projectName }}</span>
                <span v-if="workingBranch(row)" class="meta-branch">
                  工作分支
                  <BranchPill :name="workingBranch(row)" />
                </span>
                <span v-if="activeTask(row)">
                  <span class="fp-code-chip fp-code-chip--task">{{ activeTask(row)?.code || '任务' }}</span>
                  {{ taskStatusLabel(activeTask(row)?.status || '') }}
                </span>
              </div>
            </div>
            <span class="fp-status-tag" :class="toneClass(row.status)">{{ row.status }}</span>
          </div>
          <p v-if="generationCaption(row)" class="fp-pipe-card__gen" :class="{ 'is-failed': isGenerationFailed(row) }">
            {{ generationCaption(row) }}
          </p>
          <MiniFlow :status="String(row.status)" :scene="row.sceneKey" :generating-key="isGenerating(row) ? row.generationTargetKey || '' : ''" />
        </button>
      </div>
    </section>

    <section v-if="visibleInbox.length" class="fp-card inbox-card" aria-label="需要你处理">
      <div class="fp-card__head">
        <span class="fp-help-inline">
          <span class="fp-card__title">需要你处理</span>
          <HelpTip :text="HELP.inbox" />
        </span>
        <span class="fp-card__count">{{ visibleInbox.length }} 项</span>
      </div>
      <div class="fp-inbox">
        <div v-for="item in visibleInbox" :key="item.kind + item.id" class="fp-inbox__row">
          <div class="fp-inbox__icon" :class="inboxTone(item.action)">
            <el-icon><component :is="inboxIcon(item.action)" /></el-icon>
          </div>
          <div>
            <div class="fp-inbox__title">
              <span>{{ item.title }}</span>
              <span v-if="item.code" class="fp-code-chip" :class="codeClass(item)">{{ item.code }}</span>
              <span v-if="item.kind === 'proposal'" class="fp-status-tag">平台建议</span>
            </div>
            <div class="fp-inbox__summary">{{ item.summary }}</div>
          </div>
          <div class="fp-inbox__actions">
            <template v-if="item.kind === 'proposal'">
              <el-button :loading="actingId === item.id + '-return'" @click="returnInbox(item)">退回</el-button>
              <HelpTip :text="HELP.pmoReturn" />
              <el-button type="primary" :loading="actingId === item.id + '-confirm'" @click="confirmInbox(item)">确认</el-button>
              <HelpTip :text="HELP.pmoConfirm" />
            </template>
            <el-button
              v-else
              :type="item.action === '去处理' ? 'default' : item.action === '去验收' ? 'warning' : 'primary'"
              @click="openInbox(item)"
            >
              {{ item.action }}
            </el-button>
          </div>
        </div>
      </div>
    </section>

    <el-card v-if="showLists" v-loading="store.loading" shadow="never">
      <template #header>
        <div class="card-head">
          <span>需求</span>
          <span class="muted">{{ store.filteredRequirements.length }}</span>
        </div>
      </template>
      <el-table :data="store.filteredRequirements" empty-text="这个筛选下没有需求">
        <el-table-column label="名称" min-width="280">
          <template #default="{ row }">
            <div class="name-cell">
              <span v-if="row.code" class="fp-code-chip fp-code-chip--req">{{ row.code }}</span>
              <span>{{ row.title }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="projectName" label="项目" width="140" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <span class="fp-status-tag" :class="toneClass(row.status)">{{ row.status }}</span>
          </template>
        </el-table-column>
        <el-table-column label="任务进度" width="160">
          <template #default="{ row }">
            <div class="fp-progress">
              <div class="fp-progress__bar" :class="progressClass(row)">
                <span :style="{ width: progressPercent(row.taskDone || 0, row.taskTotal || 0) + '%' }" />
              </div>
              <span>{{ progressText(row) }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="right">
          <template #default="{ row }">
            <el-button v-if="row.status === '待验收'" link type="primary" @click="openRequirement(row)">去验收</el-button>
            <el-button v-else link type="primary" @click="openRequirement(row)">打开</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card v-if="showLists" v-loading="store.loading" shadow="never">
      <template #header>
        <div class="card-head">
          <span>任务</span>
          <span class="muted">{{ store.filteredTasks.length }}</span>
        </div>
      </template>
      <el-table :data="store.filteredTasks" empty-text="这个筛选下没有任务">
        <el-table-column label="名称" min-width="280">
          <template #default="{ row }">
            <div class="name-cell">
              <span v-if="row.code" class="fp-code-chip fp-code-chip--task">{{ row.code }}</span>
              <span>{{ row.title }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="projectName" label="项目" width="140" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <span class="fp-status-tag" :class="toneClass(row.status)">{{ taskStatusLabel(row.status) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="agentLabel" label="Agent" width="140" />
        <el-table-column label="操作" width="100" align="right">
          <template #default="{ row }">
            <el-button v-if="row.status === 'WAITING_APPROVAL'" link type="primary" @click="openTask(row)">去审核</el-button>
            <el-button v-else-if="row.status === 'WAITING_USER'" link type="primary" @click="openTask(row)">去处理</el-button>
            <el-button v-else link type="primary" @click="openTask(row)">打开</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-drawer
      v-model="showCreate"
      title="提出需求"
      direction="rtl"
      size="46vw"
      append-to-body
      class="fp-create-drawer"
    >
      <p class="hint">项目和场景会沿用预配置，不必再选工具、模型或仓库。只需填写标题和描述。</p>
      <el-form class="fp-create-form" label-width="88px">
        <el-form-item label="项目" required>
          <el-select v-model="createForm.projectId" style="width: 100%" @change="onProjectChange">
            <el-option v-for="item in projects" :key="item.id" :label="item.name" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="场景" required>
          <el-select v-model="createForm.sceneKey" style="width: 100%">
            <el-option v-for="item in scenes" :key="item.sceneKey" :label="item.name" :value="item.sceneKey" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="createForm.sceneKey === 'FEATURE'" label="涉及界面">
          <div class="fp-involves-ui">
            <el-switch v-model="createForm.involvesUi" active-text="有界面" inactive-text="无界面" />
            <HelpTip :text="HELP.involvesUi" />
          </div>
        </el-form-item>
        <el-form-item label="标题" required>
          <el-input v-model="createForm.title" maxlength="256" />
        </el-form-item>
        <el-form-item label="描述" class="fp-create-form__desc">
          <el-input
            v-model="createForm.description"
            type="textarea"
            resize="none"
            placeholder="用自然语言说明目标和范围即可"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreate = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="startRequirement">开始</el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { CircleCheck, Plus, Refresh, Search, Stamp, VideoPlay, Warning } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import BranchPill from '@/components/BranchPill.vue'
import HelpTip from '@/components/HelpTip.vue'
import MiniFlow from '@/components/MiniFlow.vue'
import { HELP } from '@/domain/help'
import { isInProgressRequirement } from '@/domain/pipeline'
import { progressPercent, statusTone, taskStatusLabel } from '@/domain/labels'
import { apiFetch } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { useProjectsStore } from '@/stores/projects'
import { useWorkbenchStore } from '@/stores/workbench'
import type { WorkRequirement, WorkTask } from '@/types'

const store = useWorkbenchStore()
const projectsStore = useProjectsStore()
const auth = useAuthStore()
const router = useRouter()
const actingId = ref('')
const showCreate = ref(false)
const creating = ref(false)
const projects = computed(() => projectsStore.items)
const scenes = ref<Array<{ sceneKey: string; name: string; enabled?: boolean }>>([])
const createForm = ref({ projectId: '', sceneKey: 'FEATURE', involvesUi: true, title: '', description: '' })

const headingCount = computed(() => store.waitingActionCount || store.inboxItems.length)

const tiles = computed(() => [
  { key: 'waiting', label: '待我处理', value: store.waitingActionCount || store.inboxItems.length, icon: Warning },
  { key: 'inProgress', label: '进行中的需求', value: inProgressAll.value.length, icon: VideoPlay },
  { key: 'approval', label: '待代码评审', value: store.counts.approval, icon: Stamp },
  { key: 'running', label: '执行中', value: store.counts.running, icon: CircleCheck },
])

const inProgressAll = computed(() =>
  store.visibleRequirements.filter((item) => isInProgressRequirement(String(item.status))),
)

const pipelineRequirements = computed(() => {
  const query = store.searchQuery.trim().toLowerCase()
  let list = inProgressAll.value
  if (query) {
    list = list.filter((item) =>
      [item.code, item.title, item.projectName, item.status].some((part) => (part || '').toLowerCase().includes(query)),
    )
  }
  if (store.selectedStat === 'approval') {
    const ids = new Set(store.filteredTasks.map((item) => item.requirementId))
    list = list.filter((item) => ids.has(item.id) || item.status === '开发中')
  } else if (store.selectedStat === 'running') {
    const ids = new Set(store.filteredTasks.map((item) => item.requirementId))
    list = list.filter((item) => ids.has(item.id))
  }
  return list
})

const visibleInbox = computed(() => {
  if (store.selectedStat === 'approval') {
    return store.inboxItems.filter((item) => item.action === '去审核')
  }
  if (store.selectedStat === 'running') return []
  if (store.selectedStat && store.selectedStat !== 'waiting') return store.inboxItems
  return store.inboxItems
})

const showLists = computed(() => {
  return Boolean(store.searchQuery.trim() || (store.selectedStat && store.selectedStat !== 'waiting' && store.selectedStat !== 'inProgress') || store.scope !== 'waiting')
})

function progressText(row: { id: string; taskDone?: number; taskTotal?: number }) {
  const progress = store.progress(row.id)
  return progress.total === 0 ? '尚未拆任务' : `${progress.done}/${progress.total}`
}

function progressClass(row: { id: string }) {
  const progress = store.progress(row.id)
  if (!progress.total || progress.done === 0) return 'is-empty'
  return progress.done >= progress.total ? '' : 'is-partial'
}

function isGenerating(row: { generationStatus?: string | null }) {
  return row.generationStatus === 'PENDING' || row.generationStatus === 'RUNNING'
}

function isGenerationFailed(row: { generationStatus?: string | null }) {
  return row.generationStatus === 'FAILED'
}

function generationCaption(row: {
  generationStatus?: string | null
  generationTargetKey?: string | null
  generationJobType?: string | null
  generationError?: string | null
}) {
  const regenerating = row.generationJobType === 'REGENERATE'
  if (isGenerating(row)) {
    if (regenerating) {
      return '正在根据需求说明重新生成原型图，完成后会新增一版，不会进入下一环节'
    }
    return row.generationTargetKey ? `正在生成${labelOf(row.generationTargetKey)}，完成后会进入该环节` : '正在后台生成下一环节'
  }
  if (isGenerationFailed(row)) {
    if (regenerating) {
      return `根据需求说明重新生成原型图失败${row.generationError ? `：${row.generationError}` : ''}，已保留当前画布`
    }
    const target = row.generationTargetKey ? `「${labelOf(row.generationTargetKey)}」` : '下一环节'
    return `生成${target}失败${row.generationError ? `：${row.generationError}` : ''}，仍停在当前已确认节点`
  }
  return ''
}

function labelOf(key: string) {
  const labels: Record<string, string> = {
    REQUIREMENT: '需求说明',
    DEFECT: '缺陷说明',
    PROTOTYPE: '原型图',
    VISUAL_DESIGN: '设计稿',
    DESIGN: '设计文档',
    CODING_PR: '编码',
    FIX_PR: '修复',
  }
  return labels[key] || key
}

function toneClass(status: string) {
  const tone = statusTone(status)
  return tone ? `is-${tone}` : ''
}

function workingBranch(row: WorkRequirement) {
  const task = store.tasksFor(row.id).find((item) => item.branchName)
  return task?.branchName || ''
}

function activeTask(row: WorkRequirement): WorkTask | undefined {
  const tasks = store.tasksFor(row.id)
  return (
    tasks.find((item) => item.status === 'WAITING_APPROVAL') ||
    tasks.find((item) => item.status === 'RUNNING' || item.status === 'VERIFYING' || item.status === 'WAITING_USER') ||
    tasks.find((item) => item.status !== 'COMPLETED' && item.status !== 'CANCELLED')
  )
}

function isCurrentCard(row: WorkRequirement) {
  return row.status === '待验收' || activeTask(row)?.status === 'WAITING_APPROVAL'
}

function inboxIcon(action: string) {
  if (action === '去验收') return CircleCheck
  if (action === '去审核') return Stamp
  if (action === '确认创建') return CircleCheck
  return Warning
}

function inboxTone(action: string) {
  if (action === '去验收') return 'is-warning'
  if (action === '确认创建') return 'is-warning'
  if (action === '去审核') return ''
  return ''
}

function codeClass(item: { kind: string; action: string }) {
  if (item.kind === 'task') return 'fp-code-chip--task'
  if (item.action === '去验收') return 'fp-code-chip--req'
  return 'fp-code-chip--req'
}

function openRequirement(row: { id: string }) {
  router.push(`/requirements/${row.id}`)
}

function openTask(row: { id: string }) {
  router.push(`/tasks/${row.id}`)
}

function openInbox(item: { kind: string; id: string; requirementId?: string }) {
  if (item.kind === 'task') {
    router.push(`/tasks/${item.id}`)
    return
  }
  if (item.kind === 'proposal') {
    router.push(`/requirements/${item.requirementId}`)
    return
  }
  router.push(`/requirements/${item.id}`)
}

async function confirmInbox(item: { id: string; requirementId?: string; proposalId?: string; title: string }) {
  if (!item.requirementId || !item.proposalId) return
  actingId.value = item.id + '-confirm'
  try {
    await store.confirmProposal(
      { proposalId: item.proposalId, requirementId: item.requirementId, title: item.title },
      item.title,
    )
    ElMessage.success('已按平台建议创建任务，不会自动启动编码')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '确认失败')
  } finally {
    actingId.value = ''
  }
}

async function returnInbox(item: { id: string; requirementId?: string; proposalId?: string }) {
  if (!item.requirementId || !item.proposalId) return
  try {
    const { value } = await ElMessageBox.prompt(
      '退回后，在情况变化之前不会再出现这条建议。可填写原因（可选）。',
      '退回平台建议',
      {
        confirmButtonText: '退回',
        cancelButtonText: '取消',
        inputPlaceholder: '退回原因（可选）',
        inputValue: '',
      },
    )
    actingId.value = item.id + '-return'
    await store.returnProposal({ proposalId: item.proposalId, requirementId: item.requirementId }, value || '')
    ElMessage.success('已退回平台建议')
  } catch (err) {
    if (err === 'cancel' || err === 'close') return
    ElMessage.error(err instanceof Error ? err.message : '退回失败')
  } finally {
    actingId.value = ''
  }
}

function toggleStat(key: string) {
  store.selectedStat = store.selectedStat === key ? '' : key
  if (key === 'waiting' && store.scope !== 'waiting') {
    void store.load('waiting')
  }
}

function onScopeChange(value: string | number | boolean | undefined) {
  store.selectedStat = ''
  void store.load(value as 'mine' | 'member' | 'waiting')
}

async function openCreate() {
  showCreate.value = true
  if (!projectsStore.items.length) {
    await projectsStore.load()
  }
  if (!createForm.value.projectId && projectsStore.items[0]) {
    createForm.value.projectId = projectsStore.items[0].id
  }
  await loadScenes(createForm.value.projectId)
}

async function onProjectChange() {
  await loadScenes(createForm.value.projectId)
}

async function loadScenes(projectId: string) {
  if (!projectId) {
    scenes.value = [
      { sceneKey: 'FEATURE', name: '新功能' },
      { sceneKey: 'BUGFIX', name: '缺陷修复' },
    ]
    return
  }
  try {
    const list = await apiFetch<Array<{ sceneKey: string; name: string; enabled?: boolean }>>(`/api/v1/projects/${projectId}/scenes`)
    scenes.value = (list || []).filter((item) => item.enabled !== false)
    if (!scenes.value.some((item) => item.sceneKey === createForm.value.sceneKey)) {
      createForm.value.sceneKey = scenes.value[0]?.sceneKey || 'FEATURE'
    }
  } catch {
    scenes.value = [
      { sceneKey: 'FEATURE', name: '新功能' },
      { sceneKey: 'BUGFIX', name: '缺陷修复' },
    ]
  }
}

async function startRequirement() {
  if (!createForm.value.projectId) {
    ElMessage.warning('请选择项目')
    return
  }
  if (!createForm.value.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  creating.value = true
  try {
    const created = await apiFetch<{ id: string }>(`/api/v1/projects/${createForm.value.projectId}/requirements`, {
      method: 'POST',
      body: JSON.stringify({
        title: createForm.value.title.trim(),
        description: createForm.value.description,
        sceneKey: createForm.value.sceneKey || 'FEATURE',
        involvesUi: createForm.value.sceneKey === 'BUGFIX' ? undefined : createForm.value.involvesUi,
      }),
    })
    try {
      await apiFetch(`/api/v1/requirements/${created.id}/artifacts/${createForm.value.sceneKey === 'BUGFIX' ? 'DEFECT' : 'REQUIREMENT'}/generate`, {
        method: 'POST',
        body: JSON.stringify({ instruction: '请根据用户填写的标题和描述，生成结构清楚、可直接确认的需求说明。只写背景、目标、范围和待确认问题等需求内容，不要写入平台/公司/项目规约，也不要写「规范与约束」章节。' }),
      })
    } catch {
      /* 模型不可用时保留用户描述作为初稿，不假装已经生成完成 */
    }
    showCreate.value = false
    createForm.value.title = ''
    createForm.value.description = ''
    createForm.value.involvesUi = true
    ElMessage.success('已按场景生成说明，请确认或修改')
    await router.push(`/requirements/${created.id}`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '创建失败')
  } finally {
    creating.value = false
  }
}

const POLL_MS = 2500
let pollTimer: ReturnType<typeof setInterval> | null = null

function stopWorkbenchPolling() {
  if (pollTimer != null) {
    clearInterval(pollTimer)
    pollTimer = null
  }
}

function startWorkbenchPolling() {
  if (pollTimer != null) return
  pollTimer = setInterval(() => {
    void store.refreshSilent()
  }, POLL_MS)
}

const hasGeneratingRequirement = computed(() =>
  store.visibleRequirements.some((item) => item.generationStatus === 'PENDING' || item.generationStatus === 'RUNNING'),
)

onMounted(() => {
  if (auth.isAuthenticated) {
    void store.load('waiting')
    void projectsStore.load()
  }
})

watch(
  () => auth.isAuthenticated,
  (ok) => {
    if (ok) {
      void store.load('waiting')
    }
  },
)

watch(
  hasGeneratingRequirement,
  (generating) => {
    if (generating) startWorkbenchPolling()
    else stopWorkbenchPolling()
  },
)

onUnmounted(() => {
  stopWorkbenchPolling()
})
</script>

<style scoped>
.fp-pipe-card__gen {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--fp-color-accent, #007aff);
}
.fp-pipe-card__gen.is-failed {
  color: var(--fp-color-danger, #ff3b30);
}
.toolbar {
  display: flex;
  gap: var(--fp-space-3);
  align-items: center;
  flex-wrap: wrap;
}
.error {
  color: var(--fp-color-danger);
}
.tab-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 18px;
  height: 18px;
  margin-left: 6px;
  padding: 0 5px;
  border-radius: 9px;
  background: var(--fp-color-primary);
  color: #fff;
  font-size: 11px;
  line-height: 18px;
}
.card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}
.muted {
  color: var(--fp-color-muted);
  font-weight: 400;
}
.name-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.btn-icon {
  margin-right: 4px;
}
.meta-branch {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.fp-involves-ui {
  display: flex;
  align-items: center;
  gap: 8px;
}
</style>
