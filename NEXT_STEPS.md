# 新聊天交接：当前进度与接下来做什么

更新：2026-12-18。这是本轮本地优化的交接说明，供新的聊天先阅读。

## 用户当前的目标和决定

- 项目是 CourtWatch NYC，Java / Spring Boot / PostgreSQL，前端为原生 HTML、CSS、JavaScript。
- 先把网站的功能、操作反馈和管理员界面改好，在本地让用户验收。
- 管理员页面借鉴企业后台的布局，**最终保留与 Courts 等页面一致的深色配色**。中途尝试过浅色，用户后来明确决定恢复深色，不要再次改成浅色后台。
- 用户最终想要给老师测试的图文使用文档，分为 **Player** 和 **Admin** 两部分，关键功能截图配文字。**用户明确说现在先不要写，等所有功能定稿后再写。**
- 本轮没有部署线上，也没有提交或推送这些修改。继续保留现有未提交工作，不要用 reset、checkout 或清理命令覆盖。
- 不要因本地存在 Office Test Court 就把它列为必须修复的问题：用户说正式上线网站只保留三个正式场地。
- 旧交接文档里有“先收集优化清单，等用户说可以再实施”的历史流程；本轮用户已经明确授权直接优化和填充本地演示数据，无需重新等待批准。
- **网站本身不识别手写文字，没有 AI 功能**：照片只读二维码，纸上的名字/许可证号都由 admin 人工看图处理。测试和以后写文档时，用 AI/脚本生成“带手写字的签到表照片”来模拟（见下文 `docs/test-sheets/`）。
- 用户要求网页保持整洁：**删掉没有意义的说明文字**（重复标题、显而易见、重复出现的提示）；保留规则和后果类说明。新增页面文字时也按这个标准。

## 最新进度（2026-12-18 晚上）：使用说明改成网站

- 使用说明现在是 `site/` 里的 VitePress 网站，只有英文（用户决定不放中文），是唯一底稿（见 SESSION_BRIEF）。截图已从 `docs/screenshots/guide-2026-12-18/` 移到 `site/public/screenshots/`；旧的 `docs/screenshots/guide/` 已删除。
- 还没发布：要合并到 main、在仓库 Settings → Pages 选 GitHub Actions，并解决私有仓库的问题（GitHub Pro 或改公开）。

## 上一段进度（2026-12-18 下午，用量恢复后接着做完）

- **给老师的使用说明文档已写完**：https://claude.ai/artifact/B4RataWtLk2nhnbx7ByTSe （英文）。四节：About、Player guide、Admin guide、Quick test（7 步端到端测试）。插入了 25 张截图。下一步只剩用户通读、提意见。
- 新拍截图（本地）：p10 sheet check 页（已没有 Office Test Court）、a07 Bookings、a08 Transcribe、a09 打印签到表、a10 Accounts 列表、a11 账号编辑、a12 Venues、a13 Change log、a14 Test clock。共 28 张在 `docs/screenshots/guide-2026-12-18/`；没用进文档的是 p01、p03、p14。
- 上传截图注意：`upload_asset` 不接受项目目录里的路径（含中文的路径被拒），要先复制到 scratchpad 再上传。
- Office Test Court 在本地**仍是隐藏**状态，需要时在 Venues 点 Show to players。
- 代码**仍未提交**。

## 上一段进度（2026-12-18 午后，用量到上限时中断）

- **已部署上线**：当前未提交的全部代码已用 `SKIP_TESTS=1 deploy/lightsail/deploy.sh ...` 部署到 https://77-113-144-116.sslip.io（116 项测试先全过；没有新迁移，线上数据库没动；部署前没备份旧 jar，需要回退就用 git 的 604c567 重新部署）。代码**仍未提交**。
- **使用说明文档（给老师）进行中**：Claude Docs 文档 “CourtWatch NYC user guide” https://claude.ai/artifact/B4RataWtLk2nhnbx7ByTSe 。已写好第 1 节 About（网址、流程、不识别手写、测试账号 ADMIN1/TEST1–50 密码 1、demo 的定位和合成照片按钮）。**还没写**：Player guide、Admin guide、给老师的快速测试流程三节（文档里是 pending 占位）。按 guide 规定：先写完所有文字，最后再用 `mcp__claude-artifacts__upload_asset`（slug 5175c4bd-d716-4175-afd5-a68d93ec1e57）上传截图、建 blob、`![alt](blob/<id>)` 插入。
- **已拍截图**（本地 localhost，和线上同一版代码；线上不能用密码登录截图）：`docs/screenshots/guide-2026-12-18/` —— 球员（375×812）：p01 登录、p02 首页、p03 场地页、p04 场地签到表、p05 报告选格、p06 填球员+照片、p07 确认、p08 定位、p09 预约成功、p12 个人主页、p13 签到、p14 已签到、p15 警告页；管理员（1024×768）：a01 To do 总览、a02 sheet check 卡片、a03 mark booked 填名字、a04 争议卡片、a05 Reject 弹窗、a06 确认警告+搜索选人。**还缺**：sheet check 模式页（p10 要重拍，因为之前画面里有 Office Test Court）、Bookings（发布/打印/Record row/场次列表）、打印签到表页面、Accounts、Venues、Change log、Test clock。示例签到表照片：`docs/test-sheets/fgp-2026-12-18-p2-later.jpg`。
- 本地为截图隐藏了 Office Test Court（Venues 里可 Show to players 恢复）；本地新建了测试报告 #25–#28（test20/21 15:00 Court 5 已确认等）。
- 本地服务在 Claude App 终端标签 “courtwatch server” 里运行。

## 新聊天首先做什么

1. 读本文件，检查 `git status`，确认本地服务和当前页面；不要重复重做已完成的设计。
2. 警告审核页面用户已验收；Dismiss / Uphold / Overturn 和球员端警告页已检查并改好；To do 四类已用手写签到表照片真实走通并修好（见下文“To do 全流程测试”）。**服务已用新代码重启并验证。请用户看 To do 和精简后的页面，回答下文“需要用户决定”的两个问题，然后接着验收清单的 Accounts。**
3. 后续建议按下文的验收清单继续检查 Admin，再检查 Player。清单是建议的下一步，不代表已经做完或用户已经验收。
4. 功能稳定并且用户同意进入文档阶段后，再制作最终图文使用说明。

## 本地运行与页面入口

```bash
# 在项目根目录；先检查 8080 是否已有服务，避免启动第二份。
curl -fsS http://localhost:8080/api/public/config

# 服务未运行时启动，数据会保留。
./mvnw spring-boot:test-run
```

- 项目路径：`/Users/a./Desktop/NYU 相关的/26fall course/Introduce to java/Final project/courtwatch-nyc`。
- 本地首页：<http://localhost:8080/index.html>。
- 管理员：<http://localhost:8080/admin.html>，页面通过 `#tab-todo`、`#tab-bookings`、`#tab-accounts`、`#tab-venues`、`#tab-log`、`#tab-demo` 切换。
- 交接时本地服务在运行，`/api/public/config` 返回日期 `2026-12-18`、`demoMode: true`。时间会继续走，新聊天应重新读取。
- 演示管理员许可证号 `ADMIN1`，密码 `1`；普通演示账号 `TEST1` 至 `TEST50`，密码 `1`。这些是 README 已公开的虚构演示凭据，不是正式用户凭据。
- 服务重启后会需要重新登录。
- 本地 PostgreSQL 端口 `54329`，数据和照片保存在 `.courtwatch-demo/`，被 Git 忽略。**不要为了重新演示而删除整个目录。**
- 线上地址来自 README：<https://77-113-144-116.sslip.io>。本轮改动只在本地；没有检查或更新线上版本。
- `.env` 可能包含真实配置，不要把内容写入交接文件、日志输出或提交。

## 已完成的界面和交互优化

### 公共页面 / Player

- 首页和场地页明确说明：Unknown / No report 不等于 Available；灰色格子不再暗示可预约。
- Report 页面有当前选择的汇总，减少提交前忘记所选时间、场地等信息的问题。
- 首页增加当前球员的日程、报告、警告等汇总，实现在 `js/my-day.js`。

### Admin 的整体布局

- 保留深色主题，使用共享的颜色变量。新的管理员样式在 `src/main/resources/static/css/admin.css`。
- 宽屏左侧导航；较窄屏幕使用顶部横向导航。卡片、筛选、表格和操作区重新整理。
- **Accounts**：搜索、状态筛选、分页；编辑分为 Profile / Password / Access；未保存修改提醒；密码邮件显示接收对象；防止重复提交。
- **Venues**：搜索和显示状态筛选；就地编辑，分为基本信息、开放规则和位置；地图核对；未保存修改提醒；隐藏场地保留历史。
- **Change log**：真实后端分页；分类、日期、文字筛选；可读的事件说明和展开详情。
- **Test clock**：显示当前时间；快捷设置草稿；应用前确认；说明对全站、签到和警告的影响；测试时间提示条。
- **Bookings**：发布、打印、已确认预约和整张表录入，共用同一场地与日期。
- **Record row**：录入前确认具体场地、时间和结果；默认取消；提交中禁用；持久的页面内结果；区分成功、冲突和网络结果不明确。

### 最近刚完成：警告审核缺少照片和明确对象的问题

用户反馈：Warnings 中没有图片，点击 Confirm warning 后不知道警告了谁。

已修改：

- 待处理卡片显示球员姓名、许可证号、警告编号、原因、场地、日期和时间。
- 关联警告报告的照片；未签到警告没有直接关联报告时，使用其预约来源报告的照片。
- 缩略图可以打开大图；没有照片、处理中、处理失败或已擦除时显示具体说明。
- 未签到卡片显示签到记录。**预约照片只作参考，不能证明到场；不要把它当作未签到的照片证据。**
- Confirm / Dismiss / Uphold / Overturn 都先展示具体球员、警告、关联预约和操作后果。
- 弹窗默认焦点为 Cancel；提交有重复操作保护和 Saving 状态。
- 成功提示明确写出姓名和许可证号；页面内结果保留，不只显示短暂 toast。
- 新增最近 5 条已处理记录，显示球员、结果、管理员和纽约时间，刷新页面后仍能看到。
- 新接口：`GET /api/admin/warnings/recent-decisions`。原有 WarningView 增补许可证号、场地、关联照片、签到及决定信息；没有新增数据库迁移。
- 在浏览器里验证了 F 的取消操作、E 的确认操作以及刷新后历史记录保留。**本次验证确认了演示球员 E 的 Warning #1；F、G 仍待处理。**

主要相关文件：

- `src/main/resources/static/admin.html`
- `src/main/resources/static/css/admin.css`
- `src/main/java/nyu/cs6103/courtwatch/warning/WarningRepository.java`
- `src/main/java/nyu/cs6103/courtwatch/warning/WarningController.java`
- `src/test/java/nyu/cs6103/courtwatch/WarningReviewTest.java`

## 当前本地 To do 演示数据

用户明确要求填充本地数据库来模拟，不是正常球员提交流程生成的真实记录。演示账号为 `Demo Player A` 至 `H`，许可证号 `TODO-DEMO-A` 至 `TODO-DEMO-H`，说明含 `[LOCAL TODO DEMO]`。

最初填了 7 条待办；确认 E 后当前应剩 **6 条**：

| 分组 | 当前数量 | 场景 |
| --- | --- | --- |
| Sheet checks | 2 | App 中 Court 2 的预约纸上在 Court 3；纸上 Court 4 有预约但 App 漏记 |
| Reports waiting for review | 1 | 图片自动核验未完成，需要人工查看 |
| Disputed reports | 1 | 两组球员申报 Fort Greene Park 的 Court 2、14:00 |
| Warnings and appeals | 2 | F 的未签到解释；G 的疑似错误报告申诉 |

- 最近处理记录中应能看到 E（`TODO-DEMO-E`）的未签到警告已确认。
- 另外有两条支撑演示的已确认预约：Fort Greene Park Court 2 / 14:00（A、B），Court 5 / 08:00（E、F）。
- 日期为 `2026-12-18`；后续跨天或改测试时间可能影响可处理操作。
- 图片是明确标注 Synthetic local demo 的测试纸张，不是真实用户照片。E/F 的来源预约后补了参考图。
- 记录 ID 和图片路径清单：`.courtwatch-demo/todo-demo-manifest.json`。清理应按清单和关联关系只处理这组演示数据，不要清空数据库，也不要修改原有球员和预约。
- 这组数据没有加入应用启动种子或 Flyway，不会自动复制到线上。

### 补充：测试 Dismiss / Uphold / Overturn 用的备用记录（2026-12-18）

为了不耗掉 F、G，另建了一组备用记录，清单在 `.courtwatch-demo/todo-demo-extra-manifest.json`（报告 #10、预约 #6、警告 #4 #5 #6）：

- 警告 #4（H）、#5（A）：通过管理员 “Warn a player” 发出，再以球员身份申诉；随后 #4 **Uphold**，#5 **Overturn**。
- 警告 #6（H）：脚本加的 **前一天（2026-12-17）** Fort Greene Park Court 6 / 07:00 已结束预约（H、A）上的未签到警告，已 **Dismiss**。放在前一天是因为每名球员每天只能有一个预约，避免影响今天 To do 里 G/H 报告的批准。
- 这些都已处理完，To do 数量仍是 **6 条**。E 的 Warning #1 仍未申诉，可用来演示“还可以申诉一次”。
- 种子脚本：`/private/tmp/claude-501/s/999034182074/scratchpad/SeedDismissDemo.java`（临时目录，可能被清理；记录以清单为准）。

## 接下来的验收清单（尚待继续）

- [x] 用户验收最新 Warnings：能否看清对象、照片、解释、确认后果和最近处理结果。（2026-12-18 用户确认通过）
- [x] 在适当的独立演示记录上检查其余处理结果：Dismiss、Uphold、Overturn、警告后球员端能看到的状态；避免随意耗掉当前供用户查看的 F/G。（2026-12-18 完成，见下方“本轮修改”；用户尚未看过新的球员端警告页）
  - 本轮修改：
    - 球员 `warnings.html`：类型和状态用通俗文字（Counts / Appeal waiting / Appeal refused / Appeal accepted / Dismissed 等），每条写清是否算数；显示场地、日期、场号、时间和警告编号；空申诉/解释在本地提示，不发请求；提交中禁用按钮防重复。
    - 管理员 Recently handled：申诉结果显示为 “Appeal refused · warning upheld” / “Appeal accepted · warning overturned”，不再和普通确认/撤销混在一起。
    - 首页 My day（`js/my-day.js`）：只在有事可做或正在处理时提示（等你解释 / 还能申诉一次 / 管理员处理中）；终审过的警告不再一直提示 “need your attention”。
    - `js/app.js`：上述新文字的中文翻译，已在中文界面核对。
  - 观察到但未改：窄于 860px 时顶部没有 Sign out，要进 Your account → Settings 才能退出（是之前的设计）；管理员 Warnings 部分的中文翻译本来就不全。
- [x] To do 全流程：两种 sheet check 的处理、人工审核通过/拒绝、预约冲突处理，以及处理后数量和场地格子的更新。（2026-12-18 完成，见下方“To do 全流程测试”；用户尚未看过）
- [ ] Accounts：筛选分页、保存修改、取消未保存内容、密码发送对象提示、权限操作的确认与反馈。
- [ ] Venues：编辑保存、位置核对、隐藏/显示及其对球员页面的影响。
- [ ] Change log：筛选、翻页及最新操作可追溯。
- [ ] Test clock：草稿和真正应用的区别、取消确认、恢复真实时间。调整时间会产生业务效果，恢复时间不会撤销已有预约或警告。
- [ ] Bookings 的 Record row：成功、冲突、取消和连续点击时反馈是否够清楚。
- [ ] 结合用户实际窗口宽度，检查窄屏、长文字、空列表、报错和键盘操作。用户常用约 800px 宽的窗口。
- [ ] 最后从 Player 角度走一遍报告、查看日程、签到、解释和申诉，核对管理员操作后的对应结果。
- [ ] 用户确认完成后，再整理正式演示数据、按需部署，并基于最终页面制作 Player / Admin 图文使用文档。

## To do 全流程测试（2026-12-18）

### 测试用的签到表照片

- `docs/test-sheets/`：`SheetPhoto.java` 按 `sheet.html` 的版式画出当天真实签到表（带当天真二维码），填上手写风格的名字/许可证号，再做成手机拍照效果。`page1.txt` / `page2.txt` 是手写内容；`fgp-2026-12-18-p1.jpg`（7a–1p）、`-p2.jpg`（2p–9p）是生成的照片；`-p1-broken-upload.png` 是故意截断的坏图，用来制造“照片无法处理”。
- 二维码已用网站自己的 `DailySheetCode.read` 验证可读。二维码按日期变化：换日期要先用 admin 身份下载 `/api/admin/venues/<slug>/sheet-qr.svg?date=...`，再运行 `java docs/test-sheets/SheetPhoto.java <qr.svg> <entries.txt> <页码> <星期> "<日期>" <输出.jpg> <种子>`。
- 浏览器上传只能用本会话允许读的文件：路径含中文时上传会被拒，先复制到会话临时目录再上传。

### 网站实际逻辑（测试中确认）

- 照片有当天二维码 → 球员报告**自动确认**，不经 admin；没有二维码 → **自动拒绝**。网站不读手写，所以“报错场地”也会被自动确认，只能靠别人发 sheet check 发现。
- **Reports waiting for review** 只在照片本身无法处理（坏文件、处理失败）时出现，正常使用几乎不会有。
- **Disputed** 主要来自“同一个人当天第二次报名”（one-session-per-day），或两组同时抢同一格。

### 实际跑的场景（Fort Greene Park，测试账号 TEST1–TEST12，密码 1）

| 报告 | 场景 | 结果 |
| --- | --- | --- |
| #11 | test1+test2 正常报告 Court 3 11:00 | 自动确认 |
| #12 → #16 | test10 在 App 报 Court 6，纸上签的是 Court 2；test12 发 sheet check | admin Warn test10 并把预约移到 Court 2；test12 看到“You were right…” |
| #15 | test5 在浏览器发 sheet check：纸上 Court 4 12:00 有 test7/test8，App 没有 | admin “It is signed: mark booked” → 该格显示已约（不记录名字） |
| #14 | test3+test4 上传坏图 | 进入 review，admin Approve |
| #13 | test9+test1 报 Court 5 13:00（test1 已有 11:00） | 进入 Disputed，admin Reject |
| #18、#20、#19 | 为测试新弹窗另建的坏图报告与 sheet check | #18 用旧代码误拒（页面未刷新）；#20 用新弹窗 Reject 并写原因；#19 “Nothing to fix” |

这些都已处理完，To do 仍是原来的 **6 条**演示数据。今天 Fort Greene Park 上新增了几条测试预约（Court 3 11:00、Court 2 11:00、Court 4 12:00、Court 1 12:00），整理正式演示数据时要考虑。

### 本轮修改

- **To do 的 Approve / Reject / Approve instead / It is signed: mark booked / Nothing to fix**：原来一点就生效、只有一闪而过的 toast（如 “Report 14: CONFIRMED”）。现在先弹确认框（场地时间、发送人、球员、后果，默认 Cancel），结果写在 “Needs your attention” 下方并保留；重复点击保护。Reject 可填写给球员看的原因（按情况预填），球员在 My reports 看到这个原因，而不是 “Rejected after review.”。
- **Disputed 卡片**写明是谁当天已有哪一场（如 “test1 (TEST1) already has Court 3 at 11:00 today.”）；这种情况下 Approve instead 不再是主按钮。后端新增 `ReportRepository.sameDayBookingsFor`，`ReviewItem.sameDayBookings`；`ConfirmationRulesTest` 增加断言。
- Sheet check 不再保存内部原因 “Today's sheet: compare the photo with the app.”（球员和 admin 都会看到这句，没有意义）。`ReportProcessingHandler` 改动。
- **精简说明文字**：首页和场地页去掉长提示条，图例改为 “No report yet (may be taken)”；首页去掉 My day 的副标题和 “Scan the code…”；Report 页去掉重复的灰格提示、照片下的二维码提示，两种模式的介绍各缩成一句；Admin 去掉页面副标题、Accounts/Venues/Change log/Test clock 的重复副标题、“Select a name to view details”、Recently handled 的说明、All clear 的附加说明，Sheet checks/Disputed 的说明缩成一句。新文字已加中文翻译。

### Mark booked 填写名字（2026-12-18，用户确认要加）

- 点 “It is signed: mark booked” 后，弹窗可选 Singles 1 小时 / Doubles 1 或 2 小时，并按照片填写球员名字和许可证号（单打 2 行、双打 8 行；看不清的行留空）。名字和许可证号要成对填写，许可证号自动转大写，重复或格式不对会在弹窗内提示、弹窗不关闭。
- 保存后预约带上这些球员：有账号的按许可证号关联到账号，在自己的场次里看到并需要签到；没有账号的只记名字。
- 保存前检查：该格（双打 2 小时则两格）是否已被占；名单里有人当天已有一场则拒绝，并写明是谁、哪一场，什么都不保存。
- 后端：`ReportService.validateSheetPlayers`、`TranscriptionService.Entry` 新增 `players`、`ReviewService.markBooked(..., playType, hours, players)`、`ReportRepository.activeSessionsForPermits`、`POST /api/admin/reports/{id}/mark-booked` 接收可选 JSON `{playType, durationHours, players:[{fullName, permitNumber}]}`（不传时同旧行为）。`SheetCheckTest` 新增 2 个测试。
- 浏览器验证：签到表照片新增手写行 “1p Court 2: test5, test12”（`docs/test-sheets/fgp-2026-12-18-p1-later.jpg`），test9 发 sheet check #23，admin 填名字后标记已约；test5 的场次里出现 Court 2 13:00，需要签到。
- Bookings 的 “Record row”（整张表录入）用的是同一个后端，但界面还**没有**加名字输入。

### 所有给警告的地方都由 admin 手动选人（2026-12-18，用户要求）

用户规定：网站不识别手写，所以**凡是给警告/确认警告的地方，都必须由 admin 手动搜索并选择球员**（输入名字或许可证号 → 列出名字和 permit → 点选 → 再确认）。系统不再自动选人，也不预先列出人。

- **Confirm warning / Uphold warning**（To do 的 Warnings and appeals）：确认弹窗里有 “Who gets the warning?” 搜索框，必须先选人才能确认。选的就是警告上的人 → 照常确认/维持；**选了别人 → 警告改给选中的人**（用户确认的规则）：原警告变 Dismissed（申诉则算 Overturned），选中的人得到同一场次/报告、同类型的已确认警告，可申诉一次。如果选中的人已有同一场的同类警告，会提示并且不改。Dismiss / Overturn 不给警告，所以不需要选人。
- **报告卡片上的 Warn**：打开时不再预先列出 “booked this hour / sent this report” 的人；搜索后，相关的人在结果里带这个提示。
- **Bookings 的 Revoke and warn**：不再自动警告报告人，弹窗里搜索选人 + 填原因；按钮改名 “Revoke and warn”，现在所有预约（包括 admin 录入的）都有这个按钮。
- **Warn a player**：本来就是搜索选人，没变。
- 后端：`WarningService.decide(..., chosenAccountId)` 返回 `Decided`；`POST /api/admin/warnings/{id}/decision` 接收可选 `accountId`，改给别人时返回 `{status: "MOVED", movedToWarningId}`；`WarningRepository.hasSame/copyConfirmedTo`；`SessionChangeService.revoke(..., Long warnAccountId)`，`RevokeRequest` 新增 `warnAccountId`（旧的 `warnReporter` 仍兼容）。`WarningReviewTest` 新增“改给别人”和“选同一人维持申诉”的测试。
- 浏览器验证：另建备用警告 #8（Demo Player A，前一天 Court 6 07:00 未签到），不选人点确认被拦下；选 test11 后确认 → A 的 #8 撤销，test11 得到 #9，Recently handled 两条都显示。报告卡片 Warn、Revoke and warn 都只打开看过再取消，没有改动数据。备用记录已写入 `todo-demo-extra-manifest.json`（警告 4、5、6、8、9）。

### 未改、需要用户决定
- “Reports waiting for review” 几乎不会出现。是否改成“照片里找不到二维码时交给 admin 人工看”，而不是自动拒绝？
- Warn 弹窗的 “Move the booking to” 列出所有场地，包括已被占的和当前这格。

## 已做验证及其范围

最近警告改动运行：

```bash
./mvnw -q -Dtest=WarningReviewTest,AttendanceIntegrationTest test
```

结果：WarningReviewTest 4 项 + AttendanceIntegrationTest 7 项，全部通过。覆盖身份、预约照片回退、签到状态、缺图/已擦除照片、最近决定、申诉最终时间、5 条数量上限及管理员访问限制。

- 临时前端交互检查通过：默认取消、取消不发送请求、重复点击保护、具体收件对象反馈、最近处理记录、申诉结果、照片状态、网络结果不明确。
- 浏览器实际验证通过：照片正常显示；确认弹窗明确 F 的身份；取消不处理 F；确认 E 后待办数从 7 降为 6，显示具体姓名；刷新后 E 的处理历史仍存在。
- 前一轮 Accounts / Bookings 改动曾运行 AccountAdminTest 14 项、ModificationTest 12 项、WebApiTest 7 项，通过。它们不是最近警告改动后的全量回归。
- 2026-12-18 09:59 在当前未提交修改上运行全量 `./mvnw test`：113 项全部通过（0 错误、0 失败）。之后只改了前端（warnings.html、admin.html、my-day.js、app.js），已运行 WebApiTest 7 + WarningReviewTest 4 + AttendanceIntegrationTest 7 项，全部通过；`node --check` 和 `git diff --check` 通过。提交前仍建议再跑一次全量。**仍未提交。**
- 2026-12-18 To do 修改（含 Java）后再跑全量 `./mvnw test`：113 项全部通过（0 错误、0 失败）；`git diff --check` 通过。浏览器里已验证新确认弹窗（Reject 带原因、Nothing to fix）、结果保留、页面精简后的首页/Admin 版式；服务重启后（见下）又在浏览器里验证：Disputed 卡片写明 “test2 (TEST2) already has Court 3 at 11:00 today.”、Approve instead 不再是主按钮、Reject 预填这句原因且球员看到它；新的 sheet check 不再带内部原因；球员首页 My day 和 Report 页精简后正常。为此另建并处理了测试报告 #21（Reject）、#22（Nothing to fix），To do 仍为 6 条。
- 改静态文件后需运行 `./mvnw -q process-resources`，运行中的服务才会读到新文件（它读的是 target/classes）。
- 2026-12-18 加入“所有警告都手动选人”后再跑全量 `./mvnw test`：116 项全部通过（0 错误、0 失败），`git diff --check` 通过；服务已重启（终端标签 “courtwatch server”）。
- 2026-12-18 加入 mark booked 填写名字后再跑全量 `./mvnw test`：115 项全部通过（0 错误、0 失败），`git diff --check` 通过；服务已再次重启（同一终端标签）。
- 2026-12-18 10:37 经用户同意重启了本地服务：现在运行在 Claude 桌面 App 的 Terminal 面板标签 “courtwatch server” 里（`./mvnw spring-boot:test-run`），可在那里 Ctrl-C 停止。App 的 preview_start 因 macOS 不允许读取 Desktop 文件夹而启动失败，所以改用终端标签。重启后所有人需要重新登录。
- `git diff --check` 通过。

## 其他资料和注意事项

- `docs/CLAUDE_HANDOFF.md`、`docs/PROJECT_SUMMARY.md`、`docs/REQUIREMENTS_TRACE.md` 有历史背景。本文件记载本轮最新 UI 决定；旧文件的截图、测试数量、配色描述可能滞后。
- `docs/USER_GUIDE.md` 和 `.zh.md` 之前已有少量功能说明改动，但还没按最新界面重做截图；不要把它们当作最终给老师的文档。
- 前端静态资源由 Spring Boot 服务。只改 CSS/HTML 时要确认服务实际读取了新资源；改 Java 后需重启服务，不能只刷新浏览器。
- 使用浏览器工具时，每次依据最新页面状态定位按钮；To do 每 10 秒刷新，旧的数字元素编号可能已经指向其他按钮。优先稳定的语义定位；若使用编号，应同一次操作里读取最新状态再定位，避免误处理演示记录。
- 临时截图与辅助脚本在 `/tmp/courtwatch-todo-preview/`，可作排查参考，但不是长期交付文件。最终文档截图要在界面定稿后重新拍。

## 可直接复制给新聊天的开场白

> 请先阅读项目根目录的 NEXT_STEPS.md，接着当前未提交的本地修改继续。我们正在优化 CourtWatch NYC 的管理员体验，最新完成的是警告照片、明确确认对象和最近处理记录。先检查当前页面和待办状态，接着按我的反馈优化；管理员保留深色，暂不写最终使用文档，也先不部署。
