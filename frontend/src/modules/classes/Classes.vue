<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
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
const studentQuery=ref('')
const roster=computed(()=>detail.value?.students.filter(s=>
  (s.username+' '+s.displayName).toLowerCase().includes(studentQuery.value.toLowerCase())
) || [])
const course=ref<number>()
const rows=ref('')
interface Check { username:string; status:string }
const preview=ref<Check[]>([])
const students=computed(()=>rows.value.split(/\r?\n/).flatMap((line,index)=>{
  if (!line.trim()) return []
  const [username,...rest]=line.trim().split(/[,，\t]/)
  return [{ line:index+1, username, displayName:rest.join(' ').trim() }]
}))
const eligible=computed(()=>preview.value.filter(r=>r.status==='待创建'||r.status==='待关联').length)
watch([rows,course],()=>{ preview.value=[] },{flush:'sync'})
function importBody() {
  return {
    courseId:course.value,
    students:students.value.map(({username,displayName})=>({username,displayName}))
  }
}
async function inspect() {
  preview.value=[]
  if (!students.value.length || students.value.length>200) {
    error.value='请提供 1 至 200 行学生信息'
    return
  }
  const body=importBody()
  preview.value=(await api.post('/classes/'+detail.value!.id+'/imports/preview',body)).data
}
const results=ref<{username:string;status:string;password?:string}[]>([])
const error=ref('')
const busy=ref(false)
const manage=computed(()=>user.role==='ADMIN'||detail.value?.teacherId===user.id)
const courses=computed(()=>detail.value?.courses.filter(c=>user.role==='ADMIN'||c.teacherId===user.id) || [])
const majors=computed(()=>[...new Set(['计算机科学与技术','软件工程','人工智能','数据科学与大数据技术',...groups.value.map(g=>g.major).filter(Boolean)])])
const visible=computed(()=>groups.value.filter(g=>
  [g.name,g.major,g.teacherName,String(g.grade)].some(text=>text?.toLowerCase().includes(query.value.toLowerCase()))
))
const grades=computed(()=>Array.from(new Set(visible.value.map(g=>g.grade))))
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
function canClear() {
  return !results.value.some(r=>r.password) || confirm('继续操作将清除初始密码，是否已交付？')
}
function back() {
  if (!canClear()) return
  detail.value=undefined
  results.value=[]
  error.value=rows.value=code.value=''
}
async function open(id:number) {
  detail.value=(await api.get('/classes/'+id)).data
  studentQuery.value=''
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
  if (!canClear()) return
  const path='/classes/'+detail.value!.id
  if (action==='remove') {
    if (!confirm('确认移出班级？学生账号将保留。')) return
    await api.delete(path+'/students/'+id)
  } else if (action==='link') {
    results.value=(await api.post(path+'/students',{username:code.value})).data
    code.value=''
  } else {
    if (!preview.value.length || !eligible.value) return
    const body=importBody()
    results.value=(await api.post(path+'/imports',body,{timeout:120000})).data
    rows.value=''
  }
  detail.value=(await api.get(path)).data
  groups.value=(await api.get('/classes')).data
}
async function read(e:Event) {
  const input=e.target as HTMLInputElement
  const file=input.files?.[0]
  if (!file) return
  input.value=''
  await run(async()=>{
    rows.value=''
    if (file.size>256*1024) {
      error.value='文件超过 256 KB，请拆分后导入'
      return
    }
    try {
      rows.value=new TextDecoder('utf-8',{fatal:true}).decode(await file.arrayBuffer())
    } catch { error.value='读取失败，请确认文件为 UTF-8 编码' }
  })
}
onMounted(()=>run(load))
</script>
<template>
<section class="panel">
  <div class="line">
    <h2>{{detail?detail.name:'我的班级'}}</h2>
    <button v-if="detail" :disabled="busy" @click="back">返回列表</button>
    <template v-else>
      <input v-model.trim="query" placeholder="按班级、年级、专业或班主任查找" aria-label="查找班级">
      <button v-if="user.role!=='STUDENT'" class="primary" @click="edit=!edit">{{edit?'取消':'创建班级'}}</button>
    </template>
  </div>
  <p role="alert" v-if="error">{{error}}</p>
  <template v-if="!detail">
    <form v-if="edit" class="inline" @submit.prevent="run(create)">
      <label>入学年级<input list="class-grades" type="number" required min="1900" max="2200" v-model.number="form.grade"></label>
      <datalist id="class-grades"><option v-for="y in 9" :key="y" :value="new Date().getFullYear()+2-y" /></datalist>
      <datalist id="class-majors"><option v-for="m in majors" :key="m" :value="m" /></datalist>
      <label>专业<input list="class-majors" maxlength="64" required v-model.trim="form.major" placeholder="计算机科学与技术"></label>
      <label>班级名称<input maxlength="128" required v-model.trim="form.name" placeholder="一班"></label>
      <label>班主任<select v-model="form.teacherId" required :disabled="user.role==='TEACHER'">
        <option v-for="t in teachers" :key="t.id" :value="t.id">{{t.displayName}} ({{t.username}})</option>
      </select></label>
      <button class="primary" :disabled="busy">保存班级</button>
    </form>
    <p v-if="!groups.length">暂无班级</p>
    <p v-else-if="!visible.length">没有匹配的班级，请调整查询条件。</p>
    <template v-for="grade in grades" :key="grade">
      <h3>{{grade}} 级</h3>
      <button class="group" v-for="g in visible.filter(x=>x.grade===grade)" :key="g.id" @click="run(()=>open(g.id))">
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
        <form v-if="courses.length" @submit.prevent="run(inspect)">
          <label>课程<select required :disabled="busy" v-model="course"><option v-for="c in courses" :key="c.id" :value="c.id">{{c.name}}</option></select></label>
          <label>上传无表头 UTF-8 文件，或从表格粘贴两列，每批最多 200 人<input type="file" :disabled="busy" accept=".csv,.txt,.tsv" @change="read"></label>
          <textarea aria-label="学生导入名单" :disabled="busy" required rows="5" v-model="rows" placeholder="学号,姓名（每行一人）"></textarea>
          <button :disabled="busy || !students.length">预检名单</button>
          <template v-if="preview.length">
            <p role="status">共 {{preview.length}} 行，预计导入 {{eligible}} 人，跳过 {{preview.length-eligible}} 行</p>
            <div class="scroll"><table aria-label="导入预检">
              <thead><tr><th>行号</th><th>学号</th><th>姓名</th><th>预检结果</th></tr></thead>
              <tbody><tr v-for="(item,i) in preview" :key="i">
                <td>{{students[i]?.line}}</td><td>{{item.username}}</td><td>{{students[i]?.displayName}}</td><td>{{item.status}}</td>
              </tr></tbody>
            </table></div>
            <button type="button" class="primary" :disabled="busy || !eligible" @click="run(()=>modify('import'))">确认导入</button>
          </template>
        </form>
        <p v-else>请先在课程管理中关联本班，再批量导入。</p>
      </details>
      <div v-if="results.length">
        <p>处理结果 · 请单独交付新账号的初始密码 <button @click="results=[]">清除结果</button></p>
        <p v-for="(r,i) in results" :key="i">{{r.username}}　{{r.status}}　<code>{{r.password}}</code></p>
      </div>
      <div class="line">
        <h3>学生名单</h3>
        <input type="search" v-model.trim="studentQuery" placeholder="按学号或姓名筛选">
      </div>
      <div class="scroll"><table><thead><tr><th>学号</th><th>姓名</th><th>状态</th><th v-if="manage">操作</th></tr></thead>
        <tbody><tr v-if="!roster.length"><td :colspan="manage?4:3">{{studentQuery?'无匹配学生':'本班暂无学生'}}</td></tr>
          <tr v-for="s in roster" :key="s.id">
          <td>{{s.username}}</td><td>{{s.displayName}}</td><td>{{s.enabled?'正常':'停用'}}</td>
          <td v-if="manage"><button :disabled="busy" @click="run(()=>modify('remove',s.id))">移出班级</button></td>
        </tr></tbody>
      </table></div>
    </template>
  </template>
</section>
</template>