<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { api } from './api'
import { useRouter } from 'vue-router'
import { me, errorText, roles, type User, refreshUser, sessionMessage, localDemo } from './modules/identity/account'
import Accounts from './modules/identity/Accounts.vue'
import Classes from './modules/classes/Classes.vue'
import './modules/identity/portal.css'

const ready = ref(false)
const profile = ref(false)
const register = ref(false)
const username = ref('')
const password = ref('')
const name = ref('')
const email = ref('')
const old = ref('')
const notice = ref('')
const busy = ref(false)

const router = useRouter()
const entries = computed(() => router.getRoutes().filter(route =>
  route.meta.menuTitle && me.value && route.meta.roles?.includes(me.value.role)
))

function update(u: User | null) {
  me.value = u
  name.value = u?.displayName || ''
  email.value = u?.email || ''
  password.value = old.value = ''
  profile.value = !!u?.mustChange
  register.value = false
}
onMounted(async () => {
  notice.value = sessionMessage.value
  sessionMessage.value = ''
  try { update(await refreshUser()) }
  catch (e) { notice.value = errorText(e) }
  finally { ready.value = true }
})

async function submit(action: string) {
  busy.value = true
  notice.value = ''
  try {
    const input = { username: username.value, password: password.value, displayName: name.value }
    if (action === 'login') update((await api.post('/sessions',input)).data)
    if (action === 'register') {
      await api.post('/teachers',input)
      update(null)
      notice.value = '教师注册成功，请登录'
    }
    if (action === 'logout') {
      await api.delete('/sessions/current')
      update(null)
    }
    if (action === 'profile') {
      update((await api.put('/users/me',{ displayName:name.value, email:email.value })).data)
      notice.value = '资料已保存'
    }
    if (action === 'password') {
      await api.put('/users/me/password',{ oldPassword:old.value, password:password.value })
      update(null)
      notice.value = '密码已更新，请重新登录'
    }
  } catch (e) { notice.value = errorText(e) }
  finally { busy.value = false }
}
</script>

<template>
<div class="portal" v-if="ready">
  <header>
    <div><strong>知行课堂</strong><span>课程智慧教学平台</span></div>
    <nav v-if="me">
      <button v-if="!me.mustChange" @click="profile=!profile; notice=''; old=password=''">{{ profile ? '返回工作台' : '个人资料' }}</button>
      <button @click="submit('logout')">退出登录</button>
    </nav>
  </header>
  <main>
    <p v-if="notice" role="status">{{ notice }}</p>
    <section v-if="localDemo" class="panel">
      <h1>本地演示</h1><p>账号与班级管理需要使用 db 模式启动后端。</p>
      <router-link to="/experiments">教师实验管理</router-link> · <router-link to="/student/experiments">学生编程实验</router-link>
    </section>
    <div v-else-if="!me" class="welcome">
      <div><small>专业实践　/　课程工作台</small><h1>课程智慧教学平台</h1>
        <p>教师可以创建教学班、导入名单。学生使用老师分配的学号登录，查看自己的班级和课程。</p></div>
      <form class="panel" @submit.prevent="submit(register ? 'register' : 'login')">
        <h2>{{ register ? '教师注册' : '登录课堂' }}</h2>
        <label>账号<input required v-model.trim="username" autocomplete="username" placeholder="教师账号、学号或管理员账号"></label>
        <label v-if="register">姓名<input maxlength="64" required v-model.trim="name"></label>
        <label>密码<input required type="password" v-model="password" :autocomplete="register?'new-password':'current-password'" placeholder="至少 8 个字符"></label>
        <button class="primary" :disabled="busy">{{register?'注册':'登录'}}</button>
        <button type="button" @click="register=!register;password=notice=''">{{register?'返回登录':'注册教师账号'}}</button>
      </form>
    </div>
    <template v-else>
      <small>{{ roles[me.role] }}　/　{{ me.username }}</small>
      <h1>{{ profile ? '个人资料' : me.displayName + '的工作台' }}</h1>
      <div v-if="profile" class="columns">
        <form v-if="!me.mustChange" class="panel" @submit.prevent="submit('profile')">
          <h2>基本信息</h2>
          <label>姓名<input v-model.trim="name" required></label>
          <label>邮箱<input v-model.trim="email" type="email"></label>
          <button class="primary">保存资料</button>
        </form>
        <form class="panel" @submit.prevent="submit('password')">
          <h2>{{ me.mustChange?'首次登录，请修改初始密码':'修改密码' }}</h2>
          <label>原密码<input v-model="old" type="password" required autocomplete="current-password"></label>
          <label>新密码<input v-model="password" type="password" required minlength="8" autocomplete="new-password"></label>
          <button class="primary">修改并重新登录</button>
        </form>
      </div>
      <template v-else>
        <Accounts v-if="me.role==='ADMIN'" />
        <Classes :user="me" />
        <p v-for="item in entries" :key="item.path">
          <router-link :to="item.path">{{item.meta.menuTitle}} →</router-link>
        </p>
      </template>
    </template>
  </main>
</div>
</template>