// 在仓库根目录运行。只针对本机的 db 后端和当前 Compose 开发库。
import { randomBytes } from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { readFileSync, writeFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import assert from 'node:assert/strict'

process.chdir(fileURLToPath(new URL('../',import.meta.url)))
const base = 'http://127.0.0.1:8080/api'
const secretFile = '.env.class-demo'
const secret = () => randomBytes(18).toString('base64url')
const settings = { prefix:'demo'+randomBytes(5).toString('hex'), teacher:secret(), first:secret(), second:secret() }
try {
  writeFileSync(secretFile,JSON.stringify(settings,null,2),{ flag:'wx',mode:0o600 })
} catch (err) {
  if (err.code !== 'EEXIST') throw err
  Object.assign(settings,JSON.parse(readFileSync(secretFile,'utf8')))
}
const { prefix,teacher,first,second } = settings
assert.match(prefix,/^demo[a-f0-9]{10}$/)
for (const value of [teacher,first,second]) assert.match(value,/^[a-zA-Z0-9_-]{24}$/)

function client() {
  let cookie=''
  return async function request(path,body,method=body?'POST':'GET',expected=[200]) {
    const res = await fetch(base+path, {
      method, redirect:'error', signal:AbortSignal.timeout(30000),
      headers:{ Cookie:cookie,'Content-Type':'application/json','X-Teaching': '1' },
      body:body && JSON.stringify(body)
    })
    if (res.headers.has('set-cookie')) cookie=res.headers.get('set-cookie').split(';')[0]
    if (!expected.includes(res.status)) throw Error(method+' '+path+' 返回 '+res.status+'，请检查本地 db 服务、账号和课程绑定')
    const raw = await res.text()
    return raw ? JSON.parse(raw) : null
  }
}

const request=client()
const username=prefix+'t'
await request('/teachers',{username,displayName:'演示教师',password:teacher},'POST',[200,409])
const owner=await request('/sessions',{username,password:teacher})
assert.equal(owner.role,'TEACHER')
assert.equal(owner.username,username)
assert.ok(Number.isSafeInteger(owner.id))
const ids=[]
const groups=await request('/classes')
for (const label of ['一班','二班']) {
  const name=label+' · '+prefix
  const found=groups.find(g=>g.name===name && g.teacherId===owner.id)
  const {id}=found || await request('/classes',{name,major:'计算机科学与技术',grade:2026,teacherId:owner.id})
  assert.ok(Number.isSafeInteger(id))
  ids.push(id)
}

// B 的课程页面未合入时，仅在本地为新建的演示教师和同名班级补充课程关联。
const courseName='程序设计基础 · '+prefix
const statements=`
START TRANSACTION;
SET @t=(SELECT id FROM app_user WHERE id=${owner.id} AND username='${username}' AND role='TEACHER' FOR UPDATE);
SET @c1=(SELECT id FROM teaching_class WHERE id=${ids[0]} AND name='一班 · ${prefix}' AND teacher_id=@t);
SET @c2=(SELECT id FROM teaching_class WHERE id=${ids[1]} AND name='二班 · ${prefix}' AND teacher_id=@t);
INSERT INTO course(name,teacher_id)
SELECT '${courseName}',@t WHERE @c1 IS NOT NULL AND @c2 IS NOT NULL
 AND NOT EXISTS(SELECT 1 FROM course WHERE name='${courseName}' AND teacher_id=@t);
SET @course=(SELECT id FROM course WHERE name='${courseName}' AND teacher_id=@t);
INSERT INTO course_class(course_id,class_id)
SELECT @course,@c1 WHERE @course IS NOT NULL AND @c1 IS NOT NULL AND @c2 IS NOT NULL
 AND NOT EXISTS(SELECT 1 FROM course_class WHERE course_id=@course AND class_id=@c1);
COMMIT;
`
const db=spawnSync('docker',['compose','exec','-T','db','sh','-c',
  'MYSQL_PWD=$MYSQL_PASSWORD mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" "$MYSQL_DATABASE"'],
  {input:statements,encoding:'utf8',timeout:30000})
if (db.status!==0) throw Error('请检查 Docker Compose 的 db 容器及本地数据库配置')
const [one,two]=await Promise.all(ids.map(id=>request('/classes/'+id)))
const course=one.courses.find(c=>c.name===courseName && c.teacherId===owner.id)
assert.ok(course,'未匹配到本地演示课，请检查后端与 Compose 是否连接同一数据库')
assert.equal(two.courses.some(c=>c.id===course.id),false,'二班已绑定此课程，保留原有设置并停止')
const endpoint='/classes/'+one.id+'/imports'
const rows=[{username:prefix+'01',displayName:'演示甲'},{username:prefix+'02',displayName:'演示乙'}]
const batch={courseId:course.id,students:[rows[0],rows[0],rows[1]]}
await request('/classes/'+two.id+'/imports/preview',batch,'POST',[403])
const plan=await request(endpoint+'/preview',batch)
assert.equal(plan.length,3)
assert.ok(plan.every(r=>!r.password))
assert.ok(plan[1].status.includes('重复'))
const scope='/classes/'+one.id+'/courses/'+course.id+'/access'
for (const [i,student] of rows.entries()) {
  const send=client()
  const target=i===0?one:two
  const password=i===0?first:second
  const key=student.username
  if (!target.students.some(s=>s.username===key)) {
    // 借助导入创建学生，二班学生随后移出一班并用学号关联至二班。
    const [result,duplicate]=await request(endpoint,{courseId:course.id,students:[student,student]})
    assert.ok(!duplicate.password)
    if (result.password) {
      await send('/sessions',{username:key,password:result.password})
      await send('/users/me/password',{oldPassword:result.password,password},'PUT')
    }
    if (i===1) {
      const proof=await send('/sessions',{username:key,password})
      assert.equal(proof.role,'STUDENT')
      assert.equal(proof.username,key)
      await request('/classes/'+two.id+'/students',{username:key})
      await request('/classes/'+one.id+'/students/'+proof.id,null,'DELETE')
    }
  }
  const u=await send('/sessions',{username:key,password})
  assert.equal(u.role,'STUDENT')
  assert.equal(u.username,key)
  assert.deepEqual((await send('/classes')).map(c=>c.id),[target.id], '演示学生的班级关联与示例不一致')
  await send(scope,null,'GET',[i===0?200:403])
  await send('/classes/'+one.id,null,'GET',[i===0?200:403])
  await send('/sessions/current',null,'DELETE')
}
await request('/sessions/current',null,'DELETE')
console.log('已验证一班可访问、二班被拒绝。账号密码只保存在本机 .env.class-demo 中。')
console.table({教师:username,一班:prefix+'01',二班:prefix+'02',courseId:course.id,classId:one.id,otherClassId:two.id})
