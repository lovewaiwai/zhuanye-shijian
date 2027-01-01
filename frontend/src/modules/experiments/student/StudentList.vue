<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { studentApi, date, failure, type Task } from './student'
import { states, levels } from '../api'
import './student.css'

const tasks = ref<Task[]>([]),
  busy = ref(true),
  error = ref(''),
  demo = ref(false)
const query = ref(''),
  course = ref(''),
  phase = ref('')
const courses = computed(() => [...new Set(tasks.value.map((x) => x.course))])
const filtered = computed(() =>
  tasks.value.filter(
    (x) =>
      (!phase.value || x.status === phase.value) &&
      (!course.value || x.course === course.value) &&
      x.title.toLowerCase().includes(query.value.toLowerCase().trim()),
  ),
)
const sections = [
  ['', '全部实验'],
  ['ACTIVE', '进行中'],
  ['SCHEDULED', '未开始'],
  ['CLOSED', '已截止'],
]
async function refresh() {
  busy.value = true
  error.value = ''
  try {
    const { data } = await studentApi.list()
    tasks.value = data.items
    demo.value = data.student.demo
  } catch (e) {
    error.value = failure(e)
  } finally {
    busy.value = false
  }
}
onMounted(refresh)
</script>
<template>
  <div class="slab">
    <header class="s-top">
      <div class="s-frame s-row">
        <router-link to="/" class="s-brand"><b>&gt;_</b>课程智慧教学平台</router-link>
        <strong class="s-current">编程实验</strong><span class="s-spacer"></span>
        <span>{{ demo ? '本地演示 · ' : '' }}学生端</span>
      </div>
    </header>
    <main class="s-frame catalog">
      <div class="s-row s-title">
        <h1>我的实验</h1>
        <span class="s-spacer"></span>
        <button @click="refresh" :disabled="busy">↻ 刷新</button>
      </div>
      <div class="s-row filters">
        <div class="s-row phases">
          <button v-for="[v, name] in sections" :key="v" :class="{ chosen: phase === v }" @click="phase = v">
            {{ name }}
          </button>
        </div>
        <span class="s-spacer"></span>
        <select aria-label="筛选课程" v-model="course">
          <option value="">全部课程</option>
          <option v-for="c in courses" :key="c">{{ c }}</option>
        </select>
        <input type="search" placeholder="搜索实验名称" aria-label="搜索实验名称" v-model="query" />
      </div>
      <p class="s-error" v-if="error" role="alert">{{ error }}</p>
      <p v-else-if="busy">正在读取实验…</p>
      <p v-else-if="!filtered.length" class="s-empty">
        {{ tasks.length ? '没有匹配的实验，请调整筛选条件。' : '所在班级暂时没有已发布的实验。' }}
      </p>
      <article class="s-card" v-for="x in filtered" :key="x.id">
        <div class="s-glyph" aria-hidden="true">&lt;/&gt;</div>
        <div class="s-task">
          <div class="s-row">
            <h2>{{ x.title }}</h2>
            <span :class="['s-tag', x.status]">{{ states[x.status] }}</span>
          </div>
          <div class="s-meta">{{ x.course }}　·　C++17　·　{{ levels[x.difficulty] }}</div>
        </div>
        <div class="s-due">
          <small>{{ x.status === 'SCHEDULED' ? '开始时间' : '截止时间' }}</small
          >{{ date(x.status === 'SCHEDULED' ? x.startTime : x.endTime) }}
        </div>
        <div class="s-grade">
          <small>{{ x.attempts ? '最高分 · 已交 ' + x.attempts + ' 次' : '尚未提交' }}</small>
          <b>{{ x.bestScore ?? '—' }}</b> / {{ x.totalScore }}
        </div>
        <router-link
          v-if="x.status !== 'SCHEDULED'"
          class="s-button"
          :class="{ solid: x.status === 'ACTIVE' }"
          :to="'/student/experiments/' + x.id"
        >
          {{ x.status === 'CLOSED' ? '查看详情' : x.attempts ? '继续实验' : '开始实验' }} →</router-link
        >
        <button v-else disabled>等待开始</button>
      </article>
    </main>
  </div>
</template>
