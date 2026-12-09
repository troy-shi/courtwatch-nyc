# 测试指南：11-29 做的改动，你自己怎么测

整理于 2026-11-29。每一项写了：**怎么做** → **应该看到什么**。改动的详细记录在 `DESIGN_ITERATIONS.md` 第 29–57 轮。

---

## 0. 准备

1. 演示服务器要在运行：终端里 `./mvnw spring-boot:test-run`，打开 <http://localhost:8080>。（关掉时在那个终端标签里按 Ctrl+C，不要直接关标签。）
2. 开两个浏览器窗口：
   - **普通窗口**：球员 test1（登录框填 `TEST1`，密码 `demo-player-2026`）。
   - **无痕窗口**：管理员（`admin@courtwatch.test` / `demo-admin-2026`）。
   - 两个账号要分开窗口，因为同一个浏览器只能登录一个账号。
3. 用到"测试时钟"的测试，测完一定要在管理员页 **Demo test clock → Back to real time** 恢复真实时间。

---

## 1. 最快的 10 分钟检查（最重要的几项）

| # | 怎么做 | 应该看到 |
|---|---|---|
| 1 | 普通窗口打开首页 → 点 Fort Greene Park | 场地页左上角有"← All courts"，照片上的标签最后一个是"Directions ↗" |
| 2 | 场地页往下滚 | 表格下面有"Usually busy on Sundays"（按今天是星期几）柱状图，说明文字写着"没人上报的预约不计入" |
| 3 | test1 登录 → Report | 开始时间默认选中**当前小时**；已经过去的时段后面标"(ended)"，选不了 |
| 4 | 第 2 位球员填 `test2` / `TEST2` → **Get on-site code** → **Use the venue location (demo only)** → **Use a synthetic test photo instead** | 照片区出现合成照片的预览（场号、时间、名字、现场码） |
| 5 | 点 **Send report** | 显示"Report N received. What happens next: …"；不用刷新，几秒后下面 My reports 里状态自动变成 CONFIRMED |
| 6 | 同一窗口打开 Fort Greene 场地页 | 刚才那个格子显示 Singles |
| 7 | 回到 Report，选**同一个**场号和时间 | 下面出现提示"Court X at HH:00 already has a confirmed booking…" |
| 8 | 打开 **Check in** | 刚才的场次下面有"Check in here until HH:00"按钮；点它 → 选演示位置 → 显示 Checked in |
| 9 | 浏览器打开 <http://localhost:8080/abc> | 网站自己的"Page not found"页，不是英文报错页 |
| 10 | 终端里跑 `./mvnw test`（约 3 分钟） | 最后 `Tests run: 79, Failures: 0, Errors: 0` |

---

## 2. 逐项测试

### 首页

| 功能 | 怎么做 | 应该看到 |
|---|---|---|
| 网站图标 | 看浏览器标签页 | 深色底、荧光绿网球图标 |
| 跳到正文 | 页面刚打开时按一次 Tab | 左上角出现"Skip to main content"，回车后跳过导航 |
| 加载占位卡片 | 刷新首页 | 场地卡片出来前有一张灰色占位卡片（本机很快，可能一闪而过） |
| 开场动画 | 打开 <http://localhost:8080/?intro> | 先播动画，点"Choose a court"或按 Esc 进入首页 |

### 场地页（Courts → Fort Greene Park）

| 功能 | 怎么做 | 应该看到 |
|---|---|---|
| 导航 | 点"Directions ↗" | 新标签打开 Google 地图，终点是球场 |
| 只看今天 | 首页和场地页找日期按钮或日期框 | 都没有，只写着"Only today's sheet is shown: these courts are booked on the day, at the courts."；表发布后"Court sheet"下面有"Report a booking here"。在地址栏打开 `/api/public/venues/fort-greene-park/schedules/` 加明天的日期 → 400，提示同一句话 |
| 键盘操作 | 按 Tab 到表格里，再按方向键、Home、End | 整个表格只占一次 Tab；方向键在格子之间移动 |
| 管理员直接发布 | 无痕窗口（管理员）打开场地页 → 点一个还没发布的日期（例如"Tue Dec 1"） | 出现"Publish this sheet"；点了以后表格自动出现，按钮消失（会真的发布那一天的表） |

### 上报页（test1）

| 功能 | 怎么做 | 应该看到 |
|---|---|---|
| 照片预览 | 不用合成照片，选一张电脑里的图片 | 下面出现预览和"确认名字、许可证号、现场码清楚可读"的提示 |
| 换场号清除 | 领码并生成合成照片后，换一个场号 | 现场码作废、预览消失，提示要重新领码 |
| 取消要写理由 | My reports 里点 **Cancel booking** | 网站自己的确认框，有一个"Reason"输入框；不写字时红色按钮点不了。写了理由再点 → "Booking cancelled."，下面的记录写着"Cancelled before the start: 你写的理由"；服务器终端里同场球员的取消邮件带着 "Reason: …" |

### 签到页

| 功能 | 怎么做 | 应该看到 |
|---|---|---|
| 签到窗口 | test1 上报一个今天稍晚开始的时段（例如两小时后），确认后打开 Check in | 写"Check-in opens at HH:00."，没有按钮；到了开始时间（页面开着也会自己更新）按钮出现；结束后写"This session has ended." |

### 管理员页（无痕窗口）

| 功能 | 怎么做 | 应该看到 |
|---|---|---|
| 标题和计数 | 打开 Admin | 顶部"Administration"；跳转按钮"Warnings and appeals to decide"上有绿色数字（现在是 9） |
| 看完整照片 | 先让 test1 上报一张**普通图片**（不点合成照片）→ 它会进"Reports waiting for review" → 点缩略图 | 新标签打开完整照片 |
| 确认框 | 点"Reject as suspected false report"、"Confirm warning"或"Disable account" | 先弹出确认框写明后果；点 Cancel 什么都不会变 |

### 展示屏

| 功能 | 怎么做 | 应该看到 |
|---|---|---|
| 服务器时间 | 打开 <http://localhost:8080/kiosk.html?v=fort-greene-park> | 右上角时间是服务器时间；用测试时钟改时间后，1 分钟内跟着变 |

### 其他

| 功能 | 怎么做 | 应该看到 |
|---|---|---|
| 密码显示 | 登录页密码框右边点"Show" | 密码变成明文，按钮变"Hide" |
| 中文 | 页面最下面 Language 选"中文" | 新加的文字（柱状图、签到窗口、申诉等）都有中文；测完选回 English |
| 设计版本 | 页面最下面 Design 换成其他版本 | 新组件颜色跟着变；测完选回 Night Court |
| 安全响应头（可选） | 浏览器开发者工具 → Network → 点页面请求 → Response Headers | 有 Content-Security-Policy、Referrer-Policy、Permissions-Policy |

---

## 3. 一条完整路线：警告 → 暂停上报 → 申诉

演示库里 test1 现在有 2 条待处理的警告，正好用来测。

1. **第 3 条警告**：普通窗口 test1 上报一次，照片用**普通图片**（不点合成照片）→ 无痕窗口管理员在"Reports waiting for review"里点"Reject as suspected false report" → 确认框里确认。test1 多了一条待处理警告。
2. **确认 3 条**：管理员在"Warnings and appeals to decide"里，把 test1 的 3 条都点"Confirm warning"（每条都会先弹确认框）。
3. **暂停**：test1 打开 Warnings → 看到红色"Reporting is paused until …"（7 天后）；打开 Report 点 Get on-site code → 提示"Reporting is paused until …"。
4. **申诉**：test1 在 Warnings 里，任选一条已确认的警告，填理由 → **Send appeal** → 状态变 APPEALED，写着"处理前仍然算数"（所以仍然是暂停状态）。同一条不能再申诉第二次。
5. **撤销**：管理员在同一个区里看到"Appeal: …"和申诉理由 → 点 **Overturn** → test1 刷新 Warnings：这条变 DISMISSED、写着"这是最终决定"，暂停解除（只剩 2 条确认的警告）。
6. （可选）对另一条申诉点 **Uphold warning**：先弹确认框；维持后仍然算数，暂停结束时间不变。
7. 服务器终端里能看到"DEMO ONLY … email to test1@gmail.com"的通知邮件，申诉后的决定写着"after your appeal. This decision is final."

---

## 3.5 签到提醒邮件

1. test1 上报一个今天稍晚的时段（同伴填 test2），等它变成 CONFIRMED。
2. 无痕窗口管理员：**Demo test clock** 设成那个时段开始前 5 分钟 → 1 分钟内，服务器终端里出现两封 "check-in opens at HH:00"（test1、test2 各一封）。
3. 测试时钟设成开始时间 → 1 分钟内出现两封 "check in now"，写着"Check in before …"。
4. 每封只发一次；同伴是没有账号的人时，整场不发提醒。
5. 想真的收到邮件：`.env` 里已经有 `COURTWATCH_MAIL_REDIRECT_TO`（所有邮件都转到那个测试邮箱，正文第一行写着本来发给谁）。还要把 `COURTWATCH_MAIL_HOST=smtp.gmail.com` 那行取消注释，并把密码换成 Gmail 的应用专用密码，然后重启服务器。
6. **测完点 Back to real time。**

---

## 4. 跨天测试（用测试时钟）

1. 普通窗口打开场地页，记下"Today"是哪天；另开一个标签打开展示屏。
2. 无痕窗口管理员：**Demo test clock** 设成明天上午 9 点 → **Set time**。
3. 回到场地页那个标签（先切到别的标签再切回来）→ 页面自动刷新，"Today"变成明天。展示屏 1 分钟内自动换成明天的日期和表。
4. **测完点 Back to real time。**（这会顺便发布明天的签到表，没关系。）

---

## 5. 断网和登录失效提示

1. 场地页开着，在终端按 Ctrl+C 停掉服务器。
2. 点一个已预约的格子 → 详情框里显示"Cannot reach CourtWatch right now. Check your connection and try again."
3. 重新启动服务器。在一个**之前就开着、没刷新**的上报页上点 Get on-site code → 显示"Your sign-in has ended. Please sign in again."（服务器重启后登录会失效）。

---

## 6. 幻灯片

- 打开 <https://claude.ai/artifact/B4VGhoEWk6myPYUyNGy9Dm>，共 10 页，讲稿在每页的备注里。
- 封面的 `[Your name]` 换成你的名字。
- 现在只有你自己能打开；要给别人看，在页面的 Share 菜单里分享。

---

## 7. 测完想恢复干净的演示数据

1. 终端里 Ctrl+C 停掉服务器。
2. 运行 `rm -rf .courtwatch-demo`。
3. 重新 `./mvnw spring-boot:test-run`。第一次启动要大约 20 秒生成 50 个测试账号和 6 周的虚构历史。

注意：这样会清掉你之前手动加的两个测试场地（TEST Classroom、TEST Home）。
