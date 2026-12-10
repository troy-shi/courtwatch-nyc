# 代码讲解路线 · Code tour (VS Code)

展示时按这个顺序打开文件。VS Code 里：**Cmd+P** 输入文件名回车，**Ctrl+G** 输入行号回车；在方法名上 **Cmd+点击** 跳到下一个文件，**Ctrl+-** 跳回上一步。
In VS Code: **Cmd+P** + file name, **Ctrl+G** + line number; **Cmd+click** a method name to follow it into the next file, **Ctrl+-** to go back.

行号对应提交 `83e4f20` 之后的代码；改过代码要重新核对。

---

## 一条上报从手机到所有人的屏幕 · One report, from the phone to every screen

这一条路线把四个"高级概念"串起来了：联网 → 多线程 → 事务和并发 → 实时推送。
This one path connects all four advanced concepts.

| # | 文件:行 · File:line | 发生了什么 · What happens | 概念 · Concept |
|---|---|---|---|
| 1 | `report/ReportController.java:58` | 手机把照片和定位用 HTTPS POST 过来。<br>The phone POSTs the photo and location over HTTPS. | 联网 Networking |
| 2 | `report/ReportService.java:94` | 先查这一格有没有人约了，约了就马上拒绝（第 2 道关）。<br>Refuse at once if the hour is already booked (layer 2). | 不能重复约 |
| 3 | `report/ReportService.java:128` | 线程池满了就回"请稍后再试"，不硬撑。<br>If the photo pool is full, answer "retry later" instead of falling over. | 多线程 Multithreading |
| 4 | `report/ReportService.java:134` | 一个事务里：存上报、存照片记录、排后台任务、写日志，要么全成，要么全不成。<br>One transaction: report, photo record, background job, audit row — all or nothing. | 事务 Transactions |
| 5 | `job/EvidenceExecutor.java:36` | 有界线程池：固定几个工人 + 有限长的队列。<br>A bounded pool: fixed workers and a fixed-size queue. | 多线程 |
| 6 | `job/JobRepository.java:54` | 后台任务用 `FOR UPDATE SKIP LOCKED` 领取：几个线程同时领，也不会领到同一个。<br>Jobs are claimed with `FOR UPDATE SKIP LOCKED`, so two threads never take the same one. | 并发 Concurrency |
| 7 | `report/ReportProcessingHandler.java:105` | 后台线程从照片里读出当天签到表的二维码（ZXing）。<br>A worker thread reads the day's QR code from the photo (ZXing). | 多线程 |
| 8 | `confirmation/ConfirmationService.java:77` | 确认这条上报；第 81 行：数据库说"这格已经有人了"，就记成冲突。<br>Confirm the report; line 81: if the database says the slot is taken, record a conflict. | 并发 |
| 9 | `confirmation/ConfirmationService.java:105` | 双打占两个小时，两行在同一个事务里写；第二个小时冲突，第一个也一起撤销。<br>Doubles write both hours in one transaction; a clash on the second undoes the first. | 原子性 Atomicity |
| 10 | `confirmation/ConfirmationRepository.java:39` | 往 `confirmed_slots` 插一行。<br>Insert one row into `confirmed_slots`. | |
| 11 | `resources/db/migration/V1__initial_schema.sql:82` | `UNIQUE (schedule_id, court_number, slot_time)`：50 个人同时抢，数据库只让 1 个插进去（第 3 道关）。<br>The unique key lets exactly one of fifty win (layer 3). | 并发 |
| 12 | `sse/ScheduleEvents.java:22` | **事务提交之后**才通知，所以别人不会看到最后又撤销的预约。<br>Notify only **after commit**, so nobody sees a booking that was rolled back. | 联网 |
| 13 | `sse/SseRegistry.java:64` | 用一个单独的线程，把事件推给所有打开着这一天的页面（Server-Sent Events）。<br>A separate thread pushes the event to every open page for that day (SSE). | 联网 + 多线程 |
| 14 | `resources/static/js/grid.js:113` | 浏览器 `new EventSource(...)` 收到推送，场地表自己刷新。<br>The browser's `EventSource` receives it and the grid redraws itself. | 联网 |

## 要求 3：被约的时段不能再约 · A booked slot is unavailable

三道关，从外到里：
1. 页面：`resources/static/report.html:146`（第 153 行把已约的时间标成 "(booked)"，不能选）。
2. 服务器：`schedule/ScheduleService.java:71`（`requireFree`，第 74 行的提示 "is already booked"）。
3. 数据库：`V1__initial_schema.sql:82` 的唯一键。

## 安全 · Security

- `config/SecurityConfig.java:48`：登录、哪些接口要管理员（`/api/admin/**`）、CSRF（第 51 行）。
- `account/PepperedPasswordEncoder.java:22`：BCrypt（强度 12）+ 服务器上的密钥 pepper。

## 证明 50 → 1 的测试 · The test behind "50 → 1"

- `src/test/java/nyu/cs6103/courtwatch/ConcurrencyIntegrationTest.java:49`：50 个线程同时确认同一格，断言恰好 1 个成功、49 个冲突。
- 现场跑（约 1 分钟）：

```bash
./mvnw test -Dtest=ConcurrencyIntegrationTest
```

## 展示时建议只切两次到 VS Code · Suggested: switch to VS Code twice

1. 讲**并发**时：打开 `ConfirmationService.java:77` → Cmd+点击 `insertSlot` 跳到 `ConfirmationRepository.java:39` → 打开 `V1__initial_schema.sql:82` 指着 `UNIQUE`。
2. 讲**联网/实时推送**时：打开 `ScheduleEvents.java:22`（提交后才推）→ `SseRegistry.java:64`（推给所有页面）。

其他文件留在幻灯片上，老师问到再打开。
