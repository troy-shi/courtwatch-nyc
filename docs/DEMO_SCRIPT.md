# 5 分钟展示脚本（草稿，等你批阅）

整理于 2026-11-29。按秒分段：左边是要点和操作，右边是可以直接念的英文。所有操作都是网站真实能做的事。
要证明的三件事：①解决真实问题；②不是简单增删改查（并发、事务、多线程、实时推送）；③限制说实话。

---

## 展示前准备（提前 10 分钟）

1. 启动演示：`./mvnw spring-boot:test-run`，打开 <http://localhost:8080>。
2. 开两个浏览器窗口并排：
   - 左边：**Courts → Fort Greene Park**（场地页，不登录）。
   - 右边：用 test1（`TEST1` / `demo-player-2026`）登录，打开 **Report**。
3. 再开一个无痕窗口，用管理员（`admin@courtwatch.test` / `demo-admin-2026`）登录，打开 **Admin**。
4. 提前跑一次并发测试，把结果留在终端里：`./mvnw test -Dtest=ConcurrencyIntegrationTest`（3 个测试本身约 5 秒，加上启动整个命令约 1 分钟，所以一定要提前跑）。
5. 首页地址加 `?intro` 可以再播一次开场动画（每个标签页只自动播一次）。
6. 备用方案：每一步截一张图放进幻灯片；网络或电脑出问题时直接讲截图。
7. 幻灯片（10 页，英文，讲稿在每页的备注里）：<https://claude.ai/artifact/B4VGhoEWk6myPYUyNGy9Dm>。封面的 `[Your name]` 换成你的名字；现在只有你自己能打开，要给别人看需要在页面的 Share 菜单里分享。

---

## 时间线

| 时间 | 要点和操作 | 可以念的英文 |
|---|---|---|
| 0:00–0:30 | **问题**。打开首页（开场动画或直接首页）。 | "At NYC permit courts like Fort Greene, you book by writing your name on a paper sheet at the courts. You only find out the courts are full after you travel there. CourtWatch NYC puts that paper sheet online, but only with bookings that are verified." |
| 0:30–1:00 | **场地页**（左窗口）。指出四种状态，强调"没人上报 ≠ 空闲"；往下滚到 **Usually busy**。 | "Each slot is confirmed, seen blank, conflicting, or unknown. Unknown never means free. Below, the usually-busy chart averages past published sheets for this weekday; it was an optional item in my proposal." |
| 1:00–2:00 | **上报**（右窗口）。选场号和时间 → 第 2 位球员填 test2 / `TEST2` → **Get on-site code**（演示用场地位置）→ **Use a synthetic test photo instead** → **Send report**。看右边状态变 CONFIRMED，左边表格**不刷新自动变化**。 | "A player signs the paper sheet, gets a one-time on-site code that is only issued inside the venue area, writes it next to the signature, and sends a photo. A bounded thread pool checks the photo in the background. When it matches, the booking is confirmed, and every open page updates through Server-Sent Events, sent only after the transaction commits." |
| 2:00–2:50 | **并发**。切到终端，指着并发测试结果。 | "The hard part is concurrency. Fifty players report the same court and hour at the same moment. All fifty reports are kept, and exactly one is confirmed. That rule lives in PostgreSQL unique and partial unique indexes, not in check-then-write Java code, so it holds under any race. Doubles claim both hours in one transaction: either both or neither." |
| 2:50–3:40 | **管理员**（无痕窗口）。展示 **Reports waiting for review**（真实照片都到这里）、**Transcribe the whole sheet**、**Warnings to decide**、**Change log**。 | "Real photos are reviewed here; the administrator sees the expected on-site code next to the photo. Bookings from people without the app are transcribed from the sheet. A missed check-in creates a pending warning; only an administrator's decision makes it count, and three confirmed warnings pause reporting for seven days." |
| 3:40–4:30 | **Java 架构**（一张图或口述）。 | "Under the hood: Spring Boot with plain JDBC and explicit transactions; a bounded ThreadPoolExecutor with a blocking queue, which answers 503 Retry-After when it is full; durable background jobs stored in the same transaction as the change and claimed with FOR UPDATE SKIP LOCKED, so work survives a restart; and a thread-safe SSE registry. Eighty automated tests run against a real PostgreSQL." |
| 4:30–5:00 | **限制和下一步**（如实说）。 | "Two honest limits. Handwriting recognition currently works only on synthetic test photos, so real photos go to an administrator. And the demo runs locally over HTTP, not deployed with HTTPS. Next steps are a real recognition engine and a deployment. Thank you." |

---

## 可能被问到的问题

| 问题 | 回答要点（英文） |
|---|---|
| 别人用我的 permit 号激活怎么办？ | "Permit numbers are on the public sheet, so in a real deployment this needs NYC Parks' permit records. For the prototype it is a documented limitation." |
| 改浏览器定位就能在家上报？ | "Location can be faked in any web app. It is one layer: the on-site code, the photo, check-in during the session, and administrator review add up; none of them alone is proof." |
| 照片是从相册选的怎么办？ | "A browser cannot prove a photo is live. That is why the on-site code exists: it is issued only inside the venue area, valid for ten minutes, for one report, and must appear in the photo." |
| 两个人同时确认同一时段？ | "The database decides. A unique index on court slots means exactly one insert succeeds; the other report is kept as a conflict. The 50-thread test proves it." |
| 服务器忙不过来会怎样？ | "The photo pool and its queue are bounded. When both are full, the upload is refused with 503 and Retry-After instead of queuing without limit. There is a test for that too." |
| 为什么不用 JPA？ | "I wanted the transactions and locks to be explicit and visible, so every repository uses plain JDBC through JdbcClient." |
| 服务器重启，后台任务会丢吗？ | "No. Jobs are rows in the database, written in the same transaction as the change. A job left running by a crashed process is picked up again after its lease expires." |

---

## 注意

- 演示数据都是虚构的（test1–test50、合成照片）；Fort Greene 的历史"Usually busy"数据是演示模式自动生成的虚构记录。如果老师问，要说明这一点。
- 不要现场点"Reject as suspected false report"或撤销真实预约，避免演示数据乱掉；要演示的话用 test 账号新建一条。
- 时间不够时，优先保住 1:00–2:50（上报 + 实时更新 + 并发），这是"不是简单增删改查"的核心证据。
