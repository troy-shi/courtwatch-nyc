# CourtWatch NYC 新会话简报

新开对话只读这一份。需要细节时再查：`docs/PROJECT_SUMMARY.md`（需求全文）、`docs/CLAUDE_HANDOFF.md`（技术细节）、`README.md`。更新于 2026-12-09，分支 `feature/first-working-version`（`main` 只有 proposal）。

## 工作规则（必须遵守）

1. 提交和 PR 不加任何 Claude 署名（不加 Co-Authored-By，不加 "Generated with"）。
2. 代码精简：扩展现有类，不建平行的；不留没用的 import。
3. 大改后给一份"可能多余或薄弱的功能"清单，用户决定前不删。
4. 只用虚构数据。不提交 `.env`、密码、密钥、真实姓名、真实 permit 号、真实签到表照片；用户公寓位置不进代码；`static/img/hero.jpg` 版权不明，不提交。
5. 用中文回答；不提原创性、页数限制和截止日期。
6. 每次提交前跑 `./mvnw test`，如实报告。
7. 新需求先记进 GitHub issue #1（先读正文，再 `gh issue edit 1 --body-file`），用户说"清单齐了"再一起改；有疑问的放"待定"区。

## 项目和作业

纽约公园网球场凭 permit 打球，现场纸质表占场。网站把纸质表搬到网上：球员在场地范围内拍下当天签到表（带当天二维码）上报 → 服务器解码二维码后确认 → 所有人实时看到；开场后要现场签到，没签到记待处理警告，管理员裁决。

作业（`../Course materials/FinalProjectDescription.docx`）：至少 3 个"高级概念"（技术，不是功能）；老师说"联网 + 多线程服务器 + 数据库"只是基础，要做更多，比如多用户并发和事务原子性；被订的时段不能再订；5 分钟展示；说明外部库。项目对应：并发与事务（数据库约束 + 显式 JDBC 事务）、多线程（有界线程池、持久任务队列、定时任务）、网络 + SSE 实时推送、安全（Spring Security、BCrypt + pepper、CSRF）。

和 proposal（`docs/proposal/CourtWatch_NYC_Proposal_V11.docx`）对照：已全部实现，HTTPS 部署在线。12-10 起上报改成"定位 + 当天签到表二维码"，不再识别手写（用户决定：Java 项目不做机器学习）。剩下的局限：定位能伪造；permit 是否本人没法验证。

## 已定的规则

- 登录用 permit 号或邮箱 + 密码。名字和头像公开；纸上姓名登录后可见；permit 号只有管理员可见。
- 只显示当天的签到表；管理员每天发布表，不发布就是封场。可以上报当天任何没结束的时段。
- 每人每个场地每天一场。单打 2 人 1 小时；双打 4–8 人，1 或连续 2 小时。
- 两个场地都开放 07:00–22:00，最后一场 21:00（9p）开始，签到表 7a–9p（V16，12-09 用户要求；之前 V13 是 21:00）。
- 只有**开场前确认**的场次才要签到；开场后才确认的场次不查签到（页面写 "No check-in needed"）。演示签到要先用测试时钟调到开场前（流程单 `docs/print/courtwatch-demo-flow.pdf`：20:50 报 21:00 场，再调到 21:02 签到）。
- **上报方式（12-10 改，用户决定不用 AI）**：提交时手机定位必须在场地半径内；照片里必须有**当天、这个场地**签到表上印的二维码（`schedule/DailySheetCode`：内容是 `report.html?v=场地&d=日期&t=签名`，签名 = HMAC(`COURTWATCH_SHEET_SECRET`)，ZXing 直接解码）。对上就自动确认；没二维码、别的日期、别的场地、伪造的码都直接 REJECTED 并写原因；只有照片坏了才转人工审核。手写内容不再识别。签到表可以提前打印很多天（每天一张）。管理员取某天二维码：`/api/admin/venues/{slug}/sheet-qr.svg?date=`；demo 合成照片用 `/api/reports/demo-sheet-qr.svg`。
- 场地范围：到场地圆心的 haversine 距离 ≤ 半径。半径统一 150 m（Android 地理围栏指南建议至少 100–150 m；V14 把 Fort Greene 从 250 改成 150，12-09）。不做"拍二维码回家补签"：纸上二维码是固定的，照片能转发。
- 拒绝定位就不能上报和签到。定位可被伪造，靠管理员抽查。
- 开场前取消不记警告（要写理由）；没取消又没签到才记警告；确认的警告满 3 条暂停上报 7 天；每条确认的警告可申诉一次。
- 签到提醒：开场前 5 分钟和开场时各一封；同伴没账号的场次不查签到。测试邮件全部转到 `.env` 里的 `COURTWATCH_MAIL_REDIRECT_TO`。
- 最终设计：Night Court（默认）。

## 运行

```bash
./mvnw spring-boot:test-run   # 演示版 http://localhost:8080（内嵌 PostgreSQL 54329）
./mvnw test                   # 90 个测试
rm -rf .courtwatch-demo       # 重置演示数据（先停服务器）
```

- 管理员 `admin@courtwatch.test` / `demo-admin-2026`；球员 `test1`–`test50`（permit `TESTN` 或 `testN@gmail.com`）/ `demo-player-2026`；清单在 issue #3。**线上**这 50 个球员的密码 12-09 改成了 `1`（直接改线上数据库，哈希在服务器上用 pepper 算）；本地、代码和指南 PDF 还是 `demo-player-2026`。12-10 用户要求把**线上管理员**（`admin@courtwatch.test`，permit 也改成了 `ADMIN1`，代码里还是 `ADMIN-DEMO-001`）的密码也改成 `1`；网站是公开的，展示后要问用户要不要改回去。12-10 用户要求把线上 test1 的邮箱换成用户自己的邮箱（permit 仍是 TEST1，密码 1），地址不写进仓库；演示数据改成按 permit 找测试账号，这样改了邮箱重启也不会重复建号。
- 没配邮件时，验证码和邮件打印在服务器终端。
- 第二个实例：`-Dspring-boot.run.jvmArguments="-Dcourtwatch.demo-dir=target/ui-check -Dcourtwatch.demo-db-port=54339" -Dspring-boot.run.arguments=--server.port=8081`。
- Claude 的 preview_start 运行 `./mvnw` 会被 macOS 拦（Desktop 权限），改用 Bash 后台启动，再用 preview_start 打开 url。
- 手机拿不到定位：浏览器定位要 HTTPS，局域网 IP 是 HTTP。演示用 "Use the venue location (demo only)"（只在浏览器还没授权定位时出现）。

## 线上部署（2026-12-09 上线）

- 网址 <https://77-113-144-116.sslip.io>：AWS Lightsail，Ohio（us-east-2），$7/月 1 GB，Ubuntu 24.04，Caddy 自动 HTTPS，固定 IP `77.113.144.116`。新账号不让建 2 GB。
- SSH 密钥 `~/.ssh/courtwatch-lightsail-us-east-2.pem`（不在项目里）。部署：`SKIP_TESTS=1 deploy/lightsail/deploy.sh 77.113.144.116 ~/.ssh/courtwatch-lightsail-us-east-2.pem`（先自己跑过测试）。指南 `docs/DEPLOY_LIGHTSAIL.md`。
- 服务器配置在 `/etc/courtwatch/courtwatch.env`（root 权限）：数据库密码、pepper、`COURTWATCH_SHEET_SECRET`（签当天二维码）。12-10 删掉了不再用的 `ANTHROPIC_API_KEY` 和 `COURTWATCH_OCR_*`。密钥永远不显示、不经过聊天。
- 线上是 demo 模式：测试账号和密码公开。今天的看板上有很多自动测试留下的记录（12-09），12-10 起干净。
- 12-10 上午用户要求把线上 12-10 的预约全部删掉（8 条，含 Claude 用 SQL 加的 3 条）；删之前备份在服务器 `~/backups/courtwatch-2026-12-10-before-clear.dump`，照片挪到 `~/backups/photos-2026-12-10/`。之后部署了 23aca47（签到表核对 + 提交前确认，V18），线上迁移到 V18。
- **管理员消息提醒**（用户先在本地看过，12-10 部署了 6fc9aad）：每页顶栏 Admin 旁的数字和标签页标题里的 (N)，管理员页最上面的 Needs your attention，签到表核对单独一栏（`ReviewService.inbox`，`GET /api/admin/reports/inbox`）。
- **首页搜索改进**（用户手机上搜 "6metrotech" 找不到；本地看过后 12-10 部署了 763780a）：忽略大小写、空格和标点，打错一两个字母也能找到相近的（`index.html` 的 `matchVenue`）；加了 Search 按钮，搜完显示找到几个或没找到，并有 Show all courts。 完全没匹配时提示 "No courts match … Other courts:" 并照常列出所有场地（12-10 部署了 9c1be09）。
- 停止计费要删除实例和固定 IP（停机也收费）。
- 打印材料在 `docs/print/`：`sign sheet/`（不进 git，签到表上印的是能用的当天码）是按天的签到表，12-10、12-11 × 6 MetroTech / Fort Greene / Home Test 是新版（没有 CODE 栏，底部 1.35 英寸当天二维码，纠错 M），12-09 和 `fortgreenepark2026-12-10.pdf` 是旧版别用。外面是演示流程单 `courtwatch-demo-flow.pdf` 和测试指南 `courtwatch-test-guide.pdf`（12-10 改成新流程，全程 test1 / 1，搭档 test2）；空白模板 `courtwatch-sign-up-sheet.pdf` 还是旧版。生成脚本不在项目里（scratchpad `sheetgen/`）：`SheetQr.java`（用项目的 `DailySheetCode` 和线上 `COURTWATCH_SHEET_SECRET` 生成某天二维码，密钥经 ssh 读进环境变量，不显示）、`make_sheet.py`（`QRSVG`、`VENUE`、`DAYTEXT`、`ALLDAY`）、`make_guide.py`、`make_flow.py`，Chrome headless 打印。
- 第二个场地 **6 MetroTech Center**（教室所在的楼，`6-metrotech-center`，40.694320, −73.986050，大楼中间，150 m，6 片场，07:00–21:00）：V15 永久加入，所有环境都有（用户 12-09 要求"网站里永远有"，名字不带 test）。从那里选 Fort Greene（约 1 km）会被拒。

## 技术要点

- 纯 JDBC（`JdbcClient`）+ `TransactionTemplate`，不用 JPA。Flyway 迁移 V1–V18；新增迁移要改 `CourtWatchNycApplicationTests` 的数量。
- 抢场由 PostgreSQL 约束决定（`confirmed_slots` 唯一键、部分唯一索引）。双打两个小时在同一事务里写。加锁顺序：先 report 行，再 session 行。
- 报告只追加、不删除，只改状态。冲突的上报保留为 `CONFLICT`。
- 后台任务和业务改动在同一事务里入队；用 `FOR UPDATE SKIP LOCKED` 领取。`ConfirmationService` 不能注入 `JobDispatcher`（循环依赖）。
- SSE 只在提交后发送（`ScheduleEvents.publishAfterCommit`）。业务时间用注入的 `Clock`（演示可调）；任务队列用真实时间。
- 页面用 `/api/public/config` 返回的 `today`/`now`，不用浏览器时钟。"开到午夜"存成 `23:59:59.999999`，用 `Venue.endHour()`/`hasEnded()`。
- 处理流程：`ReportProcessingHandler` 去元数据、缩略图、`DailySheetCode.read` 找二维码、`problem(...)` 判断。测试用 `sheetPhoto(day)`/`submitMatchingSingles`/`SyntheticPhotos.broken()`（转审核）。12-10 用前一晚 4 张真实手机整页照片试过，ZXing 都读出了底部二维码（约 0.1 秒）。
- **12-10 用户要求清理并已删除**：AI 识别（`ocr/` 包、anthropic-java 依赖、线上 key）和现场码（接口、`SiteCodeTest`、审核页的码），V17 删掉 `site_codes`、`ocr_results` 表；旧打印文件；过时文档（MORNING_SUMMARY、TEST_GUIDE、LOGIC_REVIEW、DESIGN_ITERATIONS、IMPLEMENTATION_PLAN、design-variants、design-versions）；本机 `target/`、`.courtwatch-demo/`。没提交的文件放在废纸篓 `courtwatch-cleanup-2026-12-10/`。
- **签到表核对**（12-10 加，V18）：上报页可选 "The sheet doesn't match the app"，选场号、时段和"纸上有人签 / 纸上空着"，同样查定位和当天二维码，然后进管理员待审核（`reports.source` = `SHEET_SHOWS_BOOKED`/`SHEET_SHOWS_EMPTY`，本身不变成预约）。管理员同意：纸上有人签 → 用录入整张表的方式标成已约；纸上空着 → 撤销占着的预约，并给原预约人一条待处理警告；之后核对记录变成 `RESOLVED`（`ReviewService.resolveSheetCheck`，测试 `SheetCheckTest`）。提交预约前页面会再问一次"这是你签的那一行吗"。
- 照片先按 JPEG 的 EXIF 方向（3/6/8）转正再处理（`EvidenceProcessor.readBounded`，12-09 修：iPhone 竖拍的照片之前是横着送去识别的）。
- 上报页发送后显示进度卡（已收到 → 读取中 → 结果）；场地表有待核对的上报时显示 "Checking photo"。
- 密码：BCrypt(HMAC-SHA256(pepper, 密码))，任意长度都行；旧格式的哈希也认。
- CSP 只允许同站资源；静态文件从 `target/classes` 读，改 HTML/JS 后要重启。

## 待办和待定

- **已提交**（12-09，到 `5d5cdcf` 为止，含 V14 半径 150 m、V15 的 6 MetroTech Center 和它的签到表）：部署、Claude 识别和提速、进度卡、营业到 21:00、签到表和测试指南。还没推送到 GitHub。
- **用户测完 12-09 晚上的实拍后要做**：识别提示词加"划掉的不算，用旁边重写的值"，并把 7a…9p 对应的时间逐个写出来（issue #1 已记）；改完用划掉重写的实拍照片测。部署会重启服务器、重置测试时钟，用户在测试时不要部署。
- **用户这两天的测试**：12-09 手写实拍测试，12-10 课上测试（用打印的签到表和测试指南）。测完看后台识别结果，把照片当真实评测集，算误确认率、自动确认率、平均秒数。
- **Home Test 场地**（12-09，用户要求）：只在线上数据库（`home-test`，24 小时，300 m，6 片场），在用户住处附近；坐标和地址不写进项目。签到表 `docs/print/sign sheet/home-test-2026-12-09.pdf`、`…-12-10.pdf`（12a–11p，每天 3 页，`ALLDAY=1 make_sheet.py`）。测完要问用户删不删。
- **上报成功界面**（12-09）：识别通过后表单换成成功界面（场地、场号、时间、要不要签到），Back to start 回到同场地的空白表单。
- **6 MetroTech Center 已上线**（12-09）：课上演示在教室选 Fort Greene 被拒、选 6 MetroTech 成功。本地用模拟坐标验证过（领码、合成照片确认）；教室里真手机的室内定位还没测过。
- 本地演示 12-09 全新重开：旧的 `.courtwatch-demo` 挪到了 scratchpad 备份（会话临时目录，可能被清掉）。
- **要和用户确认**：issue #1 里写着"取消激活入口，账号由管理员添加"，但 12-09 用户听完"Activate permit = 用已有 permit 开账号，一个 permit 一个账号"的解释后说支持现在的做法。先问清楚，再更新 issue #1。
- **演示脚本 `docs/DEMO_SCRIPT.md` 过时**（12-09 工作区里有一份没提交的改动，不是 Claude 这次改的）：改成线上网址 + 手机演示、81→89 个测试、并发测试是 2 个不是 3 个；限制改成"识别没用真实手写评估过（属于机器学习评估，不在 Java 课范围）"和"单台服务器，SSE 在内存里，多实例要 Redis"。README 的已知局限也要补上识别评估这条。
- **展示**：用户排在最后几个，大约晚上 8 点讲，所以用 8p 那一格；提前传一张照片热身。
- **还没定**：线上要保留多久（问老师，问题清单在 `docs/QUESTIONS_FOR_INSTRUCTOR.md`）；公开的测试密码要不要改；签到表要不要加"写错了划掉，在旁边改"的提示（加的话也要改识别提示词并测试）。
- **2026-12-07 测试发现、还没记进 issue #1**：上报页不标已订时段，当天已有预约也照样能领码；场地表不会自动滚到当前时间；演示位置每次都要重选；管理员页太长、账号列表不分页、封面要手填路径；页脚的设计和语言切换器可能多余。
- **等用户决定删不删**：kiosk 页、日历导出、改球员名单、改邮箱、清除空白行、个人简介。
- **以后（企业级版本）**：ECS + RDS + S3、Redis 推送、Secrets Manager、自有域名、CI/CD、监控；识别要先建真实手写评测集再定门槛。
