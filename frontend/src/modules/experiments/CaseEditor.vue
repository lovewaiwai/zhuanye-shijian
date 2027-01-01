<script setup lang="ts">
import { ref } from 'vue'
import type { TestCase } from './api'
const props = defineProps<{ cases: TestCase[]; total: number; score: number; disabled: boolean }>()
const active = ref(0)
function add() {
  props.cases.push({
    inputData: '',
    expectedOutput: '',
    sample: !props.cases.length,
    score: Math.max(0, props.total - props.score),
  })
  active.value = props.cases.length - 1
}
function remove() {
  if (!confirm('移除此用例？保存草稿后生效。')) return
  props.cases.splice(active.value, 1)
  active.value = Math.max(0, active.value - 1)
}
function distribute() {
  const n = props.cases.length
  props.cases.forEach((c, i) => (c.score = Math.floor(props.total / n) + (i < props.total % n ? 1 : 0)))
}
function move(to: number) {
  const items = props.cases
  ;[items[active.value], items[to]] = [items[to], items[active.value]]
  active.value = to
}
</script>
<template>
  <div class="fields">
    <div class="row wrap">
      <h2>测试用例</h2>
      <span class="push muted">{{ score }} / {{ total }} 分</span>
      <button
        type="button"
        v-if="!disabled && cases.length"
        :disabled="!Number.isInteger(total) || total < 1"
        @click="distribute"
      >
        平均分配
      </button>
      <button type="button" v-if="!disabled" :disabled="cases.length >= 100" @click="add">＋ 添加用例</button>
    </div>
    <div class="rail" v-if="cases.length">
      <button
        type="button"
        v-for="(c, i) in cases"
        :key="i"
        :class="{ chosen: i === active }"
        @click="active = i"
      >
        <strong>{{ String(i + 1).padStart(2, '0') }}</strong> {{ c.sample ? '公开' : '隐藏' }} ·
        {{ c.score }} 分
      </button>
    </div>
    <div v-else class="empty">暂无测试用例。可添加公开样例供学生调试，隐藏用例用于正式评分。</div>
    <template v-if="cases[active]">
      <fieldset :disabled="disabled" class="caseBlock" v-for="c in [cases[active]]" :key="active">
        <div class="pair">
          <label
            >可见性<select v-model="c.sample">
              <option :value="true">公开样例</option>
              <option :value="false">隐藏用例</option>
            </select></label
          >
          <label>用例分值<input type="number" min="0" :max="total" v-model.number="c.score" /></label>
        </div>
        <div class="pair">
          <label
            >输入数据<textarea
              spellcheck="false"
              rows="9"
              v-model="c.inputData"
              maxlength="131072"
            ></textarea>
          </label>
          <label
            >预期输出<textarea
              spellcheck="false"
              rows="9"
              v-model="c.expectedOutput"
              maxlength="65536"
            ></textarea>
          </label>
        </div>
        <small>输入和输出中的换行与空格将原样保留。</small>
        <div v-if="!disabled" class="row">
          <button type="button" :disabled="active === 0" @click="move(active - 1)">前移</button>
          <button type="button" :disabled="active === cases.length - 1" @click="move(active + 1)">
            后移
          </button>
          <button type="button" class="link danger push" @click="remove">移除用例</button>
        </div>
      </fieldset>
    </template>
  </div>
</template>
