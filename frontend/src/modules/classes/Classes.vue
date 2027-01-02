<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { api } from '../../api'
import { errorText, type User } from '../identity/account'

const { user } = defineProps<{ user:User }>()
interface Group { id:number; name:string; grade:number; major:string; teacherName:string; teacherId:number; studentCount:number; createdAt:string }
interface Detail extends Group { courses:{id:number;name:string;teacherId:number}[]; students: User[] }
const groups=ref<Group[]>([])
const teachers=ref<User[]>([])
const detail=ref<Detail>()
const edit=ref(false)
const query=ref('')
const form=ref({name:'',major:'',grade:new Date().getFullYear(),teacherId:user.id})
const code=ref('')
const course=ref<number>()
const rows=ref('')
const results=ref<{username:string;status:string;password?:string}[]>([])
const error=ref('')
const busy=ref(false)
const manage=computed(()=>user.role==='ADMIN'||detail.value?.teacherId===user.id)
const courses=computed(()=>detail.value?.courses.filter(c=>user.role==='ADMIN'||c.teacherId===user.id) || [])
const grades=computed(()=>Array.from(new Set(groups.value.map(g=>g.grade))))
async function run(fn:()=>Promise<void>) {
  if (busy.value) return
  busy.value=true
  error.value=''
  try { await fn() } catch(e) { error.value=errorText(e) }
  finally { busy.value=false }
}
async function load() {
  groups.value=(await api.get('/classes')).data
  if (user.role!=='STUDENT') teachers.value=(await api.get('/classes/teachers')).data
}
async function open(id:number) {
  detail.value=(await api.get('/classes/'+id)).data
  course.value=courses.value[0]?.id
  results.value=[]
  rows.value=code.value=''
}
async function create() {
  const {data}=await api.post('/classes',form.value)
  edit.value=false
  form.value.name=''
  await load()
  await open(data.id)
}
async function modify(action:string,id?:number) {
  const path='/classes/'+detail.value!.id
  results.value=[]
  if (action==='remove') {
    if (!confirm('确认移出班级？学生账号将保留。')) return
    await api.delete(path+'/students/'+id)
  } else if (action==='link') {
    results.value=(await api.post(path+'/students',{username:code.value})).data
    code.value=''
  } else {
    const students=rows.value.trim().split(/\r?\n/).filter(s=>s.trim()).map(line=>{
      const [username,...rest]=line.trim().split(/[,，\t]/)
      return { username, displayName:rest.join(' ').trim() }
    })
    results.value=(await api.post(path+'/imports',{courseId:course.value,students},{timeout:120000})).data
    rows.value=''
  }
  detail.value=(await api.get(path)).data
  groups.value=(await api.get('/classes')).data
}
async function read(e:Event) {
  const file=(e.target as HTMLInputElement).files?.[0]
  if (file) rows.value=await file.text()
}
onMounted(()=>run(load))
</script>
<template>
<section class="panel">
  <div class="line">
    <h2>{{detail?detail.name:'我的班级'}}</h2>
    <button v-if="detail" :disabled="busy" @click="detail=undefined;results=[];error=''">返回列表</button>
    <template v-else>
      <input v-model.trim="query" placeholder="查找班级或专业">
      <button v-if="user.role!=='STUDENT'" class="primary" @click="edit=!edit">{{edit?'取消':'创建班级'}}</button>
    </template>
  </div>
  <p role="alert" v-if="error">{{error}}</p>
  <template v-if="!detail">
    <form v-if="edit" class="inline" @submit.prevent="run(create)">
      <label>入学年级<input type="number" required min="1900" max="2200" v-model.number="form.grade"></label>
      <label>专业<input required v-model.trim="form.major" placeholder="计算机科学与技术"></label>
      <label>班级名称<input required v-model.trim="form.name" placeholder="一班"></label>
      <label>班主任<select v-model="form.teacherId" required :disabled="user.role==='TEACHER'">
        <option v-for="t in teachers" :value="t.id">{{t.displayName}} ({{t.username}})</option>
      </select></label>
      <button class="primary" :disabled="busy">保存班级</button>
    </form>
    <p v-if="!groups.length">暂无班级</p>
    <template v-for="grade in grades" :key="grade">
      <h3>{{grade}} 级</h3>
      <button class="group" v-for="g in groups.filter(x=>x.grade===grade && (x.name+x.major).includes(query))" :key="g.id" @click="run(()=>open(g.id))">
        <b>{{g.name}} · {{g.major}}</b><span>班主任 {{g.teacherName || '待分配'}}　{{g.studentCount}} 人</span>
        <span>建于 {{g.createdAt.slice(0,10)}}</span>
      </button>
    </template>
  </template>
  <template v-else>
    <p>{{detail.grade}} 级 · {{detail.major}}　班主任 {{detail.teacherName}}　共 {{detail.studentCount}} 人</p>
    <p>关联课程　{{detail.courses.map(c=>c.name).join('、') || '暂无课程'}}</p>
    <template v-if="user.role!=='STUDENT'">
      <form v-if="manage" class="inline" @submit.prevent="run(()=>modify('link'))">
        <input required placeholder="已有学生的学号" v-model.trim="code"><button :disabled="busy">添加学生</button>
      </form>
      <details v-if="manage || courses.length">
        <summary>按课程批量导入</summary>
        <form v-if="courses.length" @submit.prevent="run(()=>modify('import'))">
          <label>课程<select required v-model="course"><option v-for="c in courses" :value="c.id">{{c.name}}</option></select></label>
          <label>上传无表头 UTF-8 文件，或从表格粘贴两列，每批最多 200 人<input type="file" accept=".csv,.txt,.tsv" @change="read"></label>
          <textarea required rows="5" v-model="rows" placeholder="学号,姓名（每行一人）"></textarea>
          <button class="primary" :disabled="busy">{{busy?'处理中…':'确认导入'}}</button>
        </form>
        <p v-else>请先在课程管理中关联本班，再批量导入。</p>
      </details>
      <div v-if="results.length">
        <p>处理结果 · 请单独交付新账号的初始密码 <button @click="results=[]">清除结果</button></p>
        <p v-for="(r,i) in results" :key="i">{{r.username}}　{{r.status}}　<code>{{r.password}}</code></p>
      </div>
      <h3>学生名单</h3>
      <div class="scroll"><table><thead><tr><th>学号</th><th>姓名</th><th>状态</th><th v-if="manage">操作</th></tr></thead>
        <tbody><tr v-for="s in detail.students" :key="s.id">
          <td>{{s.username}}</td><td>{{s.displayName}}</td><td>{{s.enabled?'正常':'停用'}}</td>
          <td v-if="manage"><button :disabled="busy" @click="run(()=>modify('remove',s.id))">移出班级</button></td>
        </tr></tbody>
      </table></div>
    </template>
  </template>
</section>
</template>