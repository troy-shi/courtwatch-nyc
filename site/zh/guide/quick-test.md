# 快速测试：一个预约从头到尾

大约十分钟，不用打印签到表。开两个浏览器窗口，其中一个用无痕模式，这样球员和管理员可以同时登录。

::: tip 开始前
预约只能约纽约时间的今天，最后一个小时从 21:00 开始。如果已经是晚上，先在 **Admin → Test clock** 里调到早上。
:::

1. **预约。** 用 `TEST1` 登录。打开 **Report**，选 370 Jay Street，点一个之后的空格子。选单打；球员 2 是 `test2`，许可证号 `TEST2`。按 **Use a synthetic test photo instead**、**Send report**、**Yes, send it**，再按 **Use the venue location (demo only)**。几秒后 **My reports** 显示已确认。
2. **看它出现。** 在 **Courts** 打开 370 Jay Street：那个小时在签到表上变绿了。开着的页面会自己更新。
3. **上报对不上。** 用 `TEST3` 登录，打开 **Report**，选 **The sheet doesn't match the app**。点同一个场号和小时，用合成照片，发送。
4. **处理它。** 在无痕窗口用 `ADMIN1` 登录，打开 **Admin → To do**。在 **Sheet checks** 下按 **Warn**，选 test1，选 **Mismatch**，把预约挪到 Court 1，发送。
5. **看结果。** 用 `TEST1` 打开 **Check in**：弹窗写着去 Court 1。**Warnings** 里有新的警告；写个理由，按 **Send appeal** 试一下申诉。
6. **试签到。** 用 `ADMIN1` 打开 **Test clock**，把时间调到预约开始。用 `TEST1` 在 **Check in** 按 **Check in here**。
7. **试漏签到（可选）。** 用 `TEST4` 和 `TEST5` 再约一个小时，然后把测试时钟调到它结束之后，不签到。**To do** 的 **Warnings and appeals to decide** 下会出现漏签到；确认或撤销它。测完按 **Back to real time**。

上面每一步都能在 **Admin → Change log** 里看到。
