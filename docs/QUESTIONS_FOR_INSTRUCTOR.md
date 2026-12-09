# 可以问老师的问题（草稿，等你批阅）

整理于 2026-11-29。来源：老师的 `FinalProjectDescription.docx`、你交的 proposal V11，和现在代码的实际情况。
每条写了：为什么要问、现在的情况、可以直接发给老师的英文句子。你删改后再发；哪些不想问就划掉。

按重要程度排序。

---

## 1. 真实照片由管理员核对，下一步接云 OCR，是否可以

**为什么问：** proposal 写的是"自动文字识别核对姓名、permit、场号、时间"。现在只有演示用的识别（读合成照片里写好的文字），真实照片一律转管理员人工审核。这是和 proposal 差距最大的一项，老师对照 proposal 时最可能注意到。

**现在：** 自动确认的整条流程（排队、多线程处理、比对、置信度低转人工）都在，测试覆盖了；只是"从真实手写照片读出文字"这一步没有接入。proposal 的日程写的就是"a text recognition prototype"，限制里也写了"handwriting recognition may be inaccurate"。

**你的决定（11-29）：** 保持现在的逻辑；下一步在现有的 `OcrEngine` 接口后面接一个云 OCR，默认关闭，只发自己做的虚构签到表照片。先问老师允不允许。

**可以问：**
> My proposal planned a text recognition prototype, with low-confidence matches going to an administrator. The full pipeline is implemented and tested: a bounded worker pool, matching against the account and the selected slot, a confidence threshold, and the fallback to administrator review. Today the recognizer reads only synthetic test photos; real handwritten photos get zero confidence and go to the administrator. My next step is to plug a cloud OCR service in behind the same recognition interface, switched off by default and sent only fictional test sheets that I create. Is the current version acceptable, and may I use a cloud OCR service for that step if I disclose it in the README?

---

## 2. 不部署 HTTPS、只在本机演示是否可以

**为什么问：** proposal 写了"authenticated HTTPS uploads"和 HTTPS 部署的计划。现在只在本机用 HTTP 跑。手机上要拿到真实位置必须是 HTTPS，所以现场用手机演示时只能用"演示用场地位置"按钮。

**可以问：**
> The app runs locally over HTTP for the demo. My proposal mentioned HTTPS. Is a local demo sufficient, or do you expect a deployed HTTPS version? Without HTTPS, phones cannot share their real location, so for the phone demo I use a clearly labeled demo location.

---

## 3. 代码怎么交、老师会不会自己运行

**为什么问：** 决定要不要准备打包好的可运行版本，以及 README 要写多细。

**现在：** `./mvnw spring-boot:test-run` 一条命令就能启动（自带 PostgreSQL，不用装数据库，也不用 Docker），需要 JDK 17 或更新版本。Windows、Intel Mac、Apple 芯片 Mac、Linux 的数据库程序都已包含。

**可以问：**
> How should the code be submitted: a GitHub repository link, or a zip uploaded to Brightspace? Will you run it yourself? It starts with one command (`./mvnw spring-boot:test-run`), needs only JDK 17 or newer, and bundles its own PostgreSQL, so no database install or Docker is required.

---

## 4. 和 proposal 不同的地方，是否需要事先说明

**为什么问：** 做的过程中按你的需求改了几处，都是扩展或更贴近真实情况，但和 proposal 写的不完全一样。

| proposal 写的 | 现在 |
|---|---|
| 一个场地 | 支持多个场地，管理员可以添加（演示只有 Fort Greene） |
| 7am–8pm | 场地开放时间可设置，Fort Greene 设为 7:00–24:00 |
| 双打 4 人 2 小时 | 双打或多人 4–8 人，可选 1 或 2 小时 |
| 公开页面不显示姓名 | 显示名和头像公开；纸上写的姓名只有登录用户能看；permit 号只有管理员能看 |
| 用测试 permit 号注册 | 用自己的 permit 激活（一个 permit 只能激活一次） |
| 不接受相册照片 | 浏览器无法证明照片不是相册里的；改为上报时必须带"现场码"（只能在场地范围内领，10 分钟、一次有效），写在签名旁边一起拍 |

**可以问：**
> A few details changed from my proposal while building it: multiple venues instead of one, configurable opening hours, doubles or group play for 4–8 players for one or two hours, public display names, and a one-time on-site code instead of relying on the camera to reject gallery photos. Should I list these changes in the presentation or the README?

---

## 5. "至少 3 个高级概念"怎么算

**为什么问：** 确认老师认可哪些算数，展示时就重点讲哪些。proposal 里已经说明"浏览器前端不算 Java GUI"。

**现在用到的：** 网络（HTTP 接口、SSE 实时推送）、多线程（有界线程池加阻塞队列、定时任务）、JDBC 加显式事务、Spring 框架、Spring Security（BCrypt 加 pepper）。

**可以问：**
> For the advanced concepts, I am counting networking (HTTP API and Server-Sent Events), multithreading (a bounded ThreadPoolExecutor and scheduled jobs), and JDBC with explicit transactions, plus Spring and Spring Security. The front end is a browser page, not a Java GUI, as stated in my proposal. Does that match what you expect?

---

## 6. 5 分钟展示的形式

**为什么问：** 决定准备现场演示还是录屏，以及要不要带手机。

**可以问：**
> For the 5-minute presentation, do you prefer a live demo, slides, or both? May I use a short pre-recorded video as a backup in case the live demo has network problems? Can I connect my own laptop to the projector?

---

## 7. 账号激活不能证明是本人，作为已知限制说明是否可以

**为什么问：** permit 号和名字都写在球场公开的纸质表上，别人看到后可以抢先用它激活账号。真正解决需要和 NYC Parks 的 permit 系统对接，课程项目做不到。

**可以问：**
> Permit numbers are written on the public paper sheet, so in a real deployment someone could activate another player's permit. A real fix would need NYC Parks' permit records. For the course prototype, is it enough to document this as a known limitation, or would you like to see a mitigation such as administrator approval of new activations?

---

## 8. 测试要不要单独展示

**为什么问：** 有 80 个自动测试，全部跑在真实 PostgreSQL 上，其中包括 proposal 写的"50 个并发上报同一时段"。想知道老师是否要看测试报告。

**可以问：**
> The project has 80 automated tests that run against a real PostgreSQL database, including the 50-concurrent-reports test from my proposal. Should I show the tests in the presentation, or include a test report with the submission?
