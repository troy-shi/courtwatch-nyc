# 可以问老师的问题（草稿，等你批阅）

第一版整理于 2026-11-29；**2026-12-10 按现在的项目重写**。来源：老师的 `FinalProjectDescription.docx`、你交的 proposal V11，和现在代码的实际情况。
每条写了：为什么要问、现在的情况、可以直接发给老师的英文句子。你删改后再发；哪些不想问就划掉。

---

## 已经解决，不用再问

### 原第 1 条：真实照片怎么核对（以前想接云 OCR）

**已经定了（12-10 你决定）：** 不识别手写，也不用 AI。上报 = 手机定位在场地 150 m 内 + 照片里有**当天、这个场地**签到表上印的二维码（带服务器签名，Java 用 ZXing 直接解码）。两样都对就自动确认；不对就马上退回并写原因；只有照片坏了才转管理员。

纸上签的时间和网站填的不一样怎么办：提交前页面会再确认一次；如果还是对不上，任何在球场的球员都可以发"签到表核对"（同样要定位和当天二维码），管理员对照照片，把时段标成已约，或者撤销填错的预约并给那个人一条警告。

**老师问起时怎么说：**
> Instead of reading handwriting, a report is confirmed when the phone is at the courts and the photo shows that day's signed QR code printed on the sheet, decoded in Java. If the sheet and the app still disagree, any player at the courts can send a sheet check with a photo, and an administrator fixes the app.

### 原第 2 条：不部署 HTTPS 行不行

**已经做了（12-09）：** 部署在 AWS Lightsail，网址 `https://77-113-144-116.sslip.io`，HTTPS 证书来自 Let's Encrypt（Caddy 自动申请和续期），手机能拿到真实定位。
说明一点：`sslip.io` 是免费的"用 IP 当网址"的服务，不是自己买的域名；以后想换成自己的域名也可以，不影响功能。

---

## 还可以问（按重要程度）

## 1. 5 分钟展示的形式

**为什么问：** 决定准备现场演示还是录屏，要不要讲代码。

**现在：** 幻灯片 12 页（最后一页备用），中英讲稿在 `docs/TALK_SCRIPT.md`，重点讲四条作业要求，加一段手机现场演示。

**可以问：**
> For the 5-minute presentation, do you prefer a live demo, slides, or both? Should I focus on the assignment requirements (advanced concepts, concurrency, unavailable reserved slots, libraries), or walk through every feature? May I use a short recorded video as a backup in case the network fails, and can I connect my own laptop to the projector?

---

## 2. 代码怎么交、老师会不会自己运行

**为什么问：** 决定要不要准备打包好的可运行版本，以及 README 要写多细。

**现在：** 本机一条命令就能启动（`./mvnw spring-boot:test-run`，自带 PostgreSQL，不用装数据库，也不用 Docker，需要 JDK 17 或更新版本）；另外有线上网址可以直接打开。

**可以问：**
> How should the code be submitted: a GitHub repository link, or a zip uploaded to Brightspace? Will you run it yourself? It starts with one command (`./mvnw spring-boot:test-run`), needs only JDK 17 or newer, and bundles its own PostgreSQL. There is also a live HTTPS version at https://77-113-144-116.sslip.io.

---

## 3. 和 proposal 不同的地方，是否需要事先说明

**为什么问：** 做的过程中按你的需求改了几处，都是扩展或更贴近真实情况，但和 proposal 写的不完全一样。

| proposal 写的 | 现在 |
|---|---|
| 自动文字识别核对姓名、permit、场号、时间 | 不识别手写：定位 + 当天签到表上印的签名二维码；对不上时球员可以发"签到表核对"，由管理员修正 |
| 不接受相册照片 | 相册照片也可以选，但必须拍到当天、这个场地的二维码，旧照片和别的场地的照片过不了 |
| 一个场地 | 多个场地，管理员可以添加（现在有 Fort Greene Park 和 6 MetroTech Center） |
| 7am–8pm | 开放时间按场地设置，现在两个场地都是 7:00–22:00 |
| 双打 4 人 2 小时 | 双打或多人 4–8 人，可选 1 或 2 小时 |
| 公开页面不显示姓名 | 显示名和头像公开；纸上写的姓名只有登录用户能看；permit 号只有管理员能看 |
| 用测试 permit 号注册 | 用自己的 permit 激活（一个 permit 只能激活一次） |
| HTTPS 部署是计划 | 已部署（见上面） |

**可以问：**
> A few things changed from my proposal: instead of reading handwriting, a report is confirmed by location and a signed QR code printed on each day's sheet; gallery photos are allowed because that code proves the day; there are several venues with their own hours; and doubles can be 4 to 8 players for one or two hours. Should I list these changes in the presentation, or is the README enough?

---

## 4. 账号激活不能证明是本人，作为已知限制说明是否可以

**为什么问：** permit 号和名字都写在球场公开的纸质表上，别人看到后可以抢先用它激活账号。真正解决需要和 NYC Parks 的 permit 系统对接，课程项目做不到。

**可以问：**
> Permit numbers are written on the public paper sheet, so in a real deployment someone could activate another player's permit. A real fix would need NYC Parks' permit records. For the course prototype, is it enough to document this as a known limitation?

---

## 5. 测试要不要单独展示

**为什么问：** 有 90 个自动测试，全部跑在真实 PostgreSQL 上，包括 proposal 写的"50 个并发上报同一时段只有 1 个成功"。想知道老师是否要看测试报告。

**可以问：**
> The project has 90 automated tests that run against a real PostgreSQL database, including the test where 50 simultaneous reports for one court hour leave exactly one booking. Should I show the tests in the presentation, or include a test report with the submission?

---

## 6. "至少 3 个高级概念"怎么算

**为什么问：** 确认老师认可哪些算数。这条把握比较大，不问也可以。proposal 里已经说明"浏览器前端不算 Java GUI"。

**现在用到的：** 网络（HTTP 接口、SSE 实时推送）、多线程（有上限的线程池加排队、定时任务）、JDBC 加显式事务、Spring Security（BCrypt 加 pepper）。

**可以问：**
> For the advanced concepts, I am counting networking (HTTP API and Server-Sent Events), multithreading (a bounded ThreadPoolExecutor and scheduled jobs), JDBC with explicit transactions, and Spring Security. The front end is a browser page, not a Java GUI, as stated in my proposal. Does that match what you expect?

---

## 7. 线上网站要保留多久

**为什么问：** 服务器每月有费用；网站是公开的，测试账号密码现在都是 `1`，谁都能登录。想知道老师会不会在展示后自己去看线上网站。

**可以问：**
> The live version is public with test accounts. Will you look at it after the presentation, and if so, until when should I keep it running?
