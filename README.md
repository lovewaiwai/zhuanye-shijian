# 专业实践

课程智慧教学平台，五人共同开发。账号、班级与成员管理使用 db 模式，本地演示沿用 local 模式。业务分工见 [AGENTS.md](AGENTS.md)。

## 快速启动

安装 JDK 17、Maven 3.9、Node.js 22.12+ 和 Git。以下命令在仓库根目录运行，Windows PowerShell 可用 npm.cmd 代替 npm。

```sh
git clone https://github.com/lovewaiwai/zhuanye-shijian.git
cd zhuanye-shijian
npm --prefix frontend ci
```

终端一运行后端。默认 local 模式关闭 JDBC，适合开发页面与无数据库接口。

```sh
mvn -f backend/pom.xml spring-boot:run
```

终端二运行前端。

```sh
npm --prefix frontend run dev
```

打开 http://localhost:5173 查看连接状态。Vite 将 /api 转发到 http://localhost:8080 。GET /api/health 预期返回 `{"status":"UP"}`，仅表示应用可响应。

## 使用 MySQL 开发

启动 Docker Desktop。在根目录复制 .env.example 为 .env，首次启动前将 MYSQL_PASSWORD 改成随机字母数字串。本机已有 .env 时沿用原文件。默认主机端口 3307。停止之前的后端，在 PowerShell 执行以下命令。

```powershell
docker compose up -d --wait
Get-Content .env | ForEach-Object {
    if ($_ -match '^(MYSQL_PASSWORD|MYSQL_PORT)=(.+)$') {
        Set-Item "Env:$($Matches[1])" $Matches[2]
    }
}
mvn.cmd -f backend/pom.xml spring-boot:run "-Dspring-boot.run.profiles=db"
```

macOS 或 Linux 在根目录执行 docker compose up -d --wait，将 MYSQL_PASSWORD 和 MYSQL_PORT 导出到当前终端，再执行 mvn -f backend/pom.xml spring-boot:run -Dspring-boot.run.profiles=db。

db 模式启动时 Flyway 自动建表。库名和用户均为 teaching。用 docker compose stop 暂停数据库，数据卷保留。已有数据卷时修改 .env 不会同步更改数据库密码。

## 提交前检查

```sh
npm --prefix frontend run build
mvn -f backend/pom.xml clean verify
```

公共仓库接受分支和 PR。组员获得写权限后可直接推送自己的分支，也可以通过 Fork 提交 PR。

## A 组账号和班级启动方法

首页使用 db 配置加载登录、个人资料、账号管理和班级管理。按上节加载数据库变量。首次启动空库时，在 PowerShell 设置管理员初始密码。账号为 admin，已有管理员时启动参数不会覆盖密码。

```powershell
$env:ADMIN_PASSWORD = [System.Net.NetworkCredential]::new('',(Read-Host '首次设置管理员密码，至少 8 个字符' -AsSecureString)).Password
mvn.cmd -f backend/pom.xml clean package
java -jar backend/target/teaching-0.1.0.jar --spring.profiles.active=db
```

另开终端运行 npm.cmd --prefix frontend run dev。访问首页注册教师即可建班。学生通过管理员建号或导入名单取得初始密码。课程绑定和权限校验见 [账号与班级联调文档](docs/identity.md)。默认 local 模式可继续使用实验演示入口。

## 五人联调的本地账号和双班级

先按上节启动本机 Compose MySQL 和 db 后端。Node.js 在根目录执行以下命令，生成一个演示教师、两个学生、两个班和仅关联一班的课程，并检查跨班权限。密码保存在 Git 忽略的本机文件 .env.class-demo，终端仅显示账号与资源编号。脚本会保留演示数据。

```sh
node scripts/class-demo.mjs
```

[浏览器验收与组员接入示例](docs/identity-acceptance.md) 包含三角色流程、选班接口、课程权限和数据库回归测试命令。
