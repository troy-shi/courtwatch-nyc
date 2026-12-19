# 管理员指南

管理员用电脑操作。用 `ADMIN1` 登录，点顶部的 **Admin**；上面的数字是等你处理的事项数。左边有六个标签：**To do**（待办）、**Bookings**（预约）、**Accounts**（账号）、**Venues**（场地）、**Change log**（操作记录）、**Test clock**（测试时钟）。

## To do 待办

最上面的 **Needs your attention** 写着每类有几件事，点一下跳过去。每件事都显示场号、时间、谁发的和照片；点照片看大图。每个操作都会先弹一个窗口，写清楚涉及哪个球员、会有什么结果，默认选中 **Cancel**。

![To do 和 Needs your attention](/screenshots/a01-todo.jpg)

| 分类 | 意思 | 怎么处理 |
| --- | --- | --- |
| Sheet checks | 球员说纸上和网站不一样 | 对比照片和 **The app shows**，然后按 **It is signed: mark booked**、**Nothing to fix** 或 **Warn** |
| Reports waiting for review | 网站自己没法核对这张照片 | 看照片，然后 **Approve** 或 **Reject** |
| Disputed reports | 两份报告抢同一个小时，或者有球员当天已经有预约 | 看问题说明。**Approve instead** 或 **Reject**；拒绝的原因球员能看到 |
| Warnings and appeals to decide | 漏签到和申诉 | **Confirm warning** 或 **Dismiss**；申诉选 **Uphold**（维持）或 **Overturn**（撤销） |

![签到表核对：网站显示空，照片上已经签了](/screenshots/a02-sheet-check.jpg)

![冲突的报告：有球员当天已经有预约](/screenshots/a04-dispute.jpg)

![拒绝窗口：原因会给球员看](/screenshots/a05-reject.jpg)

**It is signed: mark booked** 要你照着照片抄下打法、球员名字和许可证号。看不清的那一行就空着。

![标记已预约窗口：照着照片抄球员](/screenshots/a03-mark-booked.jpg)

**Warn** 和 **Confirm warning** 可以选谁被警告：相关的人排在前面，也可以输名字、邮箱或许可证号搜索。如果是对不上（Mismatch），还可以把预约挪到照片上那一行；挪到已被占的时间会被拒绝，什么都不改。**Warn a player** 不需要报告，可以直接警告任何人。页面底部的 **Recently handled warnings** 保留最近 5 条决定。

![确认警告窗口：搜索并选择被警告的人](/screenshots/a06-confirm-warning.jpg)

## Bookings 预约

在 **Booking workspace** 里选一次场地和日期，这个标签里的所有操作都用这个选择。

![Bookings：选场地日期、发布和打印、已确认的预约](/screenshots/a07-bookings.jpg)

- **Publish**：开放这个场地这一天的报预约。演示版每天自动发布。
- **Print the paper sheet**：打开签到表，可以打印或存成 PDF。二维码只在这个场地、这一天有效，只有管理员能打开。
- **Confirmed sessions**：当天所有预约。**Revoke session** 撤销一个；**Revoke and warn** 撤销并警告报的人。
- **Transcribe the whole sheet**：把纸上的一行录进网站。选场号、开始时间和结果（单打或双打已预约、空着、或清掉之前标的空着），再按 **Record row**。给不用 App 的人用。

![录入整张表：一次一行](/screenshots/a08-transcribe.jpg)

![打印用的签到表](/screenshots/a09-paper-sheet.jpg)

## Accounts 账号

按名字、邮箱或许可证号搜索，或按状态筛选。点名字打开账号：

- **Profile**：签到表上的名字、许可证号和邮箱。
- **Password**：发一个只能用一次的设密码链接（24 小时内有效），或者设一个密码当面告诉球员。
- **Access**：**Disable account** 停用后不能登录，可以再启用；**Delete account** 删除不能撤回，过去的记录保留，但去掉个人信息。

**Add account** 添加新球员。

![账号列表：搜索测试球员](/screenshots/a10-accounts.jpg)

![打开一个账号的 Profile 标签](/screenshots/a11-account-edit.jpg)

## Venues 场地

每个场地显示场数、开放时间，以及球员要在多少米以内。**Edit** 可以改这些，还有地址和封面图；新的场数或开放时间只影响以后发布的签到表。**Hide from players** 让球员看不到这个场地，历史记录保留。

**Add a court** 用完整的邮寄地址添加场地，可以拿自己办公室来测试。网站在 OpenStreetMap 上查这个地址，添加 6 个场、07:00 到 22:00、150 米范围，并发布当天的签到表。

![场地](/screenshots/a12-venues.jpg)

## Change log 操作记录

每个决定和改动都在这里，最新的在最上面，写着纽约时间、谁做的，按 **View details** 看细节。可以搜索，也可以按类别或日期筛选。

![操作记录](/screenshots/a13-change-log.jpg)

## Test clock 测试时钟

演示版的服务器时间可以调，方便测试，比如直接跳到预约开始或结束。选一个日期和时间（或按 **+1 hour**、**+1 day**），再按 **Review time change** 确认。改动对所有球员有效；时间过了预约结束，网站会检查谁没签到。**Back to real time** 回到真实时间，但已有的预约和警告不会撤回。

![测试时钟](/screenshots/a14-test-clock.jpg)
