# CourtWatch NYC 使用文档

[English](USER_GUIDE.md)

纽约的公共网球场靠现场的一张**纸质签到表**来排场地。CourtWatch 把这张表搬到网上：球员拍照上报自己签的那一行，大家不用走过去，就能看到哪些场地有人。

用的人分两种：

| | 球员 Player | 管理员 Administrator |
|---|---|---|
| 做什么 | 找场地、上报预约、签到、报告错误 | 打印纸质表、处理上报、发警告、管账号和场地 |
| 有哪些页面 | Courts、Report、Check in、Warnings、My account | Courts、Admin |

不登录也能看场地表。每页最下面可以切换语言（English / 中文）。下面用的是英文界面的名字。

## 登录

打开线上网站 <https://77-113-144-116.sslip.io>，或者自己启动后打开 <http://localhost:8080>（启动方法见 [README](../README.md#run-the-demo-no-database-install-needed)），点 **Sign in**，用许可证号或邮箱登录。

| 角色 | 许可证号 | 密码 |
|---|---|---|
| 管理员 | `ADMIN1` | `1` |
| 球员 | `TEST1` 到 `TEST50` | `1` |

没有注册页，球员账号由管理员添加。想同时用两个角色，就用另一个浏览器或无痕窗口登录管理员。

## 五分钟试一遍

不用真的到球场。演示模式有两个按钮可以代替：**Use a synthetic test photo instead**（用测试照片）和 **Use the venue location (demo only)**（用场地的位置）。

只能约当天的（纽约时间），最后一场 21:00 开始。如果已经过了，先到 **Admin → Test clock** 把时间调到早上。

1. **预约**：用 `TEST1` 打开 **Report**，点 370 Jay Street，在表格上点 Court 6 一个还没到的时间。另一位球员填 `test2`，许可证 `TEST2`。点 **Use a synthetic test photo instead**，再点 **Send report**，确认，位置选场地的位置。几秒后预约就确认了。
2. **看它自动出现**：发送前在另一个窗口打开 370 Jay Street 的页面，那一格会自己变绿。
3. **报告错误**：用 `TEST3` 打开 **Report**，选 **The sheet doesn't match the app**，选同一个场地和时间，用同样的方法发送。
4. **处理**：用管理员打开 **Admin → To do**，点 **Warn**，选 test1，理由选 *Mismatch*，把预约改到 Court 1，发送。
5. **看结果**：用 `TEST1` 打开 **Check in**，会弹出提示告诉他去几号场。**Warnings** 页能看到警告，可以申诉一次。

## 球员

### Courts 场地

球员登录后，首页顶部的 **我的今日安排 / My day** 集中显示今天的场次、上报状态、签到开放时间，以及需要查看的警告或预约变更；每 30 秒自动更新。

场地列表。每个场地下面有一排细条，一个小时一条：绿色是有人约了，荧光绿是管理员看到空着，现在这个小时有一圈边框；点一条就打开场地表的那个小时。可以按名字或地址搜索，也可以点 **Use my location** 按距离排序（位置只在浏览器里用）。

![场地列表](screenshots/guide/player-courts.jpg)

点进一个场地，就能看到 **Court sheet** 场地表：左边是时间，上面是场号，有变化会自动更新。

![当天的场地表](screenshots/guide/player-court-sheet.png)

| 格子 | 意思 |
|---|---|
| 绿色，Singles / Doubles | 已经有人约了，点开能看到是谁 |
| Available | 管理员看到纸上这一行是空的 |
| Checking photo | 有人刚上报，正在核对 |
| 空着 | 没人上报，但纸上可能已经有人签了。已经过去的时段颜色变淡，现在这个小时会标亮 |

### Report 上报

页面顶部的选择摘要会随滚动保持可见，显示场地、场号、起止时间及打法。修改场地会清空原时段；点 **修改选择 / Change selection** 返回场地选择区。

先在纸质表上签名，再来这里上报同一行。

![上报页](screenshots/guide/player-report.png)

1. 保持选中 **My booking**，先点你所在场地的按钮，再在当天的签到表上点你签的那一格，选中的格子会被框起来，表格下面写着场号和时间。已经有人约的、已经过去的时段点不了。在场地页的 **Court sheet** 上点一个空格子，会直接打开这一页，并且已经选好那一格。
2. 选单打（2 人，1 小时）或双打（4 到 8 人，1 或 2 小时），填其他球员。
3. 上传当天签到表的照片，要拍到底部完整的二维码。
4. 发送，并允许读取位置。人要在场地 150 米以内。

二维码能证明照片拍的是今天、这个场地的表，所以预约会马上确认。没通过的话，页面会写原因。每人每个场地一天只能约一场。

页面下面的 **My reports** 是你发过的上报。开场前可以点 **Cancel booking** 取消，写一句理由，不会记警告。

**纸上和网站不一样？** 选 **The sheet doesn't match the app**，选场号和时间，上传签到表照片，想说明就写一句。管理员会处理。

![报告错误](screenshots/guide/player-sheet-check.png)

### Check in 签到

开场后，在球场点 **Check in here**，结束前都可以签。没签到会产生一条警告，由管理员来看。只有开场前就确认、并且每位球员都有账号的场次才需要签到。

如果管理员发现你的预约和纸质表不一样，这一页会自动弹出提示，告诉你该去哪里。

<img src="screenshots/guide/player-check-in.png" alt="签到页的提示" width="300">

### Warnings 警告

| 怎么来的 | 算不算数 |
|---|---|
| 没有签到 | 管理员确认后才算，你可以先解释 |
| 管理员直接发的 | 马上算 |

每条算数的警告可以申诉**一次**。满 3 条会暂停上报 7 天。

<img src="screenshots/guide/player-warnings.png" alt="警告页" width="300">

### My account 我的账户

点右上角自己的名字，先看到个人主页：头像、显示名和简介，就是别人看到的样子。

- **Edit profile** 改这三样。选了新头像马上能看到；点 **Save** 保存，点 **Cancel** 不保存。
- **Settings** 放只有自己能看的东西：点 **Change email** 或 **Change password** 各自打开一页（改邮箱时新邮箱会收到 6 位验证码），最下面是 **Sign out** 退出登录。点 **← Back** 回到上一页。

签到表上的姓名由管理员在 Admin → Accounts 里填。

忘记密码，点登录页的链接，会收到一封设置新密码的邮件。只有球员可以这样做；管理员不能用邮件重置，要登录后在 My account → Settings 里改。

## 管理员

所有工具都在 **Admin** 页，分成六个标签。**Admin** 旁边的数字是等你处理的数量。

### To do 待办

![待办](screenshots/guide/admin-todo.png)

签到表核对、待审核上报、有争议的上报，只在有事要处理时才出现；没事的时候这一页写 **All clear.**，下面只有警告那一栏。

| 栏目 | 怎么处理 |
|---|---|
| Sheet checks | 球员说纸上和网站不一样。对照照片和 "The app shows"，点 **Nothing to fix**（不用改）或 **Warn**（警告）。如果网站显示空着、纸上却有人签，点 **It is signed: mark booked** |
| Reports waiting for review | 照片没法处理的上报，批准或驳回 |
| Disputed reports | 两个人抢同一个时段，只有一个成功。不用处理，点 **Reject** 清掉就行 |
| Warnings and appeals to decide | 确认或撤销"没签到"的警告，决定申诉。**Warn a player** 可以单独警告任何球员 |

点 **Warn** 会打开单独的窗口：

![警告窗口](screenshots/guide/admin-warn.png)

1. 选球员。有关的人会先列出来，也可以输入名字、邮箱或许可证号搜索。
2. 选理由：**Mismatch**（预约和纸上不一样）或 **Wrong report**（上报的内容不是真的）。
3. 选 Mismatch 时，可以把预约改到照片上看到的那一行。网站不会识别手写，看不清就不要改。要改去的时段有人了就改不了，这时什么都不变，也不会发警告。
4. 想写备注就写一句，然后发送。

### Bookings 预约

先在顶部的 **预约工作区 / Booking workspace** 选择场地和日期。发布、打印、场次列表与人工录入共用这组选择；切换后场次列表自动刷新。

![预约](screenshots/guide/admin-bookings.png)

| 栏目 | 做什么用 |
|---|---|
| Publish a day's sheet | 开放某个场地某一天的上报。不发布，球员就不能上报。演示版会自动发布当天的 |
| Print the paper sheet | 打印贴在球场的签到表，见下面 |
| Confirmed sessions | 某一天所有的预约。**Revoke session** 撤销；**Revoke and warn the reporter** 撤销并警告 |
| Transcribe the whole sheet | 录入不用网站的人在纸上签的行，或标记某一行是空的 |

### 纸质签到表

在场地页或 Bookings 点 **Print the paper sheet**，直接打印，或在打印窗口选"存储为 PDF"。底部的二维码每个场地、每一天都不同。只有管理员能打开，这样球员就不能在家自己打印一张。

![可打印的纸质表](screenshots/guide/admin-print-sheet.png)

### Accounts 账号

新版管理台使用与全站一致的 Night Court 配色与侧边导航。账号可按状态筛选，详情分为“基本资料 / 密码 / 访问权限”，关闭前会检查未保存修改。场地编辑分为“基本资料 / 开放规则 / 位置”。操作日志支持搜索、类别、纽约日期筛选及翻页。测试时钟支持变更预览、+1 小时 / +1 天快捷调整，启用后显示测试时间横幅，并在应用后刷新预约日期与相关列表。恢复真实时间不会撤销已产生的预约或警告。


![账号](screenshots/guide/admin-accounts.png)

可以搜索，点名字打开账号：改资料、设新密码、发设置密码的链接、停用或删除。**Add account** 添加球员。删除用过的账号时，记录会保留，但个人信息会抹掉。

### Venues 场地

![场地](screenshots/guide/admin-venues.png)

**Add a court（添加场地）**：想在自己的地方（比如办公室）测试网站，点 **Add a court**，像填快递地址一样，填一个完整的邮寄地址：带门牌号的街道、城市、州、5 位邮编。场地名称和封面图片都可以不填，不填名称就用街道地址。点 **Find and add court**，网站会在 OpenStreetMap 上查这个地址，建好一个 6 片场、07:00–22:00、范围 150 米的场地，并发布今天的签到表。然后点 **Print the paper sheet** 打印签到表，用球员账号上报；在演示网站上，选 **Use the venue location (demo only)** 就能在任何地方上报。地图上只查到街道这一级、或者邮编对不上的地址，会被拒绝。

要修改某个场地，点它的 **Edit**，会打开完整表单：名字、地址、位置、要离多近、几片场、开放时间、封面图。**Hide from players** 让场地不再出现在列表里，历史记录还在。

### Change log 和 Test clock

**Change log** 记录所有决定和改动，最新的在最上面。**Test clock**（只有演示版有）可以调服务器的时间，用来试签到或没签到的情况；点 **Back to real time** 恢复。

## 常见问题

**邮件在哪里？** 演示球员的邮箱是编的，所以不会真的发给他们。自己运行时，每封邮件（包括验证码和链接）都写在运行服务器的窗口里。怎么发真的邮件，见 [README](../README.md#accounts)。

**为什么我的上报没通过？** 照片里没有能读的二维码，或者拍的是别的日期、别的场地的表，或者人不在球场。原因写在 **My reports** 里。

**怎么清空重来？** 停掉服务器，删掉 `.courtwatch-demo` 文件夹。再启动时只会有 51 个账号。
