<template>
  <div v-if="store.detail">
    <div class="fp-crumb">
      <button type="button" @click="router.push('/projects')">项目</button>
      <span>/</span>
      <span>{{ store.detail.project.name }}</span>
    </div>
    <div class="page-header">
      <div class="page-header__titles">
        <h1 class="page-header__title">{{ store.detail.project.name }}</h1>
        <p class="page-header__subtitle">先维护工具和模型，再在这里关联项目默认值。任务可以沿用，也可以在启动编码前改选。</p>
      </div>
    </div>
    <el-descriptions :column="2" border class="block">
      <el-descriptions-item label="编码">{{ store.detail.project.code }}</el-descriptions-item>
      <el-descriptions-item label="状态">{{ store.detail.project.status }}</el-descriptions-item>
      <el-descriptions-item label="技术栈">{{ store.detail.project.techStack || '未填' }}</el-descriptions-item>
      <el-descriptions-item label="回灌上限">{{ store.detail.project.feedbackLimit }}</el-descriptions-item>
      <el-descriptions-item label="描述" :span="2">{{ store.detail.project.description || '无' }}</el-descriptions-item>
    </el-descriptions>

    <el-card class="block">
      <template #header>
        <div class="row-between">
          <span class="fp-help-inline">默认绑定：编码工具 → 模型供应商 → 模型 <HelpTip :text="HELP.toolModelBind" /></span>
          <el-button type="primary" :loading="saving" @click="saveDefaults">保存默认值</el-button>
        </div>
      </template>
      <BindChain
        :tools="tools"
        :providers="providers"
        v-model:agent-profile-id="defaultsForm.defaultAgentProfileId"
        v-model:model-provider-id="defaultsForm.defaultModelProviderId"
        v-model:model-id="defaultsForm.defaultModelId"
      />
      <p class="hint">任务启动时可选择「使用项目默认」。换成别的供应商时，模型列表会跟着变，不用手填模型 ID。</p>
    </el-card>

    
    <el-card class="block">
      <template #header>
        <div class="row-between">
          <span>场景预配置</span>
          <el-button type="primary" :loading="savingScene" @click="saveScene">保存场景配置</el-button>
        </div>
      </template>
      <p class="hint" style="margin-top: 0">提前配好产物顺序、默认仓库、分支规则、发布目标分支和编码工具。日常提出需求时直接沿用，不必再选一遍。</p>
      <div class="scene-tabs">
        <el-button
          v-for="item in scenes"
          :key="item.sceneKey"
          :type="item.sceneKey === activeSceneKey ? 'primary' : 'default'"
          @click="selectScene(item.sceneKey)"
        >
          {{ item.name }}
        </el-button>
      </div>
      <el-form v-if="sceneForm" label-width="132px" class="block">
        <el-form-item label="启用">
          <el-switch v-model="sceneForm.enabled" />
        </el-form-item>
        <el-form-item label="产物顺序">
          <div class="artifact-order">
            <div v-for="(key, index) in sceneForm.artifactKeys" :key="key" class="artifact-row">
              <span class="artifact-idx">{{ index + 1 }}</span>
              <span>{{ artifactLabel(key) }}</span>
              <el-button link :disabled="index === 0" @click="moveArtifact(index, -1)">上移</el-button>
              <el-button link :disabled="index === sceneForm.artifactKeys.length - 1" @click="moveArtifact(index, 1)">下移</el-button>
              <el-button
                v-if="optionalArtifactKeys(sceneForm.sceneKey).includes(key as ArtifactKey)"
                link
                @click="removeArtifact(key)"
              >移除</el-button>
            </div>
            <div v-if="missingOptionalKeys.length" class="artifact-row" style="border-style: dashed">
              <span class="hint" style="margin: 0">可加回：</span>
              <el-button
                v-for="key in missingOptionalKeys"
                :key="key"
                link
                type="primary"
                @click="addArtifact(key)"
              >+ {{ artifactLabel(key) }}</el-button>
            </div>
          </div>
        </el-form-item>
        <el-form-item label="默认仓库">
          <el-select v-model="sceneForm.defaultRepositoryId" clearable style="width: 100%">
            <el-option
              v-for="repo in store.detail?.repositories || []"
              :key="repo.id"
              :label="repo.displayName"
              :value="repo.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="分支名规则">
          <el-select v-model="sceneForm.branchNameRule" style="width: 100%" allow-create filterable>
            <el-option label="fp/{requirementCode}（平台默认）" value="fp/{requirementCode}" />
            <el-option label="fp/{requirementCode}-{taskCode}" value="fp/{requirementCode}-{taskCode}" />
            <el-option label="fp/{taskCode}" value="fp/{taskCode}" />
          </el-select>
        </el-form-item>
        <el-form-item label="发布目标分支">
          <el-input v-model="sceneForm.releaseTargetBranch" placeholder="例如 main" />
        </el-form-item>
        <el-form-item label="编码工具与模型">
          <BindChain
            :tools="tools"
            :providers="providers"
            v-model:agent-profile-id="sceneForm.defaultAgentProfileId"
            v-model:model-provider-id="sceneForm.defaultModelProviderId"
            v-model:model-id="sceneForm.defaultModelId"
          />
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="block">
      <template #header>
        <div class="row-between">
          <span class="fp-help-inline">关联仓库 <HelpTip :text="HELP.repoBranch" /></span>
          <el-button type="primary" link @click="showRepo = true">添加仓库</el-button>
        </div>
      </template>
      <el-table :data="store.detail.repositories" empty-text="还没有仓库，创建任务前至少需要一条">
        <el-table-column prop="displayName" label="名称" />
        <el-table-column prop="localDirectoryName" label="检出目录" width="140" />
        <el-table-column prop="defaultBranch" label="基线分支" width="120" />
        <el-table-column prop="providerType" label="托管" width="100" />
        <el-table-column prop="cloneUrl" label="地址" />
      </el-table>
    </el-card>


    <el-card class="block">
      <template #header>
        <div class="row-between">
          <span>项目成员</span>
          <el-button type="primary" link @click="showMember = true">邀请/添加</el-button>
        </div>
      </template>
      <el-alert
        class="block"
        type="info"
        :closable="false"
        show-icon
        title="仅本公司用户。角色为 project-admin 或 member。平台管理员不挂租户、不出现在项目工作台。"
      />
      <el-table :data="members" empty-text="还没有成员（或无权查看）">
        <el-table-column prop="username" label="用户名" width="140" />
        <el-table-column prop="displayName" label="显示名" />
        <el-table-column prop="role" label="角色" width="140" />
        <el-table-column label="操作" width="100">
          <template #default="{ row }">
            <el-button link type="danger" @click="removeMember(row.userId)">移除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-card class="block">
      <template #header>
        <div class="row-between">
          <span>需求</span>
          <el-button type="primary" link @click="showReq = true">新建需求</el-button>
        </div>
      </template>
      <el-table :data="store.requirements" empty-text="还没有需求" @row-click="openRequirement">
        <el-table-column label="名称" min-width="240">
          <template #default="{ row }">
            <div class="name-cell">
              <span v-if="row.code" class="fp-code-chip fp-code-chip--req">{{ row.code }}</span>
              <span>{{ row.title }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <span class="fp-status-tag" :class="'is-' + (row.status === '已发布' || row.status === '已完成' ? 'success' : row.status === '已关闭' || row.status === '已取消' ? 'danger' : row.status === '待验收' ? 'warning' : 'primary')">{{ row.status }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="priority" label="优先级" width="100" />
        <el-table-column label="任务" width="100">
          <template #default="{ row }">{{ row.taskDone }}/{{ row.taskTotal }}</template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="showRepo" title="关联仓库" width="520px">
      <el-form label-width="110px">
        <el-form-item label="显示名称" required>
          <el-input v-model="repoForm.displayName" />
        </el-form-item>
        <el-form-item label="Clone URL" required>
          <el-input v-model="repoForm.cloneUrl" placeholder="https://github.com/owner/repo.git 或 https://gitlab.example.com/group/repo.git" />
        </el-form-item>
        <el-form-item label="检出目录名" required>
          <el-input v-model="repoForm.localDirectoryName" placeholder="如 pay-api，不能含路径" />
        </el-form-item>
        <el-form-item label="基线分支">
          <el-input v-model="repoForm.defaultBranch" placeholder="默认 main" />
        </el-form-item>
        <el-form-item label="托管类型">
          <el-select v-model="repoForm.providerType" style="width: 100%">
            <el-option label="GitLab" value="GITLAB" />
            <el-option label="GitHub" value="GITHUB" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showRepo = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="addRepo">保存</el-button>
      </template>
    </el-dialog>


    <el-dialog v-model="showMember" title="邀请项目成员" width="520px">
      <el-form label-width="100px">
        <el-form-item label="用户名" required>
          <el-input v-model="memberForm.username" placeholder="已有公司用户或新建" />
        </el-form-item>
        <el-form-item label="显示名">
          <el-input v-model="memberForm.displayName" />
        </el-form-item>
        <el-form-item label="初始口令">
          <el-input v-model="memberForm.password" type="password" placeholder="新建用户时必填，≥8 位" show-password />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="memberForm.role" style="width: 100%">
            <el-option label="成员" value="member" />
            <el-option label="项目管理员" value="project-admin" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showMember = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="inviteMember">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="showReq"
      title="新建需求"
      direction="rtl"
      size="46vw"
      append-to-body
      class="fp-create-drawer"
    >
      <p class="hint">在当前项目下提出需求。仓库、分支和编码工具沿用场景预配置。</p>
      <el-form class="fp-create-form" label-width="88px">
        <el-form-item label="标题" required>
          <el-input v-model="reqForm.title" maxlength="256" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-select v-model="reqForm.priority" style="width: 100%">
            <el-option label="高" value="HIGH" />
            <el-option label="中" value="MEDIUM" />
            <el-option label="低" value="LOW" />
          </el-select>
        </el-form-item>
        <el-form-item label="描述" class="fp-create-form__desc">
          <el-input
            v-model="reqForm.description"
            type="textarea"
            resize="none"
            placeholder="用自然语言说明目标和范围即可"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showReq = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="addRequirement">创建</el-button>
      </template>
    </el-drawer>
  </div>
  <el-empty v-else-if="showEmpty" description="没有这个项目或无权查看">
    <el-button @click="backToProjects">返回项目列表</el-button>
  </el-empty>
</template>

<script setup lang="ts">
import HelpTip from '@/components/HelpTip.vue'
import { HELP } from '@/domain/help'
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { apiFetch } from '@/api/http'
import BindChain from '@/components/BindChain.vue'
import { useCatalogOptions } from '@/composables/useCatalogOptions'
import { artifactLabel, optionalArtifactKeys, type ArtifactKey } from '@/domain/artifacts'
import { useProjectsStore } from '@/stores/projects'

const props = defineProps<{ id: string }>()
const store = useProjectsStore()
const router = useRouter()
const catalog = useCatalogOptions()
const providers = catalog.providers
const tools = catalog.tools
const showEmpty = computed(() => !store.detail && !store.loading)
function backToProjects() {
  void router.push('/projects')
}
const showRepo = ref(false)
const showReq = ref(false)
const showMember = ref(false)
const members = ref<{ membershipId: string; userId: string; username: string; displayName: string; role: string }[]>([])
const memberForm = reactive({ username: '', displayName: '', password: '', role: 'member' })
const saving = ref(false)
const savingScene = ref(false)
const scenes = ref<SceneConfig[]>([])
const activeSceneKey = ref('FEATURE')
const sceneForm = ref<SceneConfig | null>(null)

interface SceneConfig {
  sceneKey: string
  name: string
  enabled: boolean
  defaultRepositoryId?: string | null
  branchNameRule: string
  releaseTargetBranch: string
  defaultAgentProfileId?: string | null
  defaultModelProviderId?: string | null
  defaultModelId?: string | null
  artifactKeys: string[]
}
const repoForm = reactive({
  displayName: '',
  cloneUrl: '',
  localDirectoryName: '',
  defaultBranch: 'main',
  providerType: 'GITLAB',
})
function detectProvider(url: string): 'GITHUB' | 'GITLAB' {
  const value = url.trim().toLowerCase()
  if (value.includes('github.com')) {
    return 'GITHUB'
  }
  return 'GITLAB'
}

watch(
  () => repoForm.cloneUrl,
  (url) => {
    if (url && url.trim()) {
      repoForm.providerType = detectProvider(url)
    }
  },
)

const reqForm = reactive({
  title: '',
  description: '',
  priority: 'MEDIUM',
})
const defaultsForm = reactive({
  defaultAgentProfileId: '',
  defaultModelProviderId: '',
  defaultModelId: '',
})

async function refresh() {
  await Promise.all([store.loadDetail(props.id), catalog.load()])
  if (store.detail) {
    defaultsForm.defaultAgentProfileId = store.detail.project.defaultAgentProfileId || ''
    defaultsForm.defaultModelProviderId = store.detail.project.defaultModelProviderId || ''
    defaultsForm.defaultModelId = store.detail.project.defaultModelId || ''
  }
  try {
    members.value = await apiFetch(`/api/v1/projects/${props.id}/members`)
  } catch {
    members.value = []
  }
  await loadScenes()
}

async function loadScenes() {
  try {
    scenes.value = await apiFetch<SceneConfig[]>(`/api/v1/projects/${props.id}/scenes`)
    const current = scenes.value.find((item) => item.sceneKey === activeSceneKey.value) || scenes.value[0]
    if (current) {
      selectScene(current.sceneKey)
    }
  } catch {
    scenes.value = []
    sceneForm.value = null
  }
}

function selectScene(key: string) {
  activeSceneKey.value = key
  const current = scenes.value.find((item) => item.sceneKey === key)
  sceneForm.value = current ? { ...current, artifactKeys: [...(current.artifactKeys || [])] } : null
}

const missingOptionalKeys = computed(() => {
  if (!sceneForm.value) return [] as ArtifactKey[]
  return optionalArtifactKeys(sceneForm.value.sceneKey).filter((key) => !sceneForm.value?.artifactKeys.includes(key))
})

function addArtifact(key: ArtifactKey) {
  if (!sceneForm.value || sceneForm.value.artifactKeys.includes(key)) return
  const keys = [...sceneForm.value.artifactKeys]
  const after = key === 'PROTOTYPE' ? 'REQUIREMENT' : key === 'VISUAL_DESIGN' ? 'PROTOTYPE' : 'VISUAL_DESIGN'
  const fallback = key === 'PROTOTYPE' ? 'DEFECT' : after
  let index = keys.indexOf(after)
  if (index < 0) index = keys.indexOf(fallback)
  keys.splice(index < 0 ? 1 : index + 1, 0, key)
  sceneForm.value.artifactKeys = keys
}

function removeArtifact(key: string) {
  if (!sceneForm.value) return
  sceneForm.value.artifactKeys = sceneForm.value.artifactKeys.filter((item) => item !== key)
}

function moveArtifact(index: number, delta: number) {
  if (!sceneForm.value) return
  const next = index + delta
  if (next < 0 || next >= sceneForm.value.artifactKeys.length) return
  const keys = [...sceneForm.value.artifactKeys]
  const [item] = keys.splice(index, 1)
  keys.splice(next, 0, item)
  sceneForm.value.artifactKeys = keys
}

async function saveScene() {
  if (!sceneForm.value) return
  savingScene.value = true
  try {
    const saved = await apiFetch<SceneConfig>(`/api/v1/projects/${props.id}/scenes/${sceneForm.value.sceneKey}`, {
      method: 'PUT',
      body: JSON.stringify(sceneForm.value),
    })
    ElMessage.success('场景配置已保存，日常提出需求时会直接沿用')
    scenes.value = scenes.value.map((item) => (item.sceneKey === saved.sceneKey ? saved : item))
    selectScene(saved.sceneKey)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    savingScene.value = false
  }
}

async function inviteMember() {
  if (!memberForm.username.trim()) {
    ElMessage.warning('请填写用户名')
    return
  }
  saving.value = true
  try {
    await apiFetch(`/api/v1/projects/${props.id}/members`, {
      method: 'POST',
      body: JSON.stringify({
        username: memberForm.username.trim(),
        displayName: memberForm.displayName.trim() || undefined,
        password: memberForm.password || undefined,
        role: memberForm.role,
      }),
    })
    showMember.value = false
    memberForm.username = ''
    memberForm.displayName = ''
    memberForm.password = ''
    memberForm.role = 'member'
    ElMessage.success('成员已保存')
    await refresh()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '邀请失败')
  } finally {
    saving.value = false
  }
}

async function removeMember(userId: string) {
  saving.value = true
  try {
    await apiFetch(`/api/v1/projects/${props.id}/members/${userId}`, { method: 'DELETE' })
    ElMessage.success('已移除')
    await refresh()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '移除失败')
  } finally {
    saving.value = false
  }
}

async function saveDefaults() {
  saving.value = true
  try {
    await apiFetch(`/api/v1/projects/${props.id}/defaults`, {
      method: 'PATCH',
      body: JSON.stringify({
        defaultAgentProfileId: defaultsForm.defaultAgentProfileId || null,
        defaultModelProviderId: defaultsForm.defaultModelProviderId || null,
        defaultModelId: defaultsForm.defaultModelId || null,
      }),
    })
    ElMessage.success('默认值已保存')
    await refresh()
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  void refresh()
})

watch(
  () => props.id,
  () => {
    void refresh()
  },
)

function openRequirement(row: { id: string }) {
  router.push(`/requirements/${row.id}`)
}

async function addRepo() {
  if (!repoForm.displayName.trim() || !repoForm.cloneUrl.trim() || !repoForm.localDirectoryName.trim()) {
    ElMessage.warning('请填写名称、地址和检出目录')
    return
  }
  saving.value = true
  try {
    await store.addRepository(props.id, { ...repoForm })
    showRepo.value = false
    repoForm.displayName = ''
    repoForm.cloneUrl = ''
    repoForm.localDirectoryName = ''
    repoForm.defaultBranch = 'main'
    repoForm.providerType = 'GITLAB'
    ElMessage.success('仓库已关联')
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function addRequirement() {
  if (!reqForm.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  saving.value = true
  try {
    const created = await store.createRequirement(props.id, {
      title: reqForm.title.trim(),
      description: reqForm.description.trim() || undefined,
      priority: reqForm.priority,
    })
    showReq.value = false
    reqForm.title = ''
    reqForm.description = ''
    reqForm.priority = 'MEDIUM'
    ElMessage.success('需求已创建')
    await router.push(`/requirements/${created.id}`)
  } catch (err) {
    ElMessage.error(err instanceof Error ? err.message : '创建失败')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.block {
  margin-top: 16px;
}
.row-between {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.hint {
  color: var(--fp-color-text-secondary);
  margin: 12px 0 0;
}
.scene-tabs {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.artifact-order {
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 100%;
}
.artifact-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.artifact-idx {
  width: 20px;
  color: var(--fp-color-muted);
}
.name-cell {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
</style>
