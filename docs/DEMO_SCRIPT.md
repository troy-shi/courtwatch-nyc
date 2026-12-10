# 期末展示提纲和脚本（12-10 原型展示）

更新于 2026-12-09，替换 11-29 的旧稿（旧稿里的 localhost、78 个测试和"识别只认合成照片、没有 HTTPS"都已过时）。

## 老师的要求（12-02 公告，12-08 确认为最终版）

- 时长 5–8 分钟。**先用几页幻灯片讲清三件事：项目是什么、用了哪些技术、架构框图**，再演示。
- 12-10 这一组演示**原型**就够，不要求做完。
- 项目说明里老师看重：至少 3 个"高级概念"；**不能只是三层增删改查**，要处理多用户并发和事务原子性。
- 没有公布展示的评分细则。按上面几条讲到位，就是最稳的做法。

目标：讲 **7 分钟**，留 1 分钟余量。幻灯片约 3 分钟，演示约 2.5 分钟，收尾约 1.5 分钟。

---

## 结构总览

| # | 时间 | 幻灯片（现有 id） | 要证明什么 |
|---|---|---|---|
| 1 | 0:00–0:20 | 封面 `cover` | 我是谁、做的是什么 |
| 2 | 0:20–0:50 | 问题 `problem` | 解决的是真实问题 |
| 3 | 0:50–1:30 | 怎么用 `how` | 项目是什么（老师要求①） |
| 4 | 1:30–2:30 | 技术和架构框图 `architecture` | 用了哪些技术、架构（老师要求②③） |
| 5 | 2:30–3:10 | 并发 `concurrency` | 不是简单增删改查（老师最看重） |
| 6 | 3:10–5:40 | **原型演示**（从 `states` 切过去） | 真能跑 |
| 7 | 5:40–6:15 | 测试 `quality` | 不是靠运气演示成功 |
| 8 | 6:15–6:50 | 限制和下一步 `limits` | 说实话 |
| 9 | 6:50–7:00 | 谢谢 `thanks` | 收尾、接问题 |

`fairness`（防作弊规则表）放到最后当备用页，被问到"怎么防作弊"时再翻出来。

---

## 逐页要点和可以念的英文

### 1. 封面（0:00–0:20）
- 名字、课程、线上网址 <https://77-113-144-116.sslip.io>。
- "Hi, I'm [name]. My project is CourtWatch NYC: the paper sign-up sheet at NYC permit tennis courts, put online with only verified bookings."

### 2. 问题（0:20–0:50）
- Fort Greene 有 6 片场，靠现场一张纸质表占场，在家看不到；白跑一趟才知道满了。
- "At Fort Greene Park, you book a court by writing your name on a paper sheet at the courts. There's no way to see that sheet from home, so you only find out it's full after you travel there. That happened to me several times."

### 3. 怎么用（0:50–1:30）
- 四步：激活 permit → 现场在纸上签字 → 领现场码、写在签名旁、拍照上报 → 开场后现场签到。
- 强调：**纸质表保留，网站只负责核对**。
- "The paper sheet stays; the site checks it. You activate your own permit once. At the courts you sign the sheet as always, get a three-character on-site code that is only issued inside the venue area, write it next to your name, and send a photo. After the start time you check in from the courts."

### 4. 技术和架构框图（1:30–2:30）——老师点名要的
框图从左到右：

```
手机/浏览器 ──HTTPS──> Caddy ──> Spring Boot 服务器 ──JDBC──> PostgreSQL
 (HTML/CSS/JS,          (AWS       ├ HTTP API + SSE 实时推送
  摄像头、定位)          Lightsail) ├ 有界线程池处理照片（满了回 503）
                                   ├ 持久任务队列（FOR UPDATE SKIP LOCKED）
                                   ├ 定时任务（签到检查、提醒邮件）
                                   └ Spring Security（BCrypt + pepper）
                                        └──> Claude Haiku 5.5（读手写签到表）
```

技术清单：Java 17、Spring Boot 4、纯 JDBC + 显式事务（不用 JPA）、PostgreSQL、Flyway（16 个迁移）、Spring Security、Server-Sent Events、Anthropic Java SDK、Caddy + AWS Lightsail（HTTPS）。

- "Here's the architecture. The browser talks over HTTPS to a Spring Boot server on AWS. Inside it: an HTTP API, live updates over Server-Sent Events, a bounded thread pool that processes photos, a durable job queue in the database, and scheduled jobs for check-ins and reminders. Data lives in PostgreSQL through plain JDBC with explicit transactions. Handwritten sheet photos are read by Claude Haiku through its Java SDK."
- 高级概念点名：**并发与事务、多线程、网络与实时推送、安全**（四个，比要求的三个多）。

### 5. 并发（2:30–3:10）
- 50 个人同一时刻上报同一场同一小时：50 条全部保存，**恰好 1 条确认**，其余标为冲突。
- 规则写在 PostgreSQL 唯一索引里，不靠"先查再写"的 Java 代码；双打两个小时在一个事务里，要么都成功要么都回滚。
- "The hard part is concurrency. Fifty players report the same court and hour at the same moment. All fifty reports are kept, and exactly one is confirmed. That rule lives in PostgreSQL unique indexes, not in check-then-write Java code, so it holds under any race. Doubles claim both hours in one transaction: both or neither."

### 6. 原型演示（3:10–5:40）
翻到 `states` 页说一句 "Unknown never means free"，然后切到浏览器：

| 时间 | 操作 | 说什么 |
|---|---|---|
| 3:10–3:40 | 左窗口：Fort Greene 场地页（不登录）。指四种状态，滚到 Usually busy | "Each slot is confirmed, seen blank, conflicting, or unknown. Unknown never means free." |
| 3:40–4:50 | 右窗口：test1 登录 → Report → 选场号和 8p → 第 2 位球员 test2 → Get on-site code → 拍照（或用合成测试照片）→ Send | "I get a one-time code, write it next to my name, and send a photo. A worker thread reads it in the background…" 进度卡走完、状态变 CONFIRMED，**左窗口不刷新自动变化**："…and every open page updates live, sent only after the transaction commits." |
| 4:50–5:40 | 管理员窗口：Reports waiting for review、Transcribe the whole sheet、Warnings to decide | "If the photo doesn't match, it comes here. The admin sees the expected on-site code next to the photo. People without the app are transcribed from the paper sheet, and a missed check-in becomes a pending warning that only an admin can confirm." |

时间紧时只保住 3:40–4:50（上报 + 实时更新），这是最关键的一段。

### 7. 测试（5:40–6:15）
- **91 个**自动测试，全部跑在真实 PostgreSQL 上；其中有 50 个线程抢同一场的测试。
- "Ninety-one automated tests run against a real PostgreSQL: the fifty-thread race, rollback of half-done doubles, restart recovery of background jobs, and a full photo queue answering 503."

### 8. 限制和下一步（6:15–6:50）
- 现在：识别还没有用一批真实手写照片系统地评估过准确率；permit 是不是本人，原型没法验证；单台服务器，SSE 连接存在内存里。
- 下一步：用真实照片做评测集、接 NYC Parks 的 permit 记录、多实例时用 Redis 推送、加更多球场。
- "Honest limits: recognition works on real photos, but I haven't measured its accuracy on a large set of real handwriting yet. The prototype can't verify that a permit belongs to the person activating it. And it's one server, with live connections kept in memory. Next: an evaluation set of real photos, NYC Parks permit records, and more courts."

### 9. 谢谢（6:50–7:00）
- "Thank you. Happy to take questions."

---

## 幻灯片改动（12-10 已全部完成，链接 <https://claude.ai/artifact/B4VGhoEWk6myPYUyNGy9Dm>）

1. **顺序**：改成 cover → problem → how → architecture → concurrency → states → quality → limits → thanks，`fairness` 移到最后当备用。老师要求"先幻灯片、后演示"。
2. **cover**：`[Your name]` 换成名字；"Live demo at localhost:8080" 换成线上网址。
3. **architecture**：现在只是三栏文字，要改成**带箭头的框图**，补上 Caddy/AWS（HTTPS）和 Claude Haiku 识别，并加一行技术清单。
4. **quality**：78 → 91 个测试，12 → 16 个迁移。
5. **limits**：整页按第 8 节重写。

---

## 展示前准备

1. **定位问题，先决定**：教室在 Fort Greene 范围外，手机真实定位领不到现场码。两个办法：
   - 用 "Use the venue location (demo only)"（只在浏览器还没授权定位时出现，提前在无痕窗口里确认能看到）；
   - 或者提前建一个教室测试场地（6 MetroTech Center，半径 300 m）。
2. 开三个窗口：左边场地页（不登录）、右边 test1 的 Report 页、无痕窗口登录管理员。
3. 提前上传一张照片热身，确认线上识别正常。
4. 备好终端里的并发测试结果（`./mvnw test -Dtest=ConcurrencyIntegrationTest`，含启动约 1 分钟，一定要提前跑）。
5. 每一步截图放进备用页；断网就讲截图。
6. 你排在后面，大约晚上 8 点讲，所以上报用 8p 那一格。

---

## 可能被问到的问题

| 问题 | 回答要点 |
|---|---|
| 别人拿我的 permit 号激活怎么办？ | "Permit numbers are on the public sheet, so a real deployment needs NYC Parks' records. For the prototype it's a documented limit." |
| 改浏览器定位就能在家上报？ | "Location can be faked in any web app. It's one layer: the on-site code, the photo, check-in during the session, and admin review add up." |
| 照片是从相册选的？ | "A browser can't prove a photo is live. That's why the on-site code exists: issued only inside the venue area, valid ten minutes, for one report, and it must appear in the photo." |
| 两个人同时确认同一时段？ | "The database decides. A unique index means exactly one insert succeeds; the other report is kept as a conflict. The 50-thread test proves it." |
| 服务器忙不过来？ | "The photo pool and its queue are bounded. When both are full, the upload gets 503 with Retry-After instead of queuing forever." |
| 为什么不用 JPA？ | "I wanted transactions and locks to be explicit and visible, so every repository uses plain JDBC." |
| 服务器重启，任务会丢吗？ | "No. Jobs are rows written in the same transaction as the change; a job left by a crashed process is picked up again after its lease expires." |
| 识别用 AI，靠得住吗？ | "The model only transcribes. Java decides: permit, code, court and time must match exactly, names by similarity. Anything else goes to an admin." |

## 注意

- 演示数据都是虚构的（test1–test50、合成照片）；Usually busy 的历史数据是演示模式自动生成的，被问到要说明。
- 不要现场点 "Reject as suspected false report" 或撤销别人的预约，避免数据乱掉。
