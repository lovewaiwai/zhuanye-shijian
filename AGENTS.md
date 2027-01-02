# 专业实践开发指南

在仓库根目录先读 README.md，运行 git status，确认当前成员和任务。保留其他成员的修改。按用户分配的模块完成页面、接口、数据迁移、联调、测试和说明。用中文汇报实际改动、验证命令及结果。

## 成员与目录

前端在 frontend/src/modules/<模块>/ 下组织页面和请求，后端在 backend/src/main/java/cn/practice/<模块>/ 下按 controller、service、mapper、dto 划分。下表是计划开发的模块，当前可运行样例为 Home.vue 与 HealthController。

|成员|模块目录|首个可验收任务|交接对象|
|---|---|---|---|
|A 组长|identity、classes|三角色登录，教师建班并按学号去重导入|给全组当前用户、成员校验，给 B 班级列表|
|B|courses、knowledge|创建课程并绑定班级，按章节编辑与搜索知识点，显示知识图谱|给 A/C/D/E 课程班级选择器，给 C/D/E 知识点选择器|
|C|homework、assistant|发布、提交、批改、查分，按题自动弹出 AI 解析并保存会话|给 B 可见作业历史|
|D|questions、exams|按题型批量管理题目，组卷、限时交卷、计分及分析|给 B 可见考试历史|
|E|experiments|创建实验，输入代码，提交独立评测并回显编译和用例结果|与 B 验证实验知识点回显|

## 共享约定

- frontend/src/main.ts 的路由注册、公共布局和后端 common 包由 A 协调。各人提取自己的路由数组再接入。复用 src/api.ts，路径相对 /api，避免重复前缀。
- 接口统一使用 /api 下的复数资源名。JSON 用 camelCase，数据库用 snake_case。跨模块使用 courseId、classId、studentId、knowledgePointIds。时间用带时区的 ISO 8601。分页约定 page 从 1 开始，size 默认 20，返回 items 和 total。
- 改接口先在 PR 写明方法、路径、请求、响应样例、错误状态和调用方。后端根据登录身份、授课关系和班级成员关系校验权限。学生身份由服务端确定。成员管理由 A 负责，课程班级关系由 B 负责。
- 数据库使用 db 模式。V1 已定义 app_user、teaching_class、class_student、course、course_class。新增迁移放 backend/src/main/resources/db/migration，使用 VyyyyMMddHHmmss__英文说明.sql，合并前检查版本唯一。已执行的迁移用新脚本修订。数据库依赖的组件限定 db 模式，保证 local 可启动。
- C 通过后端调用模型，只传解题所需内容。E 将学生程序送到独立评测环境并设置资源限制。凭证使用环境变量。公开提交仅用虚构演示数据，排除 .env、个人学号、课程原件和日志。

## 协作与验收

1. 从最新 main 创建 feat/模块-任务 分支。多人同时工作时分别使用独立克隆或 Git worktree。修改共享文件前先同步负责人。
2. 为业务规则补测试。A 检查跨班访问，B 检查知识点关联，C 检查截止与 AI 超时，D 检查重复交卷，E 检查编译失败与超时。保留真实测试结果。
3. 运行 README 的构建命令。改数据库时验证 db 启动与迁移，修改前端时用浏览器走一遍流程。检查 git diff --cached，按任务提交。PR 附验证结果、截图、接口变更与迁移说明。A 审 B，B 审 C，C 审 D，D 审 E，E 审 A。
4. 联调统一用“程序设计基础”一班和二班，给一班授课。围绕“循环”关联作业、题目与实验，用二班学生验证权限。每天记录自己完成的功能、提交号、测试证据、阻塞项和次日任务。
## A 组已交付的公共接口

先阅读 [账号和班级交接](docs/identity.md)。db 模式从后端 Access 获取登录身份并检查班级和课程权限。前端沿用 src/api.ts 的会话和请求头。B 管理课程与班级的绑定。A 管理用户、班级和成员关系。首次登录需改密，禁用和重置会使已发会话失效。使用 RUN_IDENTITY_DB_TESTS=true 执行 MySQL 联调测试。

### 其他 Agent 的接入步骤

在仓库根目录阅读 [A 的验收与联调](docs/identity-acceptance.md)，用本机 db 后端和 Compose 运行 node scripts/class-demo.mjs 验证一班和二班。B 调用 GET /api/classes/options 选班，C、D、E 注入 Access 按业务记录的 courseId 与 classId 确认身份。前端通过 src/api.ts 发请求，在路由 meta.roles 声明角色并用 meta.menuTitle 生成工作台入口。只处理本人模块，先在 PR 协调注册路由。.env.class-demo 含本地生成的凭证，仅保存在本机。
