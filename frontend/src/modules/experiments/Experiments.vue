<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { isAxiosError } from 'axios'
import {
  experiments as api,
  states,
  levels,
  type Options,
  type Detail,
  type Form,
  type Summary,
  type Phase,
} from './api'
import CaseEditor from './CaseEditor.vue'
import './experiments.css'

const options = ref<Options>()
const rows = ref<Summary[]>([])
const filters = reactive({ q: '', courseId: '', classId: '', status: '', page: 1, size: 10 })
const total = ref(0)
const groups = computed(() => {
  const all =
    options.value?.courses
      .filter((c) => !filters.courseId || c.id === Number(filters.courseId))
      .flatMap((c) => c.classes) ?? []
  return [...new Map(all.map((c) => [c.id, c])).values()]
})
const busy = ref(false)
const loading = ref(false)
const error = ref('')
const notice = ref('')
const current = ref<Detail>()
const form = computed(() => current.value!.form)
const editing = computed(() => current.value?.status === 'DRAFT' && !current.value.submitted)
const course = computed(() => options.value?.courses.find((c) => c.id === form.value.courseId))
const casesOnly = ref(false)
const points = ref('')
const score = computed(() => form.value.cases.reduce((s, c) => s + Number(c.score), 0))
const original = ref('')
const signature = () => JSON.stringify([current.value, points.value])
const dirty = () => current.value && signature() !== original.value
watch(() => notice.value && signature(), () => {
  if (notice.value && dirty()) notice.value = ''
})
const leave = () => !dirty() || window.confirm('有未保存的修改，确定离开吗？')
onBeforeRouteLeave(leave)
function unload(e: BeforeUnloadEvent) {
  if (dirty()) {
    e.preventDefault()
    e.returnValue = true
  }
}
function message(e: unknown) {
  if (isAxiosError(e))
    return (
      e.response?.data?.message ||
      (e.response?.status === 404
        ? '请启动 IDEA 的 SQL Server 后端配置'
        : '请求失败，请检查后端连接和表单内容')
    )
  return e instanceof Error ? e.message : '操作失败，请重试'
}
let sequence = 0
let timer: number
async function load() {
  const token = ++sequence
  loading.value = true
  error.value = ''
  try {
    if (!options.value) options.value = (await api.options()).data
    const { data } = await api.list({
      ...filters,
      courseId: filters.courseId || undefined,
      classId: filters.classId || undefined,
    })
    if (token !== sequence) return
    rows.value = data.items
    total.value = data.total
    if (!data.items.length && filters.page > 1) filters.page = 1
  } catch (e) {
    if (token === sequence) error.value = message(e)
  } finally {
    if (token === sequence) loading.value = false
  }
}
watch(
  () => [filters.q, filters.courseId, filters.classId, filters.status],
  () => {
    filters.page = 1
    schedule()
  },
)
watch(() => filters.page, schedule)
function resetFilters() {
  Object.assign(filters, { q: '', courseId: '', classId: '', status: '', page: 1 })
  schedule()
}
function changeCourse() {
  form.value.classIds = []
  points.value = ''
}
function schedule() {
  clearTimeout(timer)
  timer = window.setTimeout(load, 180)
}
onMounted(() => {
  window.addEventListener('beforeunload', unload)
  load()
})
onUnmounted(() => {
  clearTimeout(timer)
  window.removeEventListener('beforeunload', unload)
})
async function run(task: () => Promise<void>) {
  if (busy.value) return
  busy.value = true
  error.value = notice.value = ''
  try {
    await task()
  } catch (e) {
    error.value = message(e)
  } finally {
    busy.value = false
  }
}
function localTime(iso: string | null) {
  if (!iso) return ''
  const date = new Date(iso)
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16)
}
function open(d: Detail, showCases = false) {
  ++sequence
  clearTimeout(timer)
  loading.value = false
  current.value = d
  const f = d.form
  f.startTime = localTime(f.startTime)
  f.endTime = localTime(f.endTime)
  points.value = f.knowledgePointIds.join(', ')
  original.value = signature()
  error.value = notice.value = ''
  casesOnly.value = showCases
  window.scrollTo(0, 0)
}
function create(example = false) {
  const selected =
    options.value?.courses.find((c) => c.id === Number(filters.courseId)) ?? options.value?.courses[0]
  if (!selected) {
    error.value = '当前教师还没有授课课程'
    return
  }
  open({
    id: 0,
    status: 'DRAFT',
    submitted: false,
    form: {
      title: example ? '循环求和' : '',
      courseId: selected.id,
      classIds: filters.classId ? [Number(filters.classId)] : [],
      description: example ? '输入一个正整数 n，使用循环计算从 1 到 n 的所有整数之和。' : '',
      inputDescription: example ? '一个正整数 n（1 ≤ n ≤ 1000）。' : '',
      outputDescription: example ? '输出一个整数，表示 1 到 n 的和。' : '',
      startTime: new Date().toISOString(),
      endTime: new Date(Date.now() + 7 * 86400000).toISOString(),
      difficulty: 'EASY',
      totalScore: 100,
      timeLimitMs: 2000,
      knowledgePointIds: [],
      cases: example
        ? [
            { inputData: '5', expectedOutput: '15', sample: true, score: 40 },
            { inputData: '100', expectedOutput: '5050', sample: false, score: 60 },
          ]
        : [],
    },
  })
}
function view(id: number, cases = false) {
  run(async () => open((await api.detail(id)).data, cases))
}
function back() {
  if (busy.value || !leave()) return
  current.value = undefined
  notice.value = ''
  load()
}
function payload(): Form {
  const f = form.value
  if (!f.title.trim()) throw Error('请填写实验名称')
  if (!Number.isInteger(f.totalScore) || f.totalScore < 1 || f.totalScore > 10000)
    throw Error('满分应为 1 到 10000 的整数')
  if (!Number.isInteger(f.timeLimitMs) || f.timeLimitMs < 100 || f.timeLimitMs > 10000)
    throw Error('运行时限应为 100 到 10000 毫秒的整数')
  const ids = points.value.trim()
    ? points.value
        .trim()
        .split(/[,，\s]+/)
        .map(Number)
    : []
  if (ids.some((x) => !Number.isSafeInteger(x) || x <= 0)) throw Error('知识点 ID 应为正整数，用逗号分隔')
  if (f.startTime && f.endTime && f.startTime >= f.endTime) throw Error('截止时间必须晚于开始时间')
  if (f.cases.some((c) => !Number.isInteger(c.score) || c.score < 0)) throw Error('请检查用例分值')
  if (score.value > f.totalScore) throw Error('用例合计不能超过实验满分')
  return {
    ...f,
    knowledgePointIds: [...new Set(ids)],
    startTime: f.startTime ? new Date(f.startTime).toISOString() : null,
    endTime: f.endTime ? new Date(f.endTime).toISOString() : null,
  }
}
function save(publish = false) {
  run(async () => {
    const data = payload()
    if (publish) {
      if (!data.description.trim() || !data.classIds.length || !data.startTime || !data.endTime)
        throw Error('发布前请填写描述、选择班级并设置起止时间')
      if (!data.cases.length || score.value !== data.totalScore) throw Error('请添加用例，并将分值分配至满分')
      if (Date.parse(data.endTime) <= Date.now()) throw Error('截止时间已过，请调整后再发布')
      if (!confirm('确认向所选班级发布实验？发布后需先撤回才能修改。')) return
    }
    const saved =
      publish && current.value!.id && !dirty()
        ? current.value!
        : (await api.save(current.value!.id, data)).data
    open(saved, casesOnly.value)
    notice.value = '草稿已保存'
    if (publish) {
      const published = await api.change(saved, 'publish')
      open(published.data)
      notice.value = '实验已发布'
    }
  })
}
function withdraw() {
  if (confirm('撤回后学生将无法查看，确定撤回发布？'))
    run(async () => {
      open((await api.change(current.value!, 'withdraw')).data)
      notice.value = '已撤回，可继续编辑'
    })
}
function remove() {
  if (confirm('确定删除此草稿和全部测试用例？删除后无法恢复。'))
    run(async () => {
      await api.remove(current.value!)
      current.value = undefined
      await load()
      notice.value = '草稿已删除'
    })
}
const phases = Object.keys(states) as Phase[]
</script>

<template>
  <div class="lab">
    <header>
      <div class="frame row">
        <router-link class="brand row" to="/">
          <svg viewBox="0 0 32 32" width="32" aria-hidden="true">
            <rect width="32" height="32" rx="9" fill="#55e2bf" />
            <path d="m7 10 6 6-6 6m9 0h9" fill="none" stroke="#102d37" stroke-width="3" />
          </svg>
          课程智慧教学平台
        </router-link>
        <span class="nav">实验管理</span>
        <router-link v-if="options?.teacher.demo" to="/student/experiments" style="color:#83e7d2">学生端预览 →</router-link>
        <span class="identity">{{ options?.teacher.demo ? '本地演示 · ' : '' }}教师端</span>
      </div>
    </header>
    <main class="frame">
      <div v-if="error" class="alert" role="alert">
        {{ error }} <button v-if="!current" @click="load">重试</button>
      </div>
      <div v-if="notice" class="notice" role="status">{{ notice }}</div>
      <template v-if="!current">
        <div class="title row">
          <h1>教学实验</h1>
          <div class="row actions">
            <button @click="create(true)" :disabled="!options">从示例创建</button>
            <button class="primary" @click="create()" :disabled="!options">＋ 新建实验</button>
          </div>
        </div>
        <section class="panel">
          <div class="tabs row">
            <button :class="{ selected: !filters.status }" @click="filters.status = ''">全部实验</button>
            <button
              v-for="p in phases"
              :key="p"
              :class="{ selected: filters.status === p }"
              @click="filters.status = p"
            >
              {{ states[p] }}
            </button>
          </div>
          <div class="toolbar row">
            <label class="search"
              ><svg width="18" viewBox="0 0 20 20" fill="none" stroke="currentColor" stroke-width="1.7">
                <circle cx="8" cy="8" r="6" />
                <path d="m13 13 5 5" />
              </svg>
              <input
                type="search"
                aria-label="搜索实验名称"
                v-model="filters.q"
                maxlength="200"
                placeholder="搜索实验名称"
            /></label>
            <select v-model="filters.courseId" aria-label="按课程筛选" @change="filters.classId = ''">
              <option value="">全部课程</option>
              <option v-for="c in options?.courses" :key="c.id" :value="String(c.id)">{{ c.name }}</option>
            </select>
            <select v-model="filters.classId" aria-label="按班级筛选">
              <option value="">全部班级</option>
              <option v-for="g in groups" :key="g.id" :value="String(g.id)">{{ g.name }}</option>
            </select>
            <button
              class="link"
              @click="resetFilters"
            >
              重置
            </button>
          </div>
          <div class="scroll" v-if="rows.length">
            <table>
              <thead>
                <tr>
                  <th>实验名称 / 课程</th>
                  <th>发布班级</th>
                  <th>状态</th>
                  <th>用例</th>
                  <th>已交 / 人数</th>
                  <th>截止时间</th>
                  <th>操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="x in rows" :key="x.id">
                  <td>
                    <button class="link name" @click="view(x.id)">{{ x.title }}</button
                    ><small>{{ x.course }} · {{ levels[x.difficulty] }}</small>
                  </td>
                  <td>{{ x.classes || '未分配' }}</td>
                  <td>
                    <span :class="['badge', x.status]">{{ states[x.status] }}</span>
                  </td>
                  <td>{{ x.caseCount }}</td>
                  <td>{{ x.submitted }} / {{ x.students }}</td>
                  <td>{{ localTime(x.endTime).replace('T', ' ') || '未设置' }}</td>
                  <td>
                    <button class="link" @click="view(x.id)">
                      {{ x.status === 'DRAFT' ? '编辑' : '详情' }}</button
                    ><button class="link" @click="view(x.id, true)">用例</button>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <div v-else-if="!error" class="empty">
            <template v-if="loading">正在加载实验…</template>
            <template v-else-if="filters.q || filters.status || filters.classId || filters.courseId"
              >没有匹配的实验，请调整筛选条件</template
            >
            <template v-else>
              <svg width="170" viewBox="0 0 180 108" aria-hidden="true">
                <ellipse cx="90" cy="94" rx="79" ry="8" fill="#e9f1f3" />
                <g transform="rotate(-8 77 50)">
                  <rect x="26" y="10" width="100" height="75" rx="9" fill="#173844" />
                  <path d="M26 28h100" stroke="#567580" />
                  <path d="M38 19h5m4 0h5m4 0h5" stroke="#61e3c4" stroke-width="4" />
                  <path
                    d="m51 43-10 9 10 9m21-18 10 9-10 9m-15 5 9-28"
                    stroke="#77eed5"
                    stroke-width="4"
                    fill="none"
                  />
                </g>
                <rect
                  x="88"
                  y="38"
                  width="69"
                  height="53"
                  rx="7"
                  stroke="#82b9b5"
                  fill="white"
                  stroke-width="2"
                />
                <path d="M111 52h34m-34 13h26m-26 13h33" stroke="#bed6dc" stroke-width="4" />
                <path
                  d="m96 51 4 4 6-7m-10 16 4 4 6-7m-10 16 4 4 6-7"
                  stroke="#008470"
                  stroke-width="2.5"
                  fill="none"
                />
              </svg>
              <h2>创建你的第一个实验</h2>
              <p>从「循环求和」开始，试试公开样例和隐藏用例的分值分配。</p>
              <button @click="create(true)">使用循环求和示例 →</button>
            </template>
          </div>
          <footer class="row">
            共 {{ total }} 个实验 <span class="push"></span>
            <button :disabled="filters.page === 1" @click="filters.page--">上一页</button>
            {{ filters.page }} / {{ Math.max(1, Math.ceil(total / filters.size)) }}
            <button :disabled="filters.page * filters.size >= total" @click="filters.page++">下一页</button>
          </footer>
        </section>
      </template>
      <template v-else>
        <div class="title row">
          <button class="link" @click="back">← 实验列表</button>
          <h1>{{ current.id ? (editing ? '编辑实验' : '实验详情') : '新建实验' }}</h1>
          <span :class="['badge', current.status]">{{ states[current.status] }}</span>
          <span v-if="current.submitted" class="muted">已有学生提交，内容已锁定</span>
        </div>
        <form class="layout" @submit.prevent="save()">
          <section class="panel">
            <div class="tabs row">
              <button type="button" :class="{ selected: !casesOnly }" @click="casesOnly = false">
                实验内容
              </button>
              <button type="button" :class="{ selected: casesOnly }" @click="casesOnly = true">
                测试用例 · {{ form.cases.length }}
              </button>
            </div>
            <fieldset :disabled="!editing || busy" v-if="!casesOnly" class="fields">
              <label
                >实验名称<input v-model="form.title" maxlength="200" placeholder="例如：循环求和"
              /></label>
              <label
                >实验描述<textarea
                  v-model="form.description"
                  rows="6"
                  maxlength="20000"
                  placeholder="说明实验目标、题目要求和数据范围"
                ></textarea>
              </label>
              <div class="pair">
                <label
                  >输入说明<textarea v-model="form.inputDescription" rows="3" maxlength="4000"></textarea>
                </label>
                <label
                  >输出说明<textarea v-model="form.outputDescription" rows="3" maxlength="4000"></textarea>
                </label>
              </div>
              <label
                >关联知识点 ID<input v-model="points" placeholder="选填，多个编号用逗号分隔" /><small
                  >知识图谱接入前，暂按编号保存。</small
                ></label
              >
              <div v-if="editing" class="row">
                <button type="button" @click="casesOnly = true">配置测试用例 →</button>
              </div>
            </fieldset>
            <CaseEditor
              v-else
              :cases="form.cases"
              :disabled="!editing || busy"
              :total="form.totalScore"
              :score="score"
            />
          </section>
          <aside class="panel">
            <h2>发布设置</h2>
            <fieldset class="fields" :disabled="!editing || busy">
              <label
                >授课课程<select
                  v-model="form.courseId"
                  @change="changeCourse"
                >
                  <option v-for="c in options?.courses" :key="c.id" :value="c.id">{{ c.name }}</option>
                </select></label
              >
              <div>
                发布班级
                <div class="row checks">
                  <label v-for="g in course?.classes" :key="g.id"
                    ><input type="checkbox" v-model="form.classIds" :value="g.id" /> {{ g.name }}</label
                  ><small v-if="!course?.classes.length">课程未关联班级</small>
                </div>
              </div>
              <label>开始时间<input type="datetime-local" v-model="form.startTime" /></label>
              <label>截止时间<input type="datetime-local" v-model="form.endTime" /></label>
              <div class="pair">
                <label
                  >难度<select v-model="form.difficulty">
                    <option v-for="(label, key) in levels" :key="key" :value="key">{{ label }}</option>
                  </select></label
                >
                <label
                  >满分<input type="number" required min="1" max="10000" v-model.number="form.totalScore"
                /></label>
              </div>
              <label
                >运行时限（毫秒）<input
                  type="number"
                  required
                  min="100"
                  max="10000"
                  v-model.number="form.timeLimitMs"
              /></label>
              <small>C++17 · 内存上限 256 MiB · 本地时间</small>
            </fieldset>
            <div class="bottom">
              <div class="row">
                用例分值 <b class="push">{{ score }} / {{ form.totalScore }}</b>
              </div>
              <progress :max="form.totalScore || 1" :value="score"></progress>
              <div class="row actions" v-if="editing">
                <button :disabled="busy">保存草稿</button
                ><button type="button" class="primary" :disabled="busy" @click="save(true)">发布实验</button>
              </div>
              <button
                v-if="editing && current.id"
                type="button"
                class="link danger"
                :disabled="busy"
                @click="remove"
              >
                删除草稿
              </button>
              <button
                v-if="current.status !== 'DRAFT' && !current.submitted"
                type="button"
                :disabled="busy"
                @click="withdraw"
              >
                撤回发布
              </button>
            </div>
          </aside>
        </form>
      </template>
    </main>
  </div>
</template>
