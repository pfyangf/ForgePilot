<template>
  <section class="fp-card fp-flow-board" aria-label="可视化研发流程">
    <div class="fp-flow-board__head">
      <div>
        <div class="fp-flow-board__kicker">研发流水线</div>
        <h2 class="fp-flow-board__title">{{ title }}</h2>
      </div>
      <div class="fp-flow-legend">
        <span><i class="done"></i>已完成</span>
        <span><i class="now"></i>进行中</span>
        <span><i class="todo"></i>未开始</span>
        <span><GenerationSpinner size="sm" />生成中</span>
      </div>
    </div>
    <div class="fp-flow-canvas">
      <div class="fp-flow-groups">
        <div v-for="group in groups" :key="group.name" class="fp-flow-group">
          <div class="fp-flow-group__name">{{ group.name }}</div>
          <div class="fp-flow-track">
            <template v-for="(stage, index) in group.artifacts" :key="stage.key">
              <button
                class="fp-flow-node"
                :class="nodeClass(stage)"
                type="button"
                :title="nodeTitle(stage)"
                @click="emit('select', stage.key)"
              >
                <span class="fp-flow-node__orb" aria-hidden="true">
                  <GenerationSpinner v-if="isGenerating(stage)" size="md" />
                  <svg v-else-if="stage.state === 'done'" viewBox="0 0 12 12" fill="none">
                    <path d="M2.2 6.2l2.4 2.4 5.2-5.2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" />
                  </svg>
                  <svg v-else-if="stage.state === 'current'" viewBox="0 0 12 12">
                    <circle cx="6" cy="6" r="2.5" fill="currentColor" />
                  </svg>
                  <svg v-else viewBox="0 0 12 12" fill="none">
                    <circle cx="6" cy="6" r="3.1" stroke="currentColor" stroke-width="1.4" />
                  </svg>
                </span>
                <span class="fp-flow-node__name">{{ nodeLabel(stage) }}</span>
              </button>
              <span
                v-if="index < group.artifacts.length - 1"
                class="fp-flow-edge"
                :class="`is-${edgeOf(stage.key, index, group.artifacts)}`"
              />
            </template>
          </div>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { artifactBoardTitle, artifactGroups, artifactGroupsWithKeys, type ArtifactKey } from '@/domain/artifacts'
import { pipelineNodeState, type NodeVisualState } from '@/domain/pipeline'
import GenerationSpinner from '@/components/GenerationSpinner.vue'

const props = defineProps<{
  currentStage: string
  status?: string
  scene?: string
  title?: string
  artifactKeys?: string[]
  generatingKey?: string
  generationFailedKey?: string
}>()

const emit = defineEmits<{ select: [stage: string] }>()

const groups = computed(() =>
  props.artifactKeys?.length
    ? artifactGroupsWithKeys(props.artifactKeys, props.currentStage as ArtifactKey, props.status || '')
    : artifactGroups(props.scene, props.currentStage as ArtifactKey, props.status || ''),
)
const title = computed(() => props.title || artifactBoardTitle(props.status || '', props.currentStage))

function edgeOf(key: string, index: number, artifacts: Array<{ key: string; state: string }>) {
  if (artifacts[index].state === 'done') return 'done'
  if (artifacts[index].state === 'current') return 'current'
  return 'todo'
}

function isGenerating(stage: { key: string }) {
  return pipelineNodeState(stage.key, 'todo', props.generatingKey) === 'generating'
}

function nodeClass(stage: { key: string; state: string }) {
  const visual = pipelineNodeState(stage.key, stage.state as NodeVisualState, props.generatingKey)
  if (visual === 'generating') return 'is-generating'
  if (props.generationFailedKey && stage.key === props.generationFailedKey) return 'is-gen-failed'
  return `is-${stage.state}`
}

function nodeLabel(stage: { key: string; label: string }) {
  if (props.generationFailedKey && stage.key === props.generationFailedKey) return `${stage.label}（未生成）`
  return stage.label
}

function nodeTitle(stage: { key: string; label: string }) {
  if (props.generatingKey && stage.key === props.generatingKey) return `${stage.label}正在后台生成`
  if (props.generationFailedKey && stage.key === props.generationFailedKey) return `${stage.label}生成失败，仍停在当前已确认节点`
  return stage.label
}
</script>
