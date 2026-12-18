# CourtWatch NYC 新会话简报

新开对话只读这一份。需要细节时再查：`docs/PROJECT_SUMMARY.md`（需求全文）、`docs/CLAUDE_HANDOFF.md`（技术细节）、`README.md`、`docs/CODE_TOUR.md`（代码讲解路线）。更新于 2026-12-17。

**Git**：在 `feature/first-working-version` 上做，12-10 已全部推到 GitHub，并通过 PR #4 合并进了 `main`（GitHub 首页显示新 README）。合并后分支上又多了几个提交（网站截图、简报），`main` 落后它几个提交；要更新首页就再开 PR 合并。本地有备份分支 `backup/before-scrub-2026-12-10`（推送前把用户的发件邮箱从历史里清掉，这是清理前的样子，可以删）。

**12-10 深夜的改动已提交（832142c）**：签到表核对能选所有没结束的时段、第三种"签的是别的球员"（V20）、管理员"撤销并警告"、场地表停在当前时间、首页英尺和 Directions、改名马上显示、改 permit 跟着换号、删账号删照片、封面上传、中文翻译补齐。问老师最终要交什么的草稿：`docs/FINAL_SUBMISSION_QUESTION.md`（署名换成了占位符）。

**12-11 上午全面审查后的改动，还没提交，但 12-12 已部署到线上**（从工作区直接打包）：管理员页改成标签页（To do / Bookings / Accounts / Venues / Change log / Test clock），操作结果改成底部弹出提示（原来在 7600 px 长页面的最下面，看不到）；手机顶栏一行放下（品牌只留圆点，Sign out 挪到 My account 页）；列表项统一成"标题 + 状态标签 / 说明 / 按钮"三层，状态用大白话（Waiting for an administrator 等）；只读输入框看起来像文字；没封面的场地页不再有一大块黑框；管理员可以"对球员隐藏"场地并恢复（V21，不删历史）；README 和 `docs/REQUIREMENTS_TRACE.md` 改掉过时说法（不存在的测试名、已删的登录限制、HTTPS 已部署、管理员页新名字）。测试 100 个全过，本地数据库 V21。 12-11 晚上又加了：6 MetroTech 封面（V22，Claude 画的原创插画）、新场地 **370 Jay Street**（V23，老师办公室可能在这里或 6 MetroTech，坐标取自 OpenStreetMap 楼中心，150 m）。本地所有账号密码改成 `1`（和线上一样，只改了本地数据库；重置演示后会回到 `demo-player-2026`）。

**12-17 界面小改（没提交，也没部署到线上）**：顶栏任何宽度都是一行（860 px 以下 Sign out 收进 My account，长名字截断）；"NYC Parks permit" 统一改成 "permit"（只有 Fort Greene 自己的介绍还提到，因为那里是真的公园）；没人上报时首页卡片和场地表各显示一句说明，不再是一排 "No reports"；图例里 Checking photo 改成圆点，和 Available 区分开；场地表、账号和操作记录的时间固定用纽约时间；场地表各列等宽。只改了页面文件，当时测试 100 个全过。

**12-17 上报错误和警告改简单（V24–V26，没提交，没部署）**：
- 球员：选场号和时段、拍照、可写一句说明，不用再三选一。发送成功后整页换成"Sent to an administrator / Booking confirmed"，点 Done 回到上一个页面（直接打开的就回场地页）。
- 管理员 Sheet checks：只有 Nothing to fix 和 Warn；网站显示空着时多一个"It is signed: mark booked"。
- Warn 打开单独的窗口：搜索球员（名字、邮箱、permit，完全匹配排第一）选人，选理由（Mismatch / Wrong report），备注可不填。警告会关掉这条上报，**网站上的预约默认保留不动**（用户决定：没有手写识别，管理员也不一定及时看到）；选 Mismatch 且场次没结束时，可选 Move the booking to（场号 + 时间），把预约挪到照片上看到的那一行。警告和挪场地在同一个事务里：目标时段被别人占了就什么都不变。球员打开 Check in 页会自动弹窗，让他去纸上写的场地（挪过的会写明原来和现在的场地），同场的人也会看到；页面开着时每 30 秒刷新一次。**适合放进展示讲并发和事务**（测试 `aMoveAndANewBookingForTheSameHourNeverBothGetIt`）。选定一个人后只留这一个，点 Change 重选。待审核和有争议的上报也有 Warn；Warnings 面板里有 Warn a player，可单独警告任何球员。
- 管理员发的警告马上算数、排队发邮件、可申诉一次；只有没签到的警告先待处理。旧的三种核对记录转成备注。
- 测试用的签到表放在 `Test Picture/`（不进 git，只在那一天有效）。
- **打印纸质签到表**（管理员专用）：场地页的 Court sheet 和 Admin → Bookings 都有 Print the paper sheet，打开 `sheet.html`，可打印或存成 PDF，带当天二维码；球员看不到按钮，服务器也拒绝给二维码。管理员在场地页不再看到 Report a booking here。以后不用再靠脚本生成签到表。
- **使用文档** `docs/USER_GUIDE.md`（英文，给老师）和 `docs/USER_GUIDE.zh.md`（中文，内容相同），改功能时两份一起改。12-17 用 Git 里的文件做过一次"老师第一次运行"的测试：一条命令能启动，没配邮箱时验证码和链接写在服务器窗口里，改邮箱和忘记密码都能走通。

**12-18 My account 改成个人主页（已提交，12-18 已部署）**：点顶栏名字先看到主页（头像、显示名、简介 + Edit profile / Settings 两个按钮）。Edit profile（`account.html#edit`）只改头像、显示名、简介，选图马上预览，Save 一次保存、Cancel 不保存。Settings（`#settings`）是菜单：← Back 回主页，Change email（`#email`）和 Change password（`#password`）各开一页，最下面 Sign out。纸上姓名球员不能再改（管理员在 Admin → Accounts 改），`POST /api/account/name` 已删。使用文档两份已改。设计和计划在 `docs/superpowers/`。测试 104 个全过。

**12-18 首页美化第一轮（已提交，12-18 已部署）**：Night Court 主题下首屏变矮，搜索和 Use my location 一行；场地变成三列图片卡片（手机一列），封面统一 16:10 并渐变进卡片；整张卡片可点，"Court sheet →" 代替黄按钮；"Permit required" 移到标题下一句；How it works 每步一句；手机不显示二维码；去掉 Back to welcome。其他四个主题和浅色模式检查过。设计在 `docs/superpowers/specs/2026-12-18-home-visual-design.md`。370 Jay Street 和 6 MetroTech 封面几乎一样，以后单独重画。

**12-18 用地址添加测试场地（f98dda6，12-18 已部署；部署前的程序备份在服务器 `~/backups/2026-12-18-before-add-court/`，线上数据库没动）**：Admin → Venues 右上角 "Add a court" 按钮，点开才出现地址表单（像网购收货地址那样排：街道 + Apt 一行，城市 + 州 + 邮编一行，封面是带预览的虚线框）：像填快递地址一样填街道（必须门牌号开头）、Apt/Suite、城市、州、5 位邮编、场地名（不填用街道）。服务器用 OpenStreetMap（Nominatim，`schedule/AddressLookup`）查，只接受查到门牌号 + 街道且邮编一致的结果；建 6 片场、07:00–22:00、150 m，同一事务里发布当天签到表（`POST /api/admin/venues/from-address`）。测试用 `support/SavedAddressAnswers` 代替网络，106 个测试全过。本地实测 370 Jay St 查到的点和原来的 370 Jay Street 相差 67 m；本地数据库多了一个 "Office Test Court"。之后又改：地址表单可选封面图（先传 `/covers`，再随 from-address 保存，只接受本站上传的图）；完整表单平时隐藏，点某个场地的 Edit 才出现在那个场地正下方，只用来修改（PUT）；重画列表前先把表单移回原位。`POST /api/admin/venues`（填经纬度新建）已按用户决定删掉，测试改为直接用 `VenueRepository.insert` 建场地。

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
- 上报：手机定位在场地半径（统一 150 m）内，照片里有**当天、这个场地**签到表上的签名二维码（`schedule/DailySheetCode`，HMAC(`COURTWATCH_SHEET_SECRET`)，ZXing 解码）。对上就确认，不对就 REJECTED 并写原因，照片坏了才转人工。不识别手写，不用 AI。签到表和 app 不一致时可发"签到表核对"给管理员，管理员看照片决定怎么改、要不要警告。
- 只有开场前确认的场次要签到。开场前取消不记警告；没签到记待处理警告；确认的警告满 3 条暂停上报 7 天；每条可申诉一次。
- 场地：Fort Greene Park、**6 MetroTech Center**（教室所在楼，V15，永久保留）和 **370 Jay Street**（V23）。（线上原来的 Home Test 已在 12-17 重建时去掉。）
- 最终设计：Night Court。

## 运行

```bash
./mvnw spring-boot:test-run   # 演示版 http://localhost:8080（内嵌 PostgreSQL 54329）
./mvnw test                   # 104 个测试
rm -rf .courtwatch-demo       # 重置演示数据（先停服务器）
```

- 演示账号（12-17 起代码、本地、线上统一，用户定的）：管理员 permit `ADMIN1`，球员 `TEST1`–`TEST50`（邮箱 `testN@player.com`），密码都是 `1`。管理员和 test1 的真实邮箱只设在本地和线上数据库里，不写进代码。
- **本地现状（12-17 重置过）**：旧的测试记录全部清掉，重建了全新的演示数据（用户决定：数据库里只有 1 个管理员、50 个 test 账号、3 个场地和当天的签到表，没有任何预约、上报、警告；`DemoDataSeeder` 也不再自动生成六周的假历史，所以 "Usually busy" 暂时显示历史不够）。为了方便测试，登录仍是管理员 permit `ADMIN1`、球员 `TEST1`–`TEST50`，密码都是 `1`（直接改的本地数据库）。旧数据备份在项目外面 `../courtwatch-demo-backup-2026-12-17`（61 MB，确认不要了可以删）。`.courtwatch-demo/` 不进 git，所以老师运行代码时本来就是全新数据，用的是代码里的演示账号。**线上的旧记录还没清**，部署时一起清，清之前要用户确认。
- 第二个实例：`-Dspring-boot.run.jvmArguments="-Dcourtwatch.demo-dir=target/ui-check -Dcourtwatch.demo-db-port=54339" -Dspring-boot.run.arguments=--server.port=8081`。
- Claude 的 preview_start 运行 `./mvnw` 会被 macOS 拦，改用 Bash 后台启动，再用 preview_start 打开 url。`./mvnw test` 会覆盖 `target/classes`，正在跑的旧服务器要重启才对得上。
- 截图脚本（Node 直接控制无界面 Chrome，2 倍清晰度、可登录）在 scratchpad `shots/shoot.mjs`，不在项目里。

## 线上部署

- <https://77-113-144-116.sslip.io>：AWS Lightsail（Ohio，1 GB，Ubuntu 24.04，Caddy 自动 HTTPS，固定 IP `77.113.144.116`）。停止计费要删除实例和固定 IP。
- SSH 密钥 `~/.ssh/courtwatch-lightsail-us-east-2.pem`。部署（先自己跑测试）：`SKIP_TESTS=1 deploy/lightsail/deploy.sh 77.113.144.116 ~/.ssh/courtwatch-lightsail-us-east-2.pem`。指南 `docs/DEPLOY_LIGHTSAIL.md`。
- 服务器设置 `/etc/courtwatch/courtwatch.env`（root）：数据库密码、pepper、`COURTWATCH_SHEET_SECRET`。密钥永远不显示、不经过聊天。
- 线上最新部署：**2026-12-17，新版（V26），数据库已按用户确认清空重建**：只有 1 个管理员、50 个球员、3 个场地和当天签到表；Home Test 已去掉。重建前的数据库、图片、旧程序备份在服务器 `~/backups/2026-12-17-before-v26/` 和本机 `../courtwatch-live-backup-2026-12-17/`。
- **线上账号**：和代码里的演示账号一样（见上面"演示账号"），只有管理员和 test1 的邮箱是直接在线上数据库里设的真实地址。线上也能发信，只发给这两个邮箱（见"邮件现状"）。
- 打印材料在 `docs/print/`：按天的签到表在 `sign sheet/<场地名>/`（四个场地各一个文件夹，不进 git，印着能用的当天码；12-10、12-11、12-12 是新版，12-12 起有 370 Jay Street），演示流程单 `courtwatch-demo-flow.pdf`，测试指南 `courtwatch-test-guide.pdf`。生成脚本在 scratchpad `sheetgen/`。

## 邮件现状（本地和线上都能发真邮件，12-17）

- 发件人 `CourtWatch NYC`，用用户的学校邮箱和应用专用密码。设置只在本地 `.env` 和服务器 `/etc/courtwatch/courtwatch.env`，不进 git、不经过聊天。
- `COURTWATCH_MAIL_ONLY_TO`（代替了原来的 REDIRECT_TO）：**只有管理员和 test1 的两个真实邮箱会真的收到**，其他账号的邮件只写在日志里，因为 `@player.com` 是编的。网页也会如实显示"没有真的发出"。
- 忘记密码只给球员。线上实测：TEST1 真发、TEST5 只写日志、ADMIN1 不触发。
- 关掉线上发信：把 `/etc/courtwatch/courtwatch.env.before-mail-2026-12-17` 复制回 `courtwatch.env` 再重启。课程结束后提醒用户删掉应用专用密码，并清掉服务器上的 `COURTWATCH_MAIL_*`（还有旧的 `courtwatch.env.with-mail`）。
- 下面是之前的情况：

- Gmail 拒绝了原来 `.env` 里的应用专用密码（日志里 `MailAuthenticationException`）。
- **线上**：12-10 展示前改回"只写日志"（`courtwatch.env` 恢复成 `courtwatch.env.before-mail` 的内容；带 Gmail 的版本另存为 `/etc/courtwatch/courtwatch.env.with-mail`，换回去就 `sudo cp` 再重启）。现在线上发不出邮件，管理员"发邮件链接"会显示链接在服务器日志里。
- **本地**：`.env` 已补 `COURTWATCH_MAIL_HOST=smtp.gmail.com`，发件账号改成用户指定的网站发件 Gmail（地址只在本地 `.env`）；但这个账号刚改过安全设置，Google 暂时不让生成应用专用密码，两步验证也还没开，所以本地发信也会失败（忘记密码页面照样显示"已发出"，错误只在日志）。`.env` 第 9 行现在是用户填的 10 位字符，不是应用专用密码（可能是真实登录密码，已提醒用户删掉）。改动前的备份在 scratchpad `env.before-host`、`env.before-sender`。
- 所有邮件都转到 `COURTWATCH_MAIL_REDIRECT_TO`（为了不发给 test2–test50 的 @gmail.com 陌生地址）。
- 下一步三选一：换一个常用的 Gmail、过一两天再给这个账号生成应用专用密码、或改用 AWS SES。项目结束后：用户在 Google 删掉应用专用密码，Claude 删掉服务器和本地 `.env` 里的 `COURTWATCH_MAIL_*`。

## 技术要点

- 纯 JDBC（`JdbcClient`）+ `TransactionTemplate`，不用 JPA。Flyway 迁移 V1–V26；新增迁移要改 `CourtWatchNycApplicationTests` 的数量。
- 抢场由 PostgreSQL 约束决定（`confirmed_slots` 唯一键、部分唯一索引）。双打两个小时在同一事务里写。加锁顺序：先 report 行，再 session 行。报告只追加、只改状态；冲突保留为 `CONFLICT`。
- 后台任务和业务改动在同一事务里入队，用 `FOR UPDATE SKIP LOCKED` 领取。`ConfirmationService` 不能注入 `JobDispatcher`（循环依赖）。SSE 只在提交后发送（`ScheduleEvents.publishAfterCommit`）。业务时间用注入的 `Clock`（演示可调），任务队列用真实时间；页面用 `/api/public/config` 的 `today`/`now`。
- 账号（V19）：`AccountAdminService` 加/改/停用/删除；删除用 savepoint 接住外键拒绝，用过的账号改为抹掉个人信息（状态 `DELETED`，"Deleted player"），连参与者表里的 permit、名字和审计详情一起抹。设置密码链接表 `password_links`（只存 SHA-256，24 小时、一次，密钥在 `#` 后面）；忘记密码每个账号 1 分钟最多 1 封（一条 SQL 判断并写入）。演示数据按角色找管理员（改了管理员邮箱不会多建一个）。邮箱验证码只用于"改邮箱"。
- 照片先按 EXIF 方向转正再处理（`EvidenceProcessor.readBounded`）。密码：BCrypt(HMAC-SHA256(pepper, 密码))。CSP 只允许同站资源。

## 展示（12-10 晚上约 8 点，用户排在最后几个）

- **幻灯片**：Google Slides「CourtWatch NYC」<https://docs.google.com/presentation/d/10_sILcrJKV8B3IKAvfW7uPoBP_oGykcT4sOxTGqf5GM/edit>，现在 19 页，改都改这一份（旧的 Slides artifact 不用了）。顺序：封面、问题、灵感、怎么用、**On the live site（截图）**、四条要求总表、架构、**代码页 1**、并发、**代码页 2**、不能重复约、**代码页 3**、演示、测试（95 / 19）、局限、谢谢、**What comes next**、备用（防作弊）、**备用：账号管理（截图）**。代码页的讲者备注里写了什么时候切 VS Code。用 Google Slides 连接器改：先读 revisionId 再带 `requiredRevisionId` 写；插图要公开网址（截图已放在网站 `/img/slides/`）。
- **讲稿** `docs/TALK_SCRIPT.md`（中英对照）；**代码讲解** `docs/CODE_TOUR.md`（建议只在并发和实时推送两处切 VS Code）；**截图原图** 在网站 `static/img/slides/`（使用文档的截图在 `docs/screenshots/guide/`）。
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
- 还没做、要用户决定的：页脚的设计和语言切换器去不去。
- 网站发信（见上面"邮件现状"）。
- 最终提交前给老师准备测试账号（两个球员 + 管理员，用用户新注册的邮箱），交之前去掉线上邮件转发，先处理 test2–test50 的 @gmail.com 邮箱。
- 线上密码都是 `1`（用户定的，方便老师登录）：老师看完后提醒用户改密码或关掉网站。
- 等用户决定删不删：kiosk 页、改球员名单、清除空白行（日历导出 12-17 已按用户决定删掉）。改邮箱、个人简介等个人资料功能已决定保留。备用录屏还没做。
- 以后（企业级）：ECS + RDS + S3、Redis 推送、Secrets Manager、自有域名、CI/CD、监控。
