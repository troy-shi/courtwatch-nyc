# 5 分钟讲稿（中英对照）· 5-minute talk (English / Chinese)

写于 2026-12-10，配合幻灯片 "CourtWatch NYC"（12 页，最后一页是备用页）。英文是要念的，中文是意思。方括号里是动作。
整体顺序：问题 → 怎么用 → **四条作业要求逐条对上** → 现场演示 → 测试和局限 → 结束。

## 一句话说清项目 · The project in one sentence

- EN: CourtWatch NYC puts the paper sign-up sheet of NYC permit tennis courts online, and only accepts bookings made at the courts.
- 中文：CourtWatch NYC 把纽约公园网球场的纸质签到表搬到网上，而且只接受在球场现场登记的预约。

## 逐页讲稿 · Slide by slide

**1. Cover · 封面**（约 15 秒）
- EN: Hi, I'm Zhangzhuoyue. At NYC permit courts like Fort Greene, you book by writing your name on a paper sheet at the courts. My project puts that sheet online, and only accepts bookings made at the courts.
- 中文：大家好。纽约公园网球场是在场边的纸上写名字占场。我的项目把这张纸搬到网上，只接受在球场现场登记的预约。

**2. The problem · 问题**（约 15 秒）
- EN: Fort Greene has six courts and one paper sheet, and no way to see it from home. So you travel there just to find every court taken.
- 中文：Fort Greene 有 6 片场、一张纸，在家看不到，经常白跑一趟。

**3. How it works · 怎么用**（约 30 秒）
- EN: You sign the paper sheet at the courts. Then you send a photo of the sheet from your phone. The server checks two things: your phone is within 150 meters of the courts, and the photo shows the QR code printed on today's sheet. That code is signed by the server and changes every day, so an old photo doesn't work. If both match, the booking is confirmed and everyone sees it live. After the start time, you check in at the courts.
- 中文：在球场纸上签名，再用手机拍签到表上传。服务器只查两样：定位在 150 米内；照片里有当天签到表上的二维码。这个码由服务器签名、每天不同，旧照片没用。两样都对就确认，所有人实时看到。开场后签到。

**4. Four requirements, all met · 四条要求全部完成**（约 30 秒）
- EN: The assignment has four requirements. One: at least three advanced concepts — I use four. Two: more than CRUD, with concurrency and atomicity. Three: a slot reserved by someone else is unavailable. Four: outside libraries are disclosed in the README. The next slides show each one.
- 中文：作业四条要求：至少 3 个高级概念，我用了 4 个；不只是增删改查，要有并发和原子性；别人约的时段不能再约；外部库在 README 里说明。后面逐条展示。

**5. Requirement 1: four advanced concepts · 四个高级概念**（约 45 秒）
- EN: Networking: an HTTP API plus live updates with Server-Sent Events, so a booking shows up on every open page without refreshing. Multithreading: a bounded thread pool processes photos; when it's full, the server says "try again" instead of crashing, and scheduled jobs send check-in reminders. Transactions: plain JDBC with explicit transactions, so a booking is saved all or nothing. Security: Spring Security, with passwords hashed by BCrypt plus a secret pepper.
- 中文：网络：HTTP 接口加 SSE 实时推送，不用刷新就能看到。多线程：有上限的线程池处理照片，满了让你稍后再试，不会崩；定时任务发提醒。事务：纯 JDBC 显式事务，预约要么全存、要么全撤。安全：Spring Security，密码 BCrypt 加密钥。

**6. Requirement 2: 50 → 1 · 并发和原子性**（约 30 秒）
- EN: Fifty players report the same court and hour at once. All fifty are kept, exactly one is confirmed, none is lost. The rule is a unique key in the database, so it holds under any race. And doubles take both hours in one transaction, or neither.
- 中文：50 人同时抢同一时段：全部保存，只有 1 个确认，一个不丢。规则写在数据库唯一键里。双打两个小时在同一事务里，要么都占到、要么都不占。
- [可选：终端跑 `./mvnw test -Dtest=ConcurrencyIntegrationTest`]

**7. Requirement 3: booked means unavailable · 已约的不能再约**（约 25 秒）
- EN: Three layers. The page greys out booked hours. The server refuses a report for a held hour at once. And if two people press send at the same moment, the database lets only one win.
- 中文：三道关：页面变灰；服务器马上拒绝；两人同一瞬间提交，数据库只让一个成功。

**8. Live demo · 现场演示**（约 90 秒）[切到手机和投影]
- [课前：管理员把测试时钟调到当天 20:50]
- EN: I book court 1 at 21:00 with a photo of today's sheet — confirmed, and the court page updates by itself. Now Fort Greene, with Fort Greene's own sheet — the right sheet, but I'm one kilometer away, so it's refused. A photo of yesterday's sheet — refused, it has no code for today. I move the test clock to 21:02 and check in — checked in.
- 中文：用今天的签到表约 1 号场 21:00，确认成功，投影上的场地表自己变了。换成 1 公里外的 Fort Greene，拍 Fort Greene 自己的表：表是对的，但人不在那里，被拒。拍昨天（12-09）的表，没有今天的码，被退回。时钟调到 21:02，签到成功。
- [结束后点 Back to real time]

**9. Tests · 测试**（约 15 秒）
- EN: Ninety-five automated tests run against a real PostgreSQL, including the fifty-thread race and ten check-ins at once.
- 中文：95 个自动测试连真实数据库，包括 50 线程抢场和同时签到 10 次。

**10. Honest limits · 局限**（约 15 秒）
- EN: A faked phone location could still pass, though it would also need a photo of that day's real sheet. It can't prove a permit belongs to the person. It runs on one server.
- 中文：伪造定位可能通过，但还得有当天真签到表的照片；没法证明 permit 是本人；只有一台服务器。

**11. Thank you · 谢谢**
- EN: Thank you. Happy to take questions.
- 中文：谢谢，欢迎提问。

## 可能被问到 · Likely questions

| 问题 Question | 回答 Answer |
|---|---|
| Why no machine learning to read the handwriting? 为什么不用机器学习读手写？ | EN: It isn't needed. Location plus the day's signed QR code already proves the photo was taken at the courts today, and Java makes every decision. 中文：不需要。定位加当天签名二维码已经能证明照片是今天在球场拍的，所有判断都由 Java 做。 |
| What if someone fakes their location? 伪造定位怎么办？ | EN: A known limit. They would still need a photo of that day's real sheet, and an administrator can revoke a booking. 中文：已知局限。他还得有当天真签到表的照片，管理员也可以撤销预约。 |
| What if someone enters the wrong time? 有人在网站上填错时间怎么办？ | EN: The page asks once more before sending. If the sheet and the app still disagree, any player at the courts can send a photo of today's sheet, and an administrator fixes the app; the wrong booking is revoked and its owner gets a warning. 中文：提交前页面会再确认一次。如果纸上和网站还是对不上，任何在球场的人都可以拍当天签到表发给管理员，管理员修正网站，填错的预约会被撤销，填错的人会收到一条警告。 |
| What if two people book at the same moment? 两人同时约？ | EN: The database unique key lets only one win; the other is kept as a conflict. 中文：数据库唯一键只让一个成功，另一个记为冲突。 |
| Why plain JDBC, not JPA? 为什么用纯 JDBC？ | EN: To control transactions and locks explicitly. 中文：为了自己控制事务和锁。 |
| Which outside libraries? 用了哪些外部库？ | EN: Spring Boot, the PostgreSQL driver, Flyway, and ZXing for QR codes; all listed in the README. 中文：Spring Boot、PostgreSQL 驱动、Flyway、二维码库 ZXing，README 里都列了。 |

## 演示前检查 · Before the demo

1. 带上 12-10 的 6 MetroTech 表（第 1 步）、12-10 的 Fort Greene 表（第 2 步）、12-09 的旧表（第 3 步）。
2. 手机登录 test1 / 1；电脑用管理员 ADMIN1 / 1 登录，打开 6 MetroTech 场地表投影。
3. 管理员把测试时钟调到当天 20:50；演示完点 Back to real time。
4. 手机允许定位，别点 "Use the venue location (demo only)"。
