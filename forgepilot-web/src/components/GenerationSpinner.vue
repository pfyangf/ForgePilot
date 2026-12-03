<template>
  <span class="fp-gen-spinner" :class="`is-${size}`" aria-hidden="true"></span>
</template>

<script setup lang="ts">
withDefaults(
  defineProps<{
    size?: 'sm' | 'md'
  }>(),
  { size: 'sm' },
)
</script>
