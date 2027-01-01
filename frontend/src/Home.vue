<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElButton } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import { api } from './api'

const status = ref('')
async function check() {
  status.value = '正在检查连接…'
  try {
    const { data } = await api.get('/health')
    status.value = data.status === 'UP' ? '前后端已连接' : '服务状态异常'
  } catch {
    status.value = '连接失败，请检查后端 8080 端口'
  }
}
onMounted(check)
</script>

<template>
  <main>
    <h1>课程智慧教学平台</h1>
    <p role="status">{{ status }}</p>
    <ElButton type="primary" @click="check">重新检查</ElButton>
    <router-link to="/experiments" style="margin-left:20px;color:#056c63">教师端 · 实验管理 →</router-link>
    <router-link to="/student/experiments" style="margin-left:20px;color:#056c63">学生端 · 编程实验 →</router-link>
  </main>
</template>

<style scoped>
main { font-family: system-ui, sans-serif; max-width: 640px; margin: 15vh auto; padding: 24px; color: #163655 }
</style>
