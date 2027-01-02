<script setup lang="ts">
import { ref, onMounted, computed } from 'vue'
import { api } from '../../api'
import { me, roles, errorText, type User } from './account'
const users = ref<User[]>([])
const query = ref('')
const message = ref('')
const form = ref({ username:'', displayName:'', role:'STUDENT', password:'' })
const filtered = computed(()=>users.value.filter(u=>(u.username+u.displayName).includes(query.value)))
async function load() { users.value=(await api.get('/users')).data }
async function change(action:string,u?:User) {
  message.value=''
  try {
    if (action==='create') {
      await api.post('/users',form.value)
      form.value={username:'',displayName:'',role:'STUDENT',password:''}
      message.value='账号已创建，首次登录需改密'
    } else if (u && confirm('确认对 '+u.username+' 执行'+action+'？')) {
      if (action==='重置密码') {
        const { data }=await api.post('/users/'+u.id+'/resets')
        message.value=u.username+' 的一次性初始密码为 '+data.password
      } else await api.patch('/users/'+u.id,{enabled:!u.enabled})
    }
    await load()
  } catch(e) { message.value=errorText(e) }
}
onMounted(()=>load().catch(e=>message.value=errorText(e)))
</script>
<template>
<section class="panel">
  <h2>账号管理</h2>
  <form class="inline" @submit.prevent="change('create')">
    <input required placeholder="账号" v-model.trim="form.username">
    <input required placeholder="姓名" v-model.trim="form.displayName">
    <select v-model="form.role"><option v-for="(name,key) in roles" :value="key">{{name}}</option></select>
    <input type="password" required minlength="8" placeholder="初始密码" v-model="form.password">
    <button class="primary">新建账号</button>
  </form>
  <p role="status" v-if="message">{{message}} <button @click="message=''">关闭</button></p>
  <input placeholder="查找账号或姓名" v-model="query">
  <div class="scroll"><table>
    <thead><tr><th>账号</th><th>姓名</th><th>身份</th><th>状态</th><th>管理</th></tr></thead>
    <tbody><tr v-for="u in filtered" :key="u.id">
      <td>{{u.username}}</td><td>{{u.displayName}}</td><td>{{roles[u.role]}}</td><td>{{u.enabled?'正常':'已停用'}}</td>
      <td><template v-if="me?.id!==u.id">
        <button @click="change(u.enabled?'停用':'启用',u)">{{u.enabled?'停用':'启用'}}</button>
        <button @click="change('重置密码',u)">重置密码</button>
      </template></td>
    </tr></tbody>
  </table></div>
</section>
</template>