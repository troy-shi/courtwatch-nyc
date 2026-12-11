# CourtWatch NYC 新会话简报

新开对话只读这一份。需要细节时再查：`docs/PROJECT_SUMMARY.md`（需求全文）、`docs/CLAUDE_HANDOFF.md`（技术细节）、`README.md`、`docs/CODE_TOUR.md`（代码讲解路线）。更新于 2026-12-10 深夜（展示后）。

**Git**：在 `feature/first-working-version` 上做，12-10 已全部推到 GitHub，并通过 PR #4 合并进了 `main`（GitHub 首页显示新 README）。合并后分支上又多了几个提交（网站截图、简报），`main` 落后它几个提交；要更新首页就再开 PR 合并。本地有备份分支 `backup/before-scrub-2026-12-10`（推送前把用户的发件邮箱从历史里清掉，这是清理前的样子，可以删）。

**12-10 深夜（展示后）本地改动，还没提交、没部署**（线上还是 230bf6f / V19）：签到表核对能选所有没结束的时段，新增第三种"签的是别的球员"（V20）；管理员"撤销并警告"（直接给已确认的警告）；场地表打开停在当前时间（表格自己滚动，表头固定）；首页近距离用英尺、卡片加 Directions；改姓名后马上显示新名；管理员打开球员页也有 demo 提示条；改 permit 时没结束的场次跟着换号；删除账号时删掉他上传的签到表照片（V20 加 `ERASED`）；场地封面改成上传（`/api/public/covers/`）；中文翻译补齐（账号页、密码页、整个管理员页）。测试 99 个全过。本地数据库已迁到 V20。问老师最终要交什么的草稿：`docs/FINAL_SUBMISSION_QUESTION.md`。

## 工作规则（必须遵守）

1. 提交和 PR 不加任何 Claude 署名（不加 Co-Authored-By，不加 "Generated with"）。
2. 代码精简：扩展现有类，不建平行的；不留没用的 import。
3. 大改后给一份"可能多余或薄弱的功能"清单，用户决定前不删。
4. 只用虚构数据。不提交 `.env`、密码、密钥、真实姓名、真实 permit 号、真实签到表照片、用户的邮箱地址；用户公寓位置不进代码；`static/img/hero.jpg` 版权不明，不提交、不放进截图。
5. 用中文回答；不提原创性、页数限制和截止日期。解释时用最简单的口语（见记忆 explain-style）。
6. 每次提交前跑 `./mvnw test`，如实报告。
7. 新需求先记进 GitHub issue #1（先读正文，再 `gh issue edit 1 --body-file`），用户说"清单齐了"再一起改；有疑问的放"待定"区。展示后要做的事集中在 issue #1 最上面的「展示后再做（12-11 起）」。

## 项目和作业

纽约公园网球场凭 permit 打球，现场纸质表占场。网站把纸质表搬到网上：球员在场地范围内拍下当天签到表（带当天二维码）上报 → 服务器解码二维码后确认 → 所有人实时看到；开场后要现场签到，没签到记待处理警告，管理员裁决。

作业（`../Course materials/FinalProjectDescription.docx`）：至少 3 个"高级概念"；"联网 + 多线程服务器 + 数据库"只是基础，要做多用户并发和事务原子性；被订的时段不能再订；5 分钟展示；说明外部库。项目对应：并发与事务（数据库唯一键 + 显式 JDBC 事务）、多线程（有界线程池、持久任务队列、定时任务）、网络 + SSE 实时推送、安全（Spring Security、BCrypt + pepper、CSRF）。12-10 的展示是 prototype，用户决定只讲清楚这些要求，其余展示后再做。

## 已定的规则

- 登录用 permit 号或邮箱 + 密码。**没有注册页**：管理员在 Admin → Accounts 加账号（当面给密码，或发一次性设置密码链接）。登录页有 "Forgot your password?"。输错密码不再锁定（用户要求去掉）。名字和头像公开；纸上姓名登录后可见；permit 号只有管理员可见。管理员顶栏只有 Courts 和 Admin。
- 只显示当天的签到表；管理员每天发布表，不发布就是封场。可以上报当天任何没结束的时段。
- 每人每个场地每天一场。单打 2 人 1 小时；双打 4–8 人，1 或连续 2 小时。两个场地都开放 07:00–22:00，最后一场 21:00。
- 上报：手机定位在场地半径（统一 150 m）内，照片里有**当天、这个场地**签到表上的签名二维码（`schedule/DailySheetCode`，HMAC(`COURTWATCH_SHEET_SECRET`)，ZXing 解码）。对上就确认，不对就 REJECTED 并写原因，照片坏了才转人工。不识别手写，不用 AI。签到表和 app 不一致时可发"签到表核对"给管理员。
- 只有开场前确认的场次要签到。开场前取消不记警告；没签到记待处理警告；确认的警告满 3 条暂停上报 7 天；每条可申诉一次。
- 场地：Fort Greene Park 和 **6 MetroTech Center**（教室所在楼，V15，永久保留）。线上另有 Home Test（用户住处附近，坐标不进项目）。
- 最终设计：Night Court。

## 运行

```bash
./mvnw spring-boot:test-run   # 演示版 http://localhost:8080（内嵌 PostgreSQL 54329）
./mvnw test                   # 99 个测试
rm -rf .courtwatch-demo       # 重置演示数据（先停服务器）
```

- 代码里的演示账号：管理员 `admin@courtwatch.test` / `demo-admin-2026`（permit `ADMIN-DEMO-001`）；球员 `test1`–`test50`（permit `TESTN` 或 `testN@gmail.com`）/ `demo-player-2026`。
- **本地现状**：12-10 直接改了本地数据库，管理员变成 permit `ADMIN1`、密码 `1`、用户的测试邮箱；重置演示数据会变回上面的样子。本地今天的 6 MetroTech 表上有 Claude 为截图录的几条虚构预约。
- 第二个实例：`-Dspring-boot.run.jvmArguments="-Dcourtwatch.demo-dir=target/ui-check -Dcourtwatch.demo-db-port=54339" -Dspring-boot.run.arguments=--server.port=8081`。
- Claude 的 preview_start 运行 `./mvnw` 会被 macOS 拦，改用 Bash 后台启动，再用 preview_start 打开 url。`./mvnw test` 会覆盖 `target/classes`，正在跑的旧服务器要重启才对得上。
- 截图脚本（Node 直接控制无界面 Chrome，2 倍清晰度、可登录）在 scratchpad `shots/shoot.mjs`，不在项目里。

## 线上部署

- <https://77-113-144-116.sslip.io>：AWS Lightsail（Ohio，1 GB，Ubuntu 24.04，Caddy 自动 HTTPS，固定 IP `77.113.144.116`）。停止计费要删除实例和固定 IP。
- SSH 密钥 `~/.ssh/courtwatch-lightsail-us-east-2.pem`。部署（先自己跑测试）：`SKIP_TESTS=1 deploy/lightsail/deploy.sh 77.113.144.116 ~/.ssh/courtwatch-lightsail-us-east-2.pem`。指南 `docs/DEPLOY_LIGHTSAIL.md`。
- 服务器设置 `/etc/courtwatch/courtwatch.env`（root）：数据库密码、pepper、`COURTWATCH_SHEET_SECRET`。密钥永远不显示、不经过聊天。
- 线上最新部署：230bf6f（含网站截图 `static/img/slides/`），数据库迁移到 V19。数据库备份在服务器 `~/backups/`（最近一次 `courtwatch-2026-12-10-before-v19.dump`）。
- **线上账号**（直接改的线上数据库，代码里没有）：管理员 permit `ADMIN1` / 密码 `1`，邮箱是用户的测试邮箱；50 个球员密码都是 `1`；test1 的邮箱是用户自己的。网站公开，展示后要问用户要不要改密码。
- 打印材料在 `docs/print/`：按天的签到表在 `sign sheet/`（不进 git，印着能用的当天码；12-10、12-11 是新版），演示流程单 `courtwatch-demo-flow.pdf`，测试指南 `courtwatch-test-guide.pdf`。生成脚本在 scratchpad `sheetgen/`。

## 邮件现状（还没配好，展示后再弄）

- Gmail 拒绝了原来 `.env` 里的应用专用密码（日志里 `MailAuthenticationException`）。
- **线上**：12-10 展示前改回"只写日志"（`courtwatch.env` 恢复成 `courtwatch.env.before-mail` 的内容；带 Gmail 的版本另存为 `/etc/courtwatch/courtwatch.env.with-mail`，换回去就 `sudo cp` 再重启）。现在线上发不出邮件，管理员"发邮件链接"会显示链接在服务器日志里。
- **本地**：`.env` 已补 `COURTWATCH_MAIL_HOST=smtp.gmail.com`，发件账号改成用户指定的网站发件 Gmail（地址只在本地 `.env`）；但这个账号刚改过安全设置，Google 暂时不让生成应用专用密码，两步验证也还没开，所以本地发信也会失败（忘记密码页面照样显示"已发出"，错误只在日志）。`.env` 第 9 行现在是用户填的 10 位字符，不是应用专用密码（可能是真实登录密码，已提醒用户删掉）。改动前的备份在 scratchpad `env.before-host`、`env.before-sender`。
- 所有邮件都转到 `COURTWATCH_MAIL_REDIRECT_TO`（为了不发给 test2–test50 的 @gmail.com 陌生地址）。
- 下一步三选一：换一个常用的 Gmail、过一两天再给这个账号生成应用专用密码、或改用 AWS SES。项目结束后：用户在 Google 删掉应用专用密码，Claude 删掉服务器和本地 `.env` 里的 `COURTWATCH_MAIL_*`。

## 技术要点

- 纯 JDBC（`JdbcClient`）+ `TransactionTemplate`，不用 JPA。Flyway 迁移 V1–V20；新增迁移要改 `CourtWatchNycApplicationTests` 的数量。
- 抢场由 PostgreSQL 约束决定（`confirmed_slots` 唯一键、部分唯一索引）。双打两个小时在同一事务里写。加锁顺序：先 report 行，再 session 行。报告只追加、只改状态；冲突保留为 `CONFLICT`。
- 后台任务和业务改动在同一事务里入队，用 `FOR UPDATE SKIP LOCKED` 领取。`ConfirmationService` 不能注入 `JobDispatcher`（循环依赖）。SSE 只在提交后发送（`ScheduleEvents.publishAfterCommit`）。业务时间用注入的 `Clock`（演示可调），任务队列用真实时间；页面用 `/api/public/config` 的 `today`/`now`。
- 账号（V19）：`AccountAdminService` 加/改/停用/删除；删除用 savepoint 接住外键拒绝，用过的账号改为抹掉个人信息（状态 `DELETED`，"Deleted player"），连参与者表里的 permit、名字和审计详情一起抹。设置密码链接表 `password_links`（只存 SHA-256，24 小时、一次，密钥在 `#` 后面）；忘记密码每个账号 1 分钟最多 1 封（一条 SQL 判断并写入）。演示数据按角色找管理员（改了管理员邮箱不会多建一个）。邮箱验证码只用于"改邮箱"。
- 照片先按 EXIF 方向转正再处理（`EvidenceProcessor.readBounded`）。密码：BCrypt(HMAC-SHA256(pepper, 密码))。CSP 只允许同站资源。

## 展示（12-10 晚上约 8 点，用户排在最后几个）

- **幻灯片**：Google Slides「CourtWatch NYC」<https://docs.google.com/presentation/d/10_sILcrJKV8B3IKAvfW7uPoBP_oGykcT4sOxTGqf5GM/edit>，现在 19 页，改都改这一份（旧的 Slides artifact 不用了）。顺序：封面、问题、灵感、怎么用、**On the live site（截图）**、四条要求总表、架构、**代码页 1**、并发、**代码页 2**、不能重复约、**代码页 3**、演示、测试（95 / 19）、局限、谢谢、**What comes next**、备用（防作弊）、**备用：账号管理（截图）**。代码页的讲者备注里写了什么时候切 VS Code。用 Google Slides 连接器改：先读 revisionId 再带 `requiredRevisionId` 写；插图要公开网址（截图已放在网站 `/img/slides/`）。
- **讲稿** `docs/TALK_SCRIPT.md`（中英对照）；**代码讲解** `docs/CODE_TOUR.md`（建议只在并发和实时推送两处切 VS Code）；**截图原图** `docs/screenshots/`。
- **演示分设备**：手机登录 test1 / 1 上报和签到，数据线 + QuickTime 投到电脑；电脑登录管理员 ADMIN1 / 1，一个标签页开 6 MetroTech 场地表，一个开管理员页（测试时钟 20:50 → 21:02，结束后 Back to real time）。演示第 2 步拍 Fort Greene 12-10 的表（人不在那里被拒），第 3 步拍 12-09 的旧表（没有当天码被拒）。
- 问老师的问题：`docs/QUESTIONS_FOR_INSTRUCTOR.md`（剩 6 条）。

## 12-10 晚上的新情况（另一个对话补充）

- **工作区有一大批没提交的改动，不是这个对话做的**：迁移 `V20__sheet_check_other_players_and_erased_photos.sql`（签到表核对新增 `SHEET_SHOWS_OTHER`、删账号时一并删掉照片）、20 多个 Java/页面/测试文件、`docs/FINAL_SUBMISSION_QUESTION.md`（问老师最终要交什么的草稿）。新对话接手时先 `git status` / `git diff` 看清楚，跑 `./mvnw test`，确认没问题再提交；V20 还没部署到线上。
- **幻灯片**：用户自己重排过（加了网络、多线程、事务、安全四页例子，Thank you 放到最后）。"局限"那页 12-10 删掉了，现在 **21 页**：…17 测试 → 18 What comes next → 19 防作弊 → 20 账号管理 → 21 Thank you（18–20 是备用页）。What comes next 左边三条：Password-reset emails from the site's own address / Test accounts for the instructor / The court sheet opens at the current hour。
- **平板用的 PDF 讲稿**不在项目里：`/Users/a./.codex/visualizations/2026/12/10/01a261e7-dcc1-7253-b516-19da66044da6/courtwatch-script/CourtWatch_NYC_Speaking_Notes.pdf`，改 `script-data.json` 后用 `node build-pdf.cjs` 重新生成（22 页，页码自动跟幻灯片数）。12-10 改过：签到写成"已做好、今天不演示"（之前误写成"还在完善"），删掉局限页并重新编号。改前的备份在 scratchpad。
- **警告**：用户决定展示时不演示，说法是"功能有，今天不演示，下周把管理员流程改简单"。真正要改的已记进 issue #1：管理员能直接"撤销并警告"、签到表核对两个选项容易选反、警告发邮件。
- **线上数据**：test1 + test2 有 6 MetroTech 12-10 20:00 的 6 号场（演示用）。test3 发过几条签到表核对：误录的 1 号场 20:00 预约（会话 6379、报告 6394）和 3 号场核对（6395）已由 Claude 按网站撤销/拒绝的规则在数据库里改掉，改前备份 `~/backups/courtwatch-2026-12-10-before-undo.dump`；#6396（6 号场 21:00，"纸上有人签"）请用户在管理员页点 Reject，可能还挂着。管理员页上"待审核 7 / 有争议 21 / 警告 24"大多是之前测试留下的旧数据。
- **本地 8080 服务器已经停了**；线上不受影响。
- **用户想真正学会讲自己的代码**（教授问 REST API 用在哪没答上来）。建议：开对话按 `docs/CODE_TOUR.md` 带着走一遍请求，教 REST（`@RestController`、GET/POST/PUT/DELETE、JSON）、三层、事务、线程池、SSE、唯一约束，再出题考。说明见记忆 explain-style。

## 待办：展示后再做（2026-12-11 起，详情在 issue #1）

- 个人资料编辑功能保留（头像、显示名、简介、姓名、邮箱、密码）；改名回显旧名已修好，邮箱验证码要等发信配好再测。issue #1 已用 `gh` 更新到 12-10 深夜的状态。
- 还没做、要用户决定的：permit 叫法（网站多处写成真的 NYC Parks permit）；管理员页太长；页脚的设计和语言切换器去不去。
- 网站发信（见上面"邮件现状"）。
- 最终提交前给老师准备测试账号（两个球员 + 管理员，用用户新注册的邮箱），交之前去掉线上邮件转发，先处理 test2–test50 的 @gmail.com 邮箱。
- 线上密码都是 `1`：要不要改、线上保留多久；Home Test 场地删不删；本地演示数据要不要重置。
- 等用户决定删不删：kiosk 页、日历导出、改球员名单、清除空白行。改邮箱、个人简介等个人资料功能已决定保留。备用录屏还没做。
- 以后（企业级）：ECS + RDS + S3、Redis 推送、Secrets Manager、自有域名、CI/CD、监控。
