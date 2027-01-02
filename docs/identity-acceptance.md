# A 部分联调与验收

本页对应账号、班级、成员和课程班级权限。项目使用 MySQL 的 db 模式，依赖课程表和班级关联表。请在独立的本机开发库运行脚本。联调会保留测试数据，便于在页面验收和演示。

## 教师和学生演示

按 [启动说明](../README.md) 启动 Docker Compose 中的 db、8080 后端与前端。后端与 Compose 应连接同一个本地数据库。首次建库时可用 ADMIN_PASSWORD 配置管理员。脚本使用 Node.js 22.12 或更高版本，执行时在仓库根目录。

```powershell
node scripts/class-demo.mjs
```

教师通过公开注册接口建立账号，创建计算机专业的两个班。脚本在本地 Compose 库中写入一门演示课程，将它绑定到一班。学生建号、去重、移出、重新关联、初次改密和跨班权限校验均走业务接口。数据库里的课程绑定是 B 页面接入前的演示数据，脚本不会为二班授予这门课程的权限。

脚本输出虚构账号和课程、班级 ID。随机密码仅保存于本机 Git 忽略的 .env.class-demo 中。该文件是 JSON，teacher 为教师密码，first 和 second 为一班和二班密码。管理员凭据另行配置。请勿截图、分享或提交密码文件。相同目录保留该文件再运行即可复用数据。若人工更改密码或班级归属，脚本会在校验不符时停止。保留原文件和数据，使用新的本地数据库和独立工作目录可创建另一组演示数据。

|身份|页面操作|验收结果|
|---|---|---|
|教师|登录后搜索一班，查看课程和名单|年级、专业、班主任、建班时间和人数可核对，详情展示关联课和当前学生|
|教师|打开按课程批量导入，粘贴下方三行并预检|两条新学号和一条重复提示。确认后只创建两个账号，原学生保留|
|同班学生|用首次返回的密码登录，修改密码，重新登录|可查本班课程。学生端隐藏同班名单|
|二班学生|登录并访问一班详情及课程权限接口|服务端均返回 403，自己的班级可读取|
|班主任|通过学号添加已有学生，再移出|列表人数随操作更新，学生账号保留，移出后重新访问该班返回 403|
|管理员|建号、停用、启用、重置密码|旧会话失效，初始密码需更新，停用后不能登录|

以下表格数据仅用于空白演示学号。再次使用时以数据库中已存在的账号为准。

```text
try1001,演示新生甲
try1001,演示新生甲
try1002,演示新生乙
```

## 给其他模块的接口

通过 frontend/src/api.ts 的 api 调用以下接口。前端共用 frontend/src/modules/identity/account.ts 的 refreshUser、checkCourse、classOptions。服务端 db 模式注入 Access。跨模块 DTO 和会话约定见 [账号与班级联调文档](identity.md)。

|调用方|方法与路径|返回与权限|
|---|---|---|
|B 选择课程班级|GET /api/classes/options|管理员和教师可读取选项，匿名返回 401，学生返回 403。绑定前其他班级仅开放选项字段，名单仍受权限校验|
|B、C、D、E 检查当前权限|GET /api/classes/{id}/courses/{courseId}/access|路径 id 是班级主键。需先存在课程绑定。允许管理员、本课程任课教师和本班成员。匿名 401，强制改密、越权或未绑定 403|
|业务后端|access.checkCourse(courseId,classId)|从已有作业、考试、实验记录获取课程与班级，服务端检查成功后返回会话用户。教师发布操作额外调用 access.require("TEACHER","ADMIN")，学生提交使用返回用户的 id|

选班请求无请求体，成功返回数组，按入学年级从新到旧。示例中的编号仅用于说明。

```json
[{"id":15,"grade":2026,"major":"计算机科学与技术","name":"一班","teacherName":"演示教师"}]
```

GET /api/classes/15/courses/12/access 的允许结果示例如下。请求不携带角色和学生编号。

```json
{"courseId":12,"classId":15,"userId":31,"role":"STUDENT"}
```

前端把各自的路由数组注册到 frontend/src/main.ts，主菜单页面提供 meta.roles 和 meta.menuTitle。子页只写 roles。刷新受限页会向服务端重新取身份。匿名、尚未改密和角色不匹配的用户会回到首页。路由控制影响页面展示，各业务接口仍需校验用户与资源关系。现有实验演示由 E 的 sqlserver 模式单独提供，当前 db 模式未集成 SQL Server 评测数据。

```ts
meta: { roles: ['TEACHER', 'ADMIN'], menuTitle: '课程管理' }
```

## 复测命令与结果

MySQL 开启后在 PowerShell 运行。先停掉占用 backend/target 下 JAR 的本项目进程，再执行 clean。集成测试通过数据库事务回滚业务行。默认测试环境未设置开关时，MySQL 测试会跳过，local 启动测试仍会运行。

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^(MYSQL_PORT|MYSQL_PASSWORD)=(.+)$') {
        Set-Item "Env:$($Matches[1])" $Matches[2]
    }
}
$env:RUN_IDENTITY_DB_TESTS='true'
mvn.cmd -f backend/pom.xml clean verify
npm.cmd --prefix frontend run build
```

浏览器测试需要 Python 3.10+ 和 Playwright。脚本默认连接 5173，使用 --port 可指定本地端口。--chrome 使用本机 Chrome，去掉该参数可使用 Playwright 自带的 Chromium。--admin 从当前进程或本机 .env 读取 ADMIN_PASSWORD，仅对本次创建的测试学生执行停用。未准备管理员时可省略 --admin。本次运行会生成独立的验收教师、学生和测试班级，使用随机后缀避免重名。

```powershell
python -m pip install playwright
node scripts/class-demo.mjs
python scripts/check-identity.py --chrome --port 5173 --admin
```

|验收项|本次观测|
|---|---|
|MySQL 与 Spring MockMvc|3 项通过，失败 0、错误 0、跳过 0。覆盖教师注册伪造角色、会话吊销、班级越权、授课教师与班主任范围、学生首登改密、名单预检和移除|
|local 启动|关闭账号模块时，健康检查为 200，个人身份和班级选项为 404。MockMvc 通过。启用 MySQL 开关后合计 4 项测试全部通过，无跳过|
|班级目录|其他教师可看到选项的五个字段，读取未获授权的名单被拒绝。学生和匿名访问目录分别得到 403 和 401|
|资料与管理|Chrome 验证教师注册、建班、刷新后姓名和邮箱保留、改密重新登录、管理员建号和停用后拒绝登录|
|导入与移动端|Chrome 验证重复行去重、首次改密、移出后重载失效、390 像素宽度的学生详情及隐藏名单|
|联调样例|重复运行同一份演示配置复用两个班级，实测一班访问课程为 200，二班为 403|
|构建|前端类型检查与生产打包成功。Vite 有现有大文件体积提示。后端 clean verify 成功|

## 组长工作记录

2027 年 1 月 2 日。A 提交 4b4b331 完成登录、账号和班级管理，267d1cf 增加名单预检与权限测试。本轮补充了联调数据、路由检查、班级选项和浏览器验收。原始凭证、班级名单与本地日志不进入仓库。合并前由 E 复核权限边界。B 的课程页面可用后，使用实际页面绑定一班再复测。C、D、E 对同一份班级数据验证二班无法访问一班资源。
