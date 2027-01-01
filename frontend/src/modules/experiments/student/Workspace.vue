<script setup lang="ts">
import { computed, defineAsyncComponent, onBeforeUnmount, ref, watch } from 'vue'
import {
  studentApi,
  date,
  failure,
  pending,
  verdict,
  type Problem,
  type Attempt,
  type Report,
  type Output,
} from './student'
import { levels } from '../api'
import './student.css'

const CppEditor = defineAsyncComponent(() => import('./CppEditor.vue'))
const props = defineProps<{ id: string }>()
const problem = ref<Problem>(),
  attempts = ref<Attempt[]>([]),
  report = ref<Report>(),
  output = ref<Output>()
const code = ref(''),
  stdin = ref(''),
  error = ref(''),
  font = ref(15),
  saved = ref(false)
const busy = ref(''),
  tab = ref('debug'),
  watching = ref(0),
  now = ref(Date.now())
const template =
  '#include <iostream>\nusing namespace std;\n\nint main() {\n    // 在这里编写代码\n    \n    return 0;\n}\n'
const task = computed(() => problem.value?.task)
const closed = computed(
  () => !task.value || task.value.status !== 'ACTIVE' || Date.parse(task.value.endTime) <= now.value,
)
const tabs = [
  ['debug', '运行调试'],
  ['result', '评测结果'],
  ['history', '提交记录'],
]
const storageKey = computed(() => 'practice.cpp.v1.' + problem.value?.student.id + '.' + props.id)
const clock = window.setInterval(() => (now.value = Date.now()), 1000)
let timer: number,
  epoch = 0
onBeforeUnmount(() => {
  epoch++
  clearInterval(clock)
  clearTimeout(timer)
})
watch(
  code,
  (value) => {
    if (!problem.value) return
    try {
      localStorage.setItem(storageKey.value, value)
      saved.value = true
    } catch {
      saved.value = false
    }
  },
  { flush: 'sync' },
)
async function init() {
  const stamp = ++epoch
  clearTimeout(timer)
  problem.value = report.value = output.value = undefined
  error.value = busy.value = ''
  watching.value = 0
  tab.value = 'debug'
  saved.value = false
  try {
    const [p, h] = await Promise.all([studentApi.problem(props.id), studentApi.history(props.id)])
    if (stamp !== epoch) return
    problem.value = p.data
    attempts.value = h.data
    let draft = null
    try {
      draft = localStorage.getItem(storageKey.value)
    } catch {}
    code.value = draft ?? template
    stdin.value = p.data.samples[0]?.inputData ?? ''
    if (attempts.value[0] && pending(attempts.value[0].status)) follow(attempts.value[0].id)
    else if (closed.value) tab.value = 'history'
  } catch (e) {
    if (stamp === epoch) error.value = failure(e)
  }
}
watch(() => props.id, init, { immediate: true })
async function follow(n: number) {
  const stamp = epoch
  watching.value = n
  tab.value = 'result'
  report.value = undefined
  error.value = ''
  async function poll() {
    try {
      const { data } = await studentApi.result(props.id, n)
      if (stamp !== epoch || watching.value !== n) return
      report.value = data
      if (pending(data.attempt.status)) {
        timer = window.setTimeout(poll, 900)
        return
      }
      const history = await studentApi.history(props.id)
      if (stamp !== epoch || watching.value !== n) return
      attempts.value = history.data
      watching.value = 0
    } catch (e) {
      if (stamp === epoch) {
        watching.value = 0
        error.value = failure(e) + '，请刷新页面查看记录'
      }
    }
  }
  await poll()
}
async function execute(submit: boolean) {
  if (busy.value || watching.value || closed.value) return
  if (!code.value.trim()) {
    error.value = '请输入 C++ 代码'
    return
  }
  const stamp = epoch
  error.value = ''
  busy.value = submit ? 'submit' : 'run'
  try {
    if (submit) {
      tab.value = 'result'
      report.value = undefined
      const { data } = await studentApi.submit(props.id, code.value)
      if (stamp === epoch) await follow(data.id)
    } else {
      tab.value = 'debug'
      output.value = undefined
      const { data } = await studentApi.run(props.id, code.value, stdin.value)
      if (stamp === epoch) output.value = data
    }
  } catch (e) {
    if (stamp === epoch) error.value = failure(e)
  } finally {
    if (stamp === epoch) busy.value = ''
  }
}
function replace(value: string) {
  if (value !== code.value && confirm('确定替换编辑器中的代码？当前草稿将被覆盖。')) code.value = value
}
function useSample(text: string) {
  stdin.value = text
  output.value = undefined
  tab.value = 'debug'
}
</script>
<template>
  <div class="slab work">
    <header class="s-top">
      <div class="s-row">
        <router-link to="/student/experiments" class="s-brand"><b>&gt;_</b>← 我的实验</router-link>
        <span class="s-path">{{ task?.course }}</span
        ><span class="s-spacer"></span>
        <span v-if="task">{{ closed ? '已截止' : '截止于' }} {{ date(task.endTime) }}</span>
      </div>
    </header>
    <div class="s-error" v-if="error" role="alert">
      {{ error }} <button @click="init" :disabled="!!busy || !!watching">重新加载</button>
    </div>
    <p class="s-empty" v-if="!problem && !error">正在读取实验…</p>
    <main v-if="problem && task" class="workspace">
      <article class="problem">
        <div class="s-row">
          <span class="s-tag ACTIVE">{{ levels[task.difficulty] }}</span
          ><span>满分 {{ task.totalScore }} 分</span><span class="s-spacer"></span
          ><small>题目 #{{ task.id }}</small>
        </div>
        <h1>{{ task.title }}</h1>
        <div class="limits">C++17　·　{{ task.timeLimitMs }} ms / 用例　·　{{ task.memoryLimitMb }} MiB</div>
        <h3>实验描述</h3>
        <p>{{ problem.description }}</p>
        <template v-if="problem.inputDescription"
          ><h3>输入说明</h3>
          <p>{{ problem.inputDescription }}</p></template
        >
        <template v-if="problem.outputDescription"
          ><h3>输出说明</h3>
          <p>{{ problem.outputDescription }}</p></template
        >
        <div v-for="(s, i) in problem.samples" :key="i" class="sample">
          <div class="s-row">
            <h3>公开样例 {{ i + 1 }}</h3>
            <button class="s-spacer plain" @click="useSample(s.inputData)">填入调试区 ↗</button>
          </div>
          <div class="sample-pair">
            <div>
              <small>输入</small>
              <pre>{{ s.inputData || '（空）' }}</pre>
            </div>
            <div>
              <small>预期输出</small>
              <pre>{{ s.expectedOutput || '（空）' }}</pre>
            </div>
          </div>
        </div>
        <p v-if="problem.knowledgePointIds.length">知识点编号　{{ problem.knowledgePointIds.join('、') }}</p>
      </article>
      <div class="desk">
        <section class="source">
          <div class="s-row source-bar">
            <strong>main.cpp</strong><span>C++17</span><span class="s-spacer"></span
            ><small>{{ saved ? '草稿已存本机' : '草稿未保存' }}</small>
            <button @click="font = Math.max(12, font - 1)" aria-label="减小字号">A−</button>
            <button @click="font = Math.min(23, font + 1)" aria-label="增大字号">A+</button>
            <button @click="replace(template)">重置</button>
          </div>
          <CppEditor :key="id" v-model="code" :font="font" />
          <div class="s-row source-actions">
            <span>{{ closed ? '已截止，仅供查看' : watching ? '后台评测中…' : '多次提交取最高分' }}</span
            ><span class="s-spacer"></span>
            <button :disabled="closed || !!busy || !!watching" @click="execute(false)">
              {{ busy === 'run' ? '运行中…' : '▷ 运行代码' }}
            </button>
            <button class="solid" :disabled="closed || !!busy || !!watching" @click="execute(true)">
              {{ watching || busy === 'submit' ? '评测中…' : '提交评测 →' }}
            </button>
          </div>
        </section>
        <section class="console">
          <div class="s-row phases">
            <button
              v-for="[key, label] in tabs"
              :key="key"
              :class="{ chosen: tab === key }"
              @click="tab = key"
            >
              {{ label }}
            </button>
          </div>
          <div class="console-body" aria-live="polite">
            <div v-if="tab === 'debug'" class="sample-pair">
              <label
                >自定义输入<textarea
                  v-model="stdin"
                  aria-label="自定义输入"
                  spellcheck="false"
                  rows="4"
                  @input="output = undefined"
                ></textarea>
              </label>
              <div>
                运行输出 <strong v-if="output">{{ verdict[output.status] }} · {{ output.ms }} ms</strong>
                <pre v-if="output">{{ output.stdout || output.stderr || '（无输出）' }}</pre>
                <p v-else>
                  {{ busy === 'run' ? '正在独立容器内编译运行…' : '运行仅用于调试，不计入成绩。' }}
                </p>
              </div>
            </div>
            <template v-else-if="tab === 'result'">
              <div v-if="watching || busy === 'submit'" role="status">正在评测，请稍候…</div>
              <template v-else-if="report">
                <div class="s-row report">
                  <b :class="report.attempt.status === 'AC' ? 'pass' : 'fail'">{{
                    verdict[report.attempt.status]
                  }}</b>
                  <strong>{{ report.attempt.score ?? '—' }} / {{ report.attempt.totalScore }} 分</strong>
                  <span>通过 {{ report.attempt.passedCount }} / {{ report.attempt.totalCount }}</span>
                  <button class="s-spacer plain" @click="replace(report.sourceCode)">载入此版代码</button>
                </div>
                <pre v-if="report.message">{{ report.message }}</pre>
                <div class="case-row" v-for="c in report.cases" :key="c.number">
                  <span>{{ c.sample ? '公开' : '隐藏' }} #{{ c.number }}</span
                  ><b :class="c.status === 'AC' ? 'pass' : 'fail'">{{
                    c.status === 'AC' ? '通过' : verdict[c.status]
                  }}</b>
                  <span>{{ c.ms }} ms</span><span>{{ c.score }} / {{ c.maxScore }} 分</span>
                  <pre v-if="c.sample && c.status !== 'AC'">
实际输出　{{ c.error || c.output || '（空）' }}</pre
                  >
                </div>
              </template>
              <p v-else>提交后在这里查看得分，过往结果可在提交记录中打开。</p>
            </template>
            <template v-else>
              <p v-if="!attempts.length">还没有正式提交。</p>
              <div class="s-row attempt" v-for="a in attempts" :key="a.id">
                <span>{{ date(a.submittedAt) }}</span
                ><strong>{{ verdict[a.status] }}</strong>
                <span>{{ a.score ?? '—' }} / {{ a.totalScore }} 分</span>
                <button class="plain s-spacer" :disabled="!!busy || !!watching" @click="follow(a.id)">
                  查看结果
                </button>
              </div>
            </template>
          </div>
        </section>
      </div>
    </main>
  </div>
</template>
