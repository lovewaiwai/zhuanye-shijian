<script setup lang="ts">
import { onMounted, onBeforeUnmount, ref, watch } from 'vue'
import * as monaco from 'monaco-editor/esm/vs/editor/editor.api'
import 'monaco-editor/esm/vs/basic-languages/cpp/cpp.contribution'
import 'monaco-editor/esm/vs/editor/contrib/bracketMatching/browser/bracketMatching'
import 'monaco-editor/esm/vs/editor/contrib/find/browser/findController'
import Worker from 'monaco-editor/esm/vs/editor/editor.worker?worker'

const props = defineProps<{ modelValue: string; font: number }>()
const emit = defineEmits<{ 'update:modelValue': [string] }>()
const mount = ref<HTMLElement>()
let editor: monaco.editor.IStandaloneCodeEditor | undefined
onMounted(() => {
  self.MonacoEnvironment = { getWorker: () => new Worker() }
  monaco.editor.defineTheme('teaching-night', {
    base: 'vs-dark',
    inherit: true,
    rules: [
      { token: 'keyword', foreground: '77D5FF' },
      { token: 'string', foreground: 'FFD398' },
      { token: 'comment', foreground: '829CAF' },
    ],
    colors: {
      'editor.background': '#102330',
      'editor.lineHighlightBackground': '#183543',
      'editorLineNumber.foreground': '#7995a8',
      'editorCursor.foreground': '#61E2C3',
    },
  })
  editor = monaco.editor.create(mount.value!, {
    value: props.modelValue,
    language: 'cpp',
    theme: 'teaching-night',
    automaticLayout: true,
    minimap: { enabled: false },
    fontFamily: 'Consolas, monospace',
    fontSize: props.font,
    lineHeight: 24,
    scrollBeyondLastLine: false,
    tabSize: 4,
    insertSpaces: true,
    padding: { top: 14, bottom: 12 },
    ariaLabel: 'C++17 源代码',
    lineNumbersMinChars: 3,
    folding: false,
    wordWrap: 'on',
    autoIndent: 'full',
  })
  editor.onDidChangeModelContent(() => emit('update:modelValue', editor!.getValue()))
})
watch(
  () => props.modelValue,
  (v) => {
    if (editor && editor.getValue() !== v) editor.setValue(v)
  },
)
watch(
  () => props.font,
  (v) => editor?.updateOptions({ fontSize: v }),
)
onBeforeUnmount(() => {
  editor?.dispose()
})
</script>
<template><div ref="mount" class="editor-mount"></div></template>
