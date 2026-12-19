# 球员指南

球员用手机上网站。顶部有四个页面：**Courts**（场地）、**Report**（报预约）、**Check in**（签到）、**Warnings**（警告）；最右边的圆形首字母打开 **My account**（我的账号）。不登录也能看场地。

## 登录

按 **Sign in**，输入许可证号（比如 `TEST1`）或邮箱，密码 `1`。没有注册页，账号由管理员添加。忘了密码就按登录页的 **Forgot your password?**，邮箱会收到一个设新密码的链接。

## 找场地、看签到表

首页最上面是 **My day**：今天的预约、报告结果、签到时间和警告。下面列出所有场地，每个场地有一条“今天”的小条，每小时一格。可以按名字或地址搜索，或按 **Use my location** 按距离排序。

![首页：My day 和场地搜索](/screenshots/p02-home.jpg)

点一个场地，打开它的 **Court sheet**（签到表）：时间竖着排，场号横着排，会自己更新。

| 格子 | 意思 |
| --- | --- |
| 绿色，Singles 或 Doubles | 已预约。点一下看谁在打 |
| 亮绿色，Available | 管理员看到纸上这一行是空的 |
| 带边框，Checking photo | 有人报了这个小时，正在核对照片 |
| 红色，Conflict | 两份报告抢同一个小时 |
| 灰色短横线 | 还没人报。纸上可能已经有人签了 |

![签到表：时间竖排，场号横排](/screenshots/p04-court-sheet.jpg)

## 报预约

先在纸上签名，再报同一行。

1. 打开 **Report**，保持 **My booking** 选中，选场地，再点你签的场号和小时。已被预约的、已经过去的小时不能选。
2. 选单打（2 人，1 小时）或双打（4 到 8 人，1 或 2 小时），填其他球员的名字和许可证号。
3. 加一张当天签到表的照片，二维码要完整拍进去。不在球场时，按 **Use a synthetic test photo instead**。
4. 按 **Send report**，在 **Is this the line you signed?** 里核对那一行，再按 **Yes, send it**。
5. 允许定位，要在球场 150 米以内。浏览器拿不到位置时，按 **Use the venue location (demo only)**。

<div class="shots">

![第 1 步：点你签的场号和小时](/screenshots/p05-report-pick.jpg)
![第 2、3 步：其他球员和签到表照片](/screenshots/p06-report-players-photo.jpg)
![第 4 步：发送前核对那一行](/screenshots/p07-report-confirm.jpg)
![第 5 步：允许定位，演示版也可以用场地位置](/screenshots/p08-location.jpg)

</div>

几秒内预约就确认了，所有页面上那一格变绿。如果被拒绝，页面下方的 **My reports** 会写原因。每个球员一天只能有一个预约。

在 **My reports** 里：预约确认之前，可以按 **Change players** 改球员；开始之前，可以按 **Cancel booking** 取消，不算警告。

![My reports 里已确认的预约](/screenshots/p09-booking-confirmed.jpg)

## 上报签到表和网站对不上

纸上和网站不一样时，打开 **Report**，选 **The sheet doesn't match the app**。点看起来不对的那一格，加一张签到表照片，想写备注也可以，然后发送。管理员会对比照片，把网站改对。

![Report 页选了 The sheet doesn't match the app](/screenshots/p10-sheet-check.jpg)

## 签到

预约开始后，在球场打开 **Check in**，按 **Check in here**。到预约结束前都能签。漏签到会变成一条警告，由管理员决定。如果管理员改了你的场号，这个页面会弹窗告诉你去哪个场。

![Check in 页：今天的预约](/screenshots/p13-checkin.jpg)

## 警告和申诉

**Warnings** 列出每条警告：场地、日期、场号、时间，以及算不算数。

| 警告怎么来的 | 什么时候算数 |
| --- | --- |
| 你漏签到了 | 管理员确认后才算。你可以先写解释 |
| 管理员直接警告你 | 马上算数 |

每条算数的警告可以申诉一次。三条算数的警告会暂停你报预约 7 天。

![警告页](/screenshots/p15-warnings.jpg)

## 我的账号

点右上角的首字母。**Edit profile** 改头像、显示名字和自我介绍。**Settings** 里有 **Change email**（新邮箱会收到 6 位验证码）、**Change password** 和 **Sign out**。签到表上的名字由管理员设置。

![我的账号](/screenshots/p12-account.jpg)

## 语言

每页底部可以在 English 和中文之间切换。
