<script setup lang="ts">
import { Icon } from '@iconify/vue'
import { ref, useId } from 'vue'

const props = withDefaults(
  defineProps<{
    accept: string
    inputLabel: string
    help: string
    file?: File
    fileIcon?: string
    error?: string
    disabled?: boolean
  }>(),
  { fileIcon: 'ph:file-csv' },
)
const emit = defineEmits<{ select: [file: File] }>()
const id = useId()
const dragging = ref(false)

function selectFile(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file && !props.disabled) emit('select', file)
}

function dropFile(event: DragEvent) {
  dragging.value = false
  const file = event.dataTransfer?.files[0]
  if (file && !props.disabled) emit('select', file)
}
</script>

<template>
  <label
    class="csv-upload"
    :class="{ 'has-file': file, 'is-dragging': dragging && !disabled, 'is-invalid': error, 'is-disabled': disabled }"
    @dragover.prevent="dragging = !disabled"
    @dragleave="dragging = false"
    @drop.prevent="dropFile"
  >
    <input
      type="file"
      :accept="accept"
      :aria-label="inputLabel"
      :aria-describedby="error ? id + '-help ' + id + '-error' : id + '-help'"
      :aria-invalid="Boolean(error)"
      :disabled="disabled"
      @change="selectFile"
    />
    <Icon :icon="file ? fileIcon : 'ph:upload-simple'" class="text-link" aria-hidden="true" />
    <strong>{{ file?.name || '拖放文件到这里，或点击上传' }}</strong>
    <span :id="id + '-help'">{{
      file ? (file.size < 1024 ? file.size + ' 字节' : (file.size / 1024).toFixed(1) + ' KB') : help
    }}</span>
    <span v-if="file" class="text-link">更换文件</span>
  </label>
  <p v-if="error" :id="id + '-error'" class="csv-error" role="alert">{{ error }}</p>
</template>

<style scoped>
.csv-upload.has-file {
  min-height: 76px;
  grid-template-columns: 40px minmax(0, 1fr) auto;
  align-items: center;
  justify-items: start;
  background: var(--bx-color-field);
  border-style: solid;
  text-align: left;
}
.has-file svg {
  grid-row: 1/3;
}
.has-file span:last-child {
  grid-column: 3;
  grid-row: 1/3;
}
.csv-upload {
  position: relative;
  display: grid;
  min-height: 186px;
  place-content: center;
  justify-items: center;
  gap: var(--bx-space-2);
  padding: var(--bx-space-3);
  border: 1px dashed var(--bx-color-link);
  border-radius: var(--bx-radius-upload);
  background: var(--bx-color-upload-idle);
  color: var(--bx-text-secondary);
  text-align: center;
  overflow-wrap: anywhere;
}
.csv-upload :deep(svg.iconify) {
  width: 34px;
  height: 34px;
}
.csv-upload span {
  font-size: var(--bx-text-12);
}
.csv-upload input {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  opacity: 0;
  cursor: pointer;
}
.csv-upload:focus-within {
  outline: 2px solid var(--bx-border-focus);
  outline-offset: 2px;
}
.csv-upload:hover {
  border-color: var(--bx-border-input-hover);
}
.csv-upload.is-dragging {
  border-color: var(--bx-border-focus);
  background: var(--bx-color-primary-subtle);
}
.csv-upload.is-disabled {
  border-color: var(--bx-border-default);
  background: var(--bx-color-surface-sunken);
  color: var(--bx-text-disabled);
}
.csv-upload.is-disabled input {
  cursor: not-allowed;
}
.csv-upload.is-invalid {
  border-color: var(--bx-border-danger);
}
.csv-error {
  color: var(--bx-color-danger-fg);
}
</style>
