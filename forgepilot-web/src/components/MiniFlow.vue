<template>
  <div class="fp-mini">
    <div class="fp-mini-flow" aria-hidden="true">
      <template v-for="(node, index) in nodes" :key="node.key">
        <span :class="`is-${nodeVisual(node)}`">
          <GenerationSpinner v-if="nodeVisual(node) === 'generating'" size="sm" />
        </span>
        <i v-if="index < nodes.length - 1" :class="{ 'is-done': node.state === 'done' }"></i>
      </template>
    </div>
    <div class="fp-mini-flow-labels">
      <span v-for="node in nodes" :key="node.key + '-label'">{{ node.label }}</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { miniPipeline, pipelineNodeState, type MiniNode } from '@/domain/pipeline'
import GenerationSpinner from '@/components/GenerationSpinner.vue'

const props = defineProps<{
  status: string
  currentStage?: string
  scene?: string
  generatingKey?: string | null
}>()
const nodes = computed<MiniNode[]>(() => miniPipeline(props.status, props.currentStage, props.scene))

function nodeVisual(node: MiniNode) {
  return pipelineNodeState(node.key, node.state, props.generatingKey)
}
</script>
