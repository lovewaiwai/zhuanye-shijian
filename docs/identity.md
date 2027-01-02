# A 组账号与班级联调

在根目录按 README 启动 MySQL，向启动后端的终端导出 MYSQL_PASSWORD 和 MYSQL_PORT。第一次启动空库前设置 ADMIN_PASSWORD 为本机私有随机密码。若已有管理员，重启沿用原密码。管理员账号为 admin。临时密码由老师或管理员分别交给本人。演示结束后清除页面中的初始密码。

[一键生成班级和演示课程，并运行 Chrome 验收](identity-acceptance.md)

## 从零验收

1. 教师点击注册教师账号，填账号、姓名和密码。用相同账号登录，创建班级，填写年级、专业和名称。管理员也可以选择已注册的教师作为班主任。
2. 管理员登录后创建一名学生。教师进入班级详情，输入已有学生学号添加。移出后确认该学生无法再查看这个班级，账号仍可用于其他班。
3. B 模块关联课程和班级后，任课教师在班级详情按课程导入。准备 UTF-8 无表头文本，支持逗号或制表符，每批 1 到 200 行。示例可直接粘贴。

```text
S001,学生甲
S001,学生甲
S002,学生乙
```

4. 检查首行创建、第二行重复、第三行创建。再次提交同一名单不新增成员。原账号保留原密码。核对姓名不符的行，按结果修正后重试。新账号的随机初始密码只在本次结果中返回，遗失后由管理员重置。
5. 学生登录后先修改初始密码，再重新登录。只能看到自己所在班级和关联课程。个人资料可修改姓名、邮箱与密码。班主任移出学生后，其课程班级权限随成员关系更新。

## 供 B 至 E 调用

使用同源 Cookie 会话。前端从 src/api.ts 引入 api，已设置 /api 前缀和写请求头 X-Teaching: 1。跨站调用不开放此自定义请求头。前端通过 GET /users/me 刷新身份。服务端在 db 模式注入 cn.practice.identity.service.Access。用 current() 读取用户，使用 require("TEACHER","ADMIN") 等限定角色。学生提交记录的 studentId 来自当前身份。member(classId, studentId) 仅查成员关系。checkCourse(courseId, classId) 先查是否绑定，再验证管理员、任课教师或在班学生，返回当前用户。教师专属操作还需要 require 限制角色。

以下地址均省略 /api。401 表示未登录或会话失效，403 表示角色、改密状态或数据范围不允许，400 表示输入无效，404 表示目标不存在，409 表示账号冲突。业务异常读 message。

|方法与地址|请求与结果|
|---|---|
|POST /teachers|username、displayName、password，公开注册固定为 TEACHER|
|POST /sessions · DELETE /sessions/current|提交 username、password 获取用户及会话，退出销毁会话|
|GET /users/me · PUT /users/me|读取个人资料，提交 displayName、email 更新|
|PUT /users/me/password|提交 oldPassword、password，成功后重新登录|
|GET /users · POST /users|管理员查看列表或提交 username、displayName、role、password 建号|
|PATCH /users/{id} · POST /users/{id}/resets|提交 enabled 布尔值切换状态，或重置并取回 password。旧会话失效|
|GET /classes/teachers|可用教师 id、username、displayName|
|GET /classes · POST /classes|返回可见班级数组。提交 grade、major、name、teacherId 建班，返回 id|
|GET /classes/{id}|班级基本信息、courses 和 students。学生端隐藏名单|
|POST /classes/{id}/students|提交 username 关联已有学生|
|DELETE /classes/{id}/students/{studentId}|仅移除班级成员关系，studentId 是用户主键|
|POST /classes/{id}/imports/preview|与导入请求相同。返回逐行预检结果，无账号和名单写入，password 为空|
|POST /classes/{id}/imports|提交 courseId 与 students 数组，每行返回 username、status 和新账号的 password|

登录响应示例（省略可选字段）

```json
{"id":31,"username":"T001","role":"TEACHER","displayName":"演示教师","enabled":true,"mustChange":false}
```

批量导入请求示例

```json
{"courseId":7,"students":[{"username":"S001","displayName":"学生甲"}]}
```

B 在创建课程时将登录教师主键写入 course.teacher_id，并在 course_class 写入课程与班级的关联。C、D、E 用后端资源记录中的课程与班级校验身份。E 的现有 sqlserver 配置需单独对接，db 负责本页所列接口。

## 自动检查

使用独立的开发 MySQL 库，导出数据库环境变量，PowerShell 在根目录运行以下命令。测试使用随机账号，业务数据在事务中回滚。Flyway 会保留结构迁移。

```powershell
$env:RUN_IDENTITY_DB_TESTS='true'
mvn.cmd -f backend/pom.xml clean verify
npm.cmd --prefix frontend run build
```

## 2027 年 1 月 2 日开发记录

A 完成会话与账号、班级成员管理和批量导入。使用 MySQL 和 MockMvc 检查跨班访问、名单去重、首次改密及移除后的访问权限。Chrome 验证教师注册、登录、建班、刷新和管理员登录。Chrome 还使用本地临时绑定的演示课验证了重复学号导入、学生首登改密、重新登录和 390 像素宽度的班级详情。A 使用演示脚本预置了课程与班级的关系，完整页面联调仍需 B 接入。下次协作检查各模块对相同课程和不同班级的权限处理。

![演示班级详情](identity-class.png)
## 导入预检与跨班验收

在班级详情展开按课程批量导入，先选择本人授课的课程。粘贴学号和姓名或上传 UTF-8 文件（上限 256 KB），点击预检名单。空行跳过，行号按原文保留。预检显示待创建、待关联和跳过原因。名单或课程一旦变更，需重新预检。确认后服务端重新校验权限和名单，以最终逐行结果为准。学号不区分大小写，重复导入不会重置旧密码。班主任可按学号或姓名搜索班级名单。

![重复学号预检](identity-preview.png)

本轮开发记录（2027 年 1 月 2 日）。MockMvc 在 MySQL 上验证预检不写库、201 行拒绝、无权教师及学生访问拒绝、一班课程向二班导入失败和首次改密前禁止更新资料。Chrome 使用演示课验证了修改输入后的预检失效、重复行只创建一名学生、搜索与首登改密。跨模块联调仍需 B 的真实课程页面。下一步由 E 复核 PR #2，结合 B 生成的课程再次检查权限。
