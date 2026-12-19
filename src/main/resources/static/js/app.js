// Shared helpers: JSON API calls with the CSRF header, navigation, and small DOM utilities.
const CW = (() => {
  function cookie(name) {
    const entry = document.cookie.split('; ').find((c) => c.startsWith(name + '='));
    return entry ? decodeURIComponent(entry.slice(name.length + 1)) : '';
  }

  async function csrfToken() {
    let token = cookie('XSRF-TOKEN');
    if (!token) {
      await fetch('/api/auth/csrf', { credentials: 'same-origin' });
      token = cookie('XSRF-TOKEN');
    }
    return token;
  }

  async function api(path, { method = 'GET', json, form, urlencoded } = {}) {
    const headers = { Accept: 'application/json' };
    let body;
    if (method !== 'GET') headers['X-XSRF-TOKEN'] = await csrfToken();
    if (json !== undefined) {
      headers['Content-Type'] = 'application/json';
      body = JSON.stringify(json);
    } else if (urlencoded) {
      body = new URLSearchParams(urlencoded);
    } else if (form) {
      body = form;
    }
    let response;
    try {
      response = await fetch(path, { method, headers, body, credentials: 'same-origin' });
    } catch {
      throw new Error('Cannot reach CourtWatch right now. Check your connection and try again.');
    }
    const text = await response.text();
    let data = null;
    if (text) {
      try { data = JSON.parse(text); } catch { data = { message: text }; }
    }
    if (!response.ok) {
      // A 401 without a message means the sign-in has ended (for example after the server restarted).
      const fallback = response.status === 401 ? 'Your sign-in has ended. Please sign in again.' : response.statusText || 'Request failed';
      const error = new Error((data && data.message) || fallback);
      error.status = response.status;
      error.data = data;
      throw error;
    }
    return data;
  }

  let mePromise;
  /** The signed-in user, fetched once per page; fresh = true fetches it again after the user changed their account. */
  function me(fresh = false) {
    if (!mePromise || fresh) mePromise = api('/api/auth/me');
    return mePromise;
  }

  let configPromise;
  function config() {
    if (!configPromise) configPromise = api('/api/public/config');
    return configPromise;
  }

  // Per-viewer display choice (language). Browser storage may be blocked; the default then applies.
  function stored(key) { try { return localStorage.getItem(key); } catch { return null; } }
  function store(key, value) { try { localStorage.setItem(key, value); } catch { /* choice just isn't remembered */ } }

  // Chinese is an optional reading aid: English stays the source text, and in Chinese mode text nodes and a few
  // attributes are swapped for the entries below as pages render. Anything without an entry stays in English.
  const ZH = {
    'Could not load accounts. Press Search to try again.': '无法加载账号，请点击“搜索”重试。',
    'Could not load activity. Press Refresh to try again.': '无法加载记录，请点击“刷新”重试。',

    "Manage players, courts and daily operations.": "管理球员、场地和日常运营。",
    "PLAYER DIRECTORY": "球员目录",
    "Find a player and manage their access.": "查找球员并管理账号访问权限。",
    "Search players": "搜索球员",
    "Name, email or permit number": "姓名、邮箱或许可证号",
    "Account status": "账号状态",
    "All statuses": "全部状态",
    "Reset": "重置",
    "Select a name to view details": "点击姓名查看详情",
    "Profile": "基本资料",
    "Access": "访问权限",
    "Account settings": "账号设置",
    "Choose how the player gets their password.": "选择球员获取密码的方式。",
    "Discard unsaved changes?": "放弃未保存的修改？",
    "Your saved account details will stay as they are.": "已保存的账号资料保持不变。",
    "Your saved court details will stay as they are.": "已保存的场地资料保持不变。",
    "Discard changes": "放弃修改",
    "Keep editing": "继续编辑",
    "Save your profile changes before changing access or sending a password link.": "请先保存资料修改，再更改访问权限或发送密码链接。",
    "Send a password link?": "发送设置密码链接？",
    "A new link replaces any earlier unused link.": "新链接会替换之前尚未使用的链接。",
    "COURT DIRECTORY": "场地目录",
    "Manage court information, opening hours and location.": "管理场地资料、开放时间和位置。",
    "Search courts": "搜索场地",
    "Court name or address": "场地名称或地址",
    "Visibility": "展示状态",
    "All courts": "全部场地",
    "No courts match these filters.": "没有符合筛选条件的场地。",
    "Court settings": "场地设置",
    "Basic information": "基本资料",
    "Opening rules": "开放规则",
    "Location": "位置",
    "Location & check-in": "位置与签到",
    "Check-in radius (m)": "签到范围（米）",
    "The address and coordinates are saved separately. If you change the address, check these coordinates before saving.": "地址和坐标分别保存。修改地址后，请在保存前核对坐标。",
    "Check location on map ↗": "在地图上核对位置 ↗",
    "A new court count or opening time applies to sheets published afterwards.": "新的场地数量或开放时间会应用于之后发布的签到表。",
    "ACTIVITY & HISTORY": "操作与历史",
    "See who changed what, and when.": "查看谁在什么时候进行了什么修改。",
    "Search activity": "搜索操作记录",
    "Action, person or details": "操作、人员或详情",
    "Category": "类别",
    "All activity": "全部记录",
    "New York date": "纽约日期",
    "Filter": "筛选",
    "Time · New York": "时间 · 纽约",
    "Action": "操作",
    "Changed by": "操作者",
    "Details": "详情",
    "View details": "查看详情",
    "No additional details.": "没有其他详情。",
    "No activity matches these filters.": "没有符合筛选条件的记录。",
    "Open court": "打开场地",
    "System": "系统",
    "Reports": "上报",
    "Sessions": "场次",
    "Schedules": "签到表",
    "Account created": "已创建账号",
    "Account details updated": "已更新账号资料",
    "Account disabled": "已停用账号",
    "Account enabled": "已启用账号",
    "Account deleted": "已删除账号",
    "Password reset": "已重设密码",
    "Password link sent": "已发送密码链接",
    "Password reset requested": "已申请重设密码",
    "Profile updated": "已更新个人资料",
    "Profile picture changed": "已更新头像",
    "Profile picture removed": "已移除头像",
    "Court created": "已创建场地",
    "Court information updated": "已更新场地资料",
    "Court hidden from players": "已对球员隐藏场地",
    "Court shown to players": "已向球员展示场地",
    "Court sheet published": "已发布签到表",
    "Paper booking recorded": "已录入纸质预约",
    "Booking confirmed": "已确认预约",
    "Report rejected": "已驳回上报",
    "Report cancelled": "已取消上报",
    "Booking cancelled": "已取消预约",
    "Booking revoked": "已撤销预约",
    "Blank row observed": "已记录空行",
    "Blank observation cleared": "已清除空行记录",
    "Warning confirmed": "已确认警告",
    "Warning dismissed": "已撤销警告",
    "Warning issued": "已发出警告",
    "DEMO TOOLS": "演示工具",
    "Control the time used by the entire demo site.": "调整整个演示网站使用的时间。",
    "Current server time · New York": "当前服务器时间 · 纽约",
    "Choose a time": "选择时间",
    "Time keeps running after you apply a change.": "应用后，时间会从设定时刻继续运行。",
    "New York date and time": "纽约日期和时间",
    "+1 hour": "+1 小时",
    "+1 day": "+1 天",
    "Review time change": "预览时间变更",
    "Real time": "真实时间",
    "Test time": "测试时间",
    "Test time is active": "当前使用测试时间",
    "Manage test clock": "管理测试时钟",
    "Apply time change?": "应用时间变更？",
    "Apply time change": "应用时间变更",
    "Current server time": "当前服务器时间",
    "New time": "新时间",
    "Changing time affects all players. Moving past a session's end triggers attendance checks. Restoring real time does not undo bookings or warnings.": "修改时间会影响所有球员。推进到场次结束后会触发出勤检查；恢复真实时间不会撤销预约或警告。",
    "Changing time affects all players. Attendance checks may run immediately. Existing bookings and warnings are kept.": "修改时间会影响所有球员，可能立即触发出勤检查，已有预约与警告会保留。",
    "Time changed. Refresh this page to reload all lists.": "时间已修改，请刷新页面以重新加载所有列表。",

    'Confirm row entry': '确认录入内容', 'Go back': '返回修改', 'Confirm and record': '确认并录入',
    'Recording…': '正在录入…', 'Recording this row…': '正在保存这一行，请稍候…',
    'This adds a booking to the public court sheet. It does not require player check-in.': '这会在公开场地表上新增一场预约，无需球员签到。',
    'This records that you saw this row blank. An existing booking may be flagged for review.': '这会记录你看到这一行为空；已有预约可能会被标记为需要核对。',
    'This removes the earlier blank observation. An existing booking stays; otherwise the slot returns to Unknown.': '这会清除之前的空行记录。已有预约保留，否则此时段恢复为未知。',
    'Booking recorded.': '预约已录入。', 'Blank observation recorded.': '空行记录已保存。', 'Blank observation cleared.': '空行记录已清除。',
    'Booking not confirmed: this row conflicts with an existing booking.': '预约未确认：此时段与已有预约冲突。',
    'This report was already processed. Review the current sheet.': '这条上报已处理，请查看当前场地表。',
    'The row could not be confirmed.': '未能确认这一行。', 'View this row on the court sheet': '在场地表上查看这一行',
    'Could not refresh the sessions list. Use Refresh sessions to try again.': '场次列表未能刷新，请点“刷新场次”重试。',
    'Could not verify that this row was recorded.': '未能确认这一行是否已保存。',
    'Check the court sheet before trying again.': '请先查看场地表，再决定是否重试。',
    'No report yet does not mean available.': '尚未上报不代表空闲。',
    'Grey slots may already be taken on the paper sheet. Only Available means an administrator saw the row blank.':
      '灰色时段可能已有人在纸质表上签名。只有“空闲”表示管理员核对时看到这一行为空。',
    'No report yet': '尚未上报',
    'Your selection': '已选内容', 'Choose a court and time': '请选择场号和时间', 'Change selection': '修改选择',
    'My day': '我的今日安排', 'Your sessions, reports and next steps for today.': '今天的场次、上报状态和下一步操作。',
    'No sessions or reports today.': '今天还没有场次或上报。', 'View report': '查看上报',
    'Session ended': '场次已结束', 'No check-in needed': '无需签到', 'Check-in open': '现在可以签到', 'Upcoming': '即将开始',
    'Check-in opens at': '签到开放时间：', 'Review booking': '查看预约变更', 'Review warnings': '查看警告',
    'Your booking changed. Review the court and time before you play.': '你的预约有变更，请在打球前确认场号和时间。',
    'Reporting is paused. Review your warnings for details.': '上报已暂停，请查看警告了解详情。',
    'Warnings or appeals need your attention.': '你有需要查看的警告或申诉。',
    'A warning is waiting for your explanation.': '有一条警告在等你解释。',
    'You have a warning you can still appeal once.': '你有一条警告还可以申诉一次。',
    'An administrator is reviewing your warning or appeal.': '管理员正在处理你的警告或申诉。',
    'Try again': '重试', 'Booking workspace': '预约工作区', 'Refresh sessions': '刷新场次',
    'Publishing, printing, sessions and transcription all use this court and date.': '发布、打印、场次列表和人工录入均使用此处选择的场地与日期。',
    'Choose a court and date above.': '请先在上方选择场地和日期。',
    'No confirmed sessions for this court and date.': '此场地在这一天没有已确认的场次。',
    'Courts': '场地', 'Report': '上报', 'Check in': '签到', 'Warnings': '警告', 'Admin': '管理', 'Sign in': '登录',
    'Sign out': '退出', 'Your account': '我的账户', 'Language': '语言',
    'Demo profile: synthetic test data and a test clock.': '演示模式：虚构的测试数据和可调的测试时钟。',
    'Find a court.': '找一个场地。',
    "Today's paper sheets for NYC permit courts, confirmed from players' photos. Every court needs a permit.":
      '纽约许可证球场当天的纸质签到表，由球员拍的照片确认。每个场地都需要许可证。',
    'Search by park or address': '按公园或地址搜索', 'Search courts': '搜索场地', 'Use my location': '使用我的位置',
    'Booked': '已预约', 'Seen free by an administrator': '管理员看到是空的', 'No report yet (not necessarily free)': '还没人上报（不一定空）',
    'What the bars mean': '颜色条的含义', 'Loading…': '加载中…', 'No sheet published for today yet.': '今天的签到表还没有发布。',
    'No more hours today.': '今天已经没有剩余时段。', 'All booked': '已约满', 'No reports': '没人上报', 'No bookings reported for the rest of today yet.': '今天剩下的时段还没有人上报预约。',
    'Permit required': '需要许可证',
    'Court sheet →': '场地表 →', 'Search': '搜索', 'Show all courts': '显示全部场地', 'Clear search': '清除搜索',
    'No courts to show. Try another word, or show all courts.': '没有可显示的场地。换个词试试，或者显示全部场地。', 'Sorted by distance from you.': '已按离你的距离排序。',
    'How it works': '使用步骤', 'Get your account': '拿到账号',
    'An administrator adds you; sign in with your permit number or email.': '管理员给你开账号；用许可证号或邮箱登录。',
    'Sign the paper sheet': '在纸质签到表上签名',
    'Write your name and permit number at the courts, as always.': '像平常一样，在球场的签到表上写名字和许可证号。',
    'Report it with a photo': '拍照上报',
    "Photograph today's sheet at the courts; its QR code confirms the booking.": '在球场拍下今天的签到表，上面的二维码会确认预约。',
    'Report a booking': '上报预约', 'Check in when you play': '开打时签到',
    'Check in after the start time, or an administrator reviews a warning.': '开场后签到；没签到会有一条警告，由管理员审核。',
    'Open on your phone': '在手机上打开',
    "Scan the code with your phone's camera.": '用手机相机扫描二维码。',
    'Court sheet': '场地表', 'Live updates on': '实时更新中', 'Reconnecting…': '正在重新连接…',
    'Select a slot to report it or to see who booked it. With a keyboard, the arrow keys move between slots.':
      '点一个时段可以上报，或查看是谁预约的。用键盘时，方向键可以在时段之间移动。',
    'Print the paper sheet': '打印纸质签到表', 'Paper sign-up sheet': '纸质签到表', 'Print or save as PDF': '打印或存成 PDF', '← Back': '← 返回',
    'Only an administrator can print the paper sheet.': '只有管理员可以打印纸质签到表。',
    'Confirmed booking': '已确认的预约', 'Available (seen blank)': '空闲（管理员看到是空的）', 'Conflict': '冲突', 'Unknown (no report yet)': '未知（还没人上报）',
    'Open the kiosk view': '打开展示屏视图', 'Time': '时间', 'Available': '空闲', 'Unknown': '未知', 'Singles': '单打', 'Doubles': '双打',
    'No bookings reported here yet today. A dot means nobody has reported that slot; it may still be taken on the paper sheet.':
      '今天这里还没有人上报预约。圆点表示这个时段没人上报，纸质表上可能已经有人签了。',
    'Confirmed bookings come from players\' photos of the paper sheet. "Available" means an administrator saw the row blank; a slot without any report is unknown, not free.':
      '已确认的预约来自球员拍的签到表照片。"空闲"表示管理员看到这一行是空的；没有任何上报的时段是"未知"，不代表空闲。',
    'Report it': '去上报',
    'This booking was just cancelled.': '这个预约刚刚被取消了。', 'Sign in to see the names written on the sheet.': '登录后可以看到签到表上写的名字。',
    "No sheet has been published for today yet. An administrator publishes each day's sheet.": '今天的签到表还没有发布。签到表由管理员每天发布。',
    'Publish this sheet': '发布今天的签到表', 'Directions ↗': '路线 ↗', 'Got it': '知道了', 'Close': '关闭',
    'Report your sheet entry': '上报你的签到记录', 'Court and time': '场地和时间', 'Players': '球员', 'Photo': '照片',
    'Court': '场号', 'Start time': '开始时间', 'Play type': '打法', 'Length': '时长', '1 hour': '1 小时', '2 hours': '2 小时',
    'Singles (2 players, 1 hour)': '单打（2 人，1 小时）', 'Doubles or group (4–8 players)': '双打或多人（4–8 人）',
    'Your name': '你的名字', 'Permit number': '许可证号', 'Add a player': '添加球员', 'Remove the last player': '删除最后一位球员',
    'Send report': '发送上报', 'My reports': '我的上报',
    "Photo of today's sheet with the whole QR code in view: take one now or choose one you just took": '当天签到表的照片，要拍到完整的二维码：可以现在拍，也可以从相册选刚拍的',
    'Use a synthetic test photo instead': '改用合成测试照片',
    'You have no confirmed session today. Signed the paper sheet?': '你今天没有已确认的场次。已经在纸质表上签名了？',
    'Report your booking': '先上报预约', 'first; check-in opens here once it is confirmed and the start time has passed.': '；预约确认并且到了开始时间后，就可以在这里签到。',
    'No warnings. A warning appears here only if you miss a check-in or an administrator finds that a booking or report you sent is false.':
      '没有警告。只有错过签到，或者管理员认定你发的预约或上报是假的，才会出现警告。',
    'A warning counts only after an administrator decides it, and you can appeal it once. Three confirmed warnings pause reporting for seven days after the latest one.':
      '警告要管理员决定后才算数，你可以申诉一次。确认的警告满 3 条后，从最近一条起 7 天内不能上报。',
    'Check in with your location after your session starts and before it ends.': '在场次开始后、结束前，用你的位置签到。',
    "Today's sessions": '今天的场次', 'My warnings': '我的警告', 'My account': '我的账户',
    'Permit number or email': '许可证号或邮箱', 'Password': '密码', 'First time here?': '第一次来？',
    'Administration': '管理', 'Check in here': '在这里签到', '← All courts': '← 所有场地', 'Report a booking here': '在这里上报预约',
    "Today's sheet for these courts has not been published yet, so reports cannot be sent.": '今天这个场地的签到表还没有发布，暂时不能上报。', 'This session has ended.': '这个场次已经结束。',
    'Cannot reach CourtWatch right now. Check your connection and try again.': '现在连不上 CourtWatch。请检查网络后再试。',
    'Your sign-in has ended. Please sign in again.': '登录已失效，请重新登录。',
    'Check that the QR code at the bottom of the sheet is sharp before you send.': '发送前确认签到表底部的二维码拍得清楚。',
    'Appeal this warning (once): why should it not count?': '申诉这条警告（只能一次）：为什么它不应该算数？', 'Send appeal': '提交申诉',
    'Your appeal is waiting for an administrator. Until then the warning still counts.': '你的申诉正在等管理员处理，处理前这条警告仍然算数。',
    'Your appeal has been decided. This decision is final.': '申诉已经处理，这是最终决定。',
    'Appeal sent to an administrator.': '申诉已提交给管理员。', 'Explanation sent to an administrator.': '解释已提交给管理员。',
    'Send explanation': '提交解释', 'Explain what happened': '说明发生了什么',
    'Missed check-in': '没有签到', 'Wrong report': '乱上报', 'Not decided yet': '还没决定', 'Explanation sent': '已提交解释',
    'Appeal waiting': '申诉处理中', 'Appeal refused': '申诉被驳回', 'Counts': '算数', 'Appeal accepted': '申诉通过', 'Dismissed': '已撤销',
    'An administrator will decide. It does not count unless they confirm it.': '管理员会来决定。只有管理员确认后才算数。',
    'An administrator will read your explanation and decide. Until then it does not count.': '管理员会看你的解释再决定，决定前不算数。',
    'Your appeal was refused. This warning still counts. This decision is final.': '你的申诉被驳回，这条警告仍然算数。这是最终决定。',
    'This warning counts. You can appeal it once.': '这条警告算数。你可以申诉一次。',
    'Your appeal was accepted. This warning no longer counts. This decision is final.': '你的申诉通过了，这条警告不再算数。这是最终决定。',
    'An administrator dismissed this warning. It does not count.': '管理员撤销了这条警告，它不算数。',
    'Write why this warning should not count before sending.': '请先写下这条警告为什么不应该算数，再提交。',
    'Write what happened before sending.': '请先写下发生了什么，再提交。', 'Sending…': '正在提交…',
    'Send this from the courts, after you sign the paper sheet.': '在球场签好纸质签到表后，在现场提交。',
    'An administrator compares your photo with the app and fixes the app.': '管理员会对照你的照片和网站，并修正网站。',
    'No report yet (may be taken)': '尚未上报（可能已被约）',
    'Show': '显示', 'Hide': '隐藏', 'Show password': '显示密码', 'Hide password': '隐藏密码', 'Skip to main content': '跳到正文',
    'Page not found': '找不到这个页面', 'Find a court': '找场地',
    'There is no page at this address. It may have moved, or the link may have a typo.': '这个地址没有页面。可能已经移动，或者链接有错字。',
    'Cancel this booking?': '取消这个预约？', 'Cancel booking': '取消预约', 'Keep it': '保留', 'Booking cancelled.': '预约已取消。',
    'The court slot becomes free for others, and the other players are emailed your reason. Cancelling before the start never counts as a warning.':
      '这个时段会空出来给别人，同场的其他球员会收到邮件，看到你写的理由。开场前取消不会记警告。',
    'Reason (for example: rain, injury)': '理由（例如：下雨、受伤）', 'Write a short reason for cancelling.': '请写一句取消的理由。',
    'Checking your photo': '正在核对你的照片', 'Sending the photo': '正在上传照片', 'The photo you sent': '你上传的照片',
    "Finding today's QR code on the sheet": '正在找签到表上当天的二维码',
    'Booking confirmed or sent to an administrator': '确认预约，或转交管理员', 'Booking confirmed': '预约已确认',
    'Photo checked': '照片已核对', 'Not confirmed': '未确认',
    'Checking photo': '核对照片中', 'Checking photo (a report is being checked)': '核对照片中（有人的上报正在核对）',
    'Still checking. The result will appear under My reports.': '还在核对，结果会显示在"我的上报"里。',
    'My booking': '我的预约', "The sheet doesn't match the app": '签到表和网站对不上',
    "The paper sheet and the app disagree? Choose the court and hour and send a photo of today's sheet from the courts. An administrator compares it with the app and fixes the app.":
      '纸质签到表和网站对不上？选好场号和时段，在球场拍一张当天签到表的照片发过来。管理员会对照照片修正网站。',
    'What is wrong? (optional)': '哪里不对？（可不填）', 'Sheet check': '签到表核对', 'The app shows:': '网站显示：', 'free': '空着',
    'booked, entered by an administrator': '已约，由管理员录入',
    'It is signed: mark booked': '纸上有人签：标成已约', 'Nothing to fix': '不用改', 'Warn': '警告', 'Warn a player': '警告一个球员',
    'Nothing to fix: the app already matches the sheet.': '不用改：网站和签到表一致。',
    'You were right: an administrator acted on it. The booking stays in the app.': '你说得对，管理员已经处理。网站上的预约先保留。',
    'Not accepted after an administrator compared it with the sheet.': '管理员对照签到表后没有受理。',
    'Send a warning': '发送警告', 'Send warning': '发送警告', 'Who gets the warning?': '警告谁？',
    'The player sees it on the Warnings page and can appeal it once.': '球员会在警告页看到，可以申诉一次。',
    'Type a name, email, or permit': '输入名字、邮箱或许可证号', 'No player found.': '没有找到球员。', 'Change': '重选',
    'Reason': '理由', 'Choose a reason': '请选择理由',
    'Mismatch: the booking is not what the paper sheet says': '对不上：预约和纸质签到表不一样',
    'Wrong report: what they reported is not true': '乱上报：上报的内容不是真的',
    'If you can read the right line on the photo, you can move the booking there. Otherwise leave it.': '如果照片上看得清他签在哪一行，可以把预约改过去；看不清就不用管。',
    'Move the booking to (optional)': '把预约改到（可不选）', "Don't move it": '不改',
    'Go to the court on your paper sheet': '请去你在纸质签到表上写的场地', 'I understand': '知道了',
    'Your booking here does not match the paper sheet. Please go to the court you wrote on the paper sheet.':
      '你在网站上的预约和纸质签到表不一样。请去你在纸质签到表上写的那个场地。',
    'You were right: an administrator moved the booking to the line on the paper sheet.': '你说得对，管理员已经把预约改到签到表上的那一行。',
    'Comment for the player (optional)': '给球员的备注（可不填）', 'sheet mismatch': '和签到表对不上', 'Sheet mismatch': '和签到表对不上',
    'Send to an administrator': '发给管理员', 'Sent to an administrator': '已发给管理员', 'Choose a court hour first.': '请先选一个时段。',
    'Is this the line you signed?': '这是你签的那一行吗？', 'Send this to an administrator?': '把这条发给管理员？',
    'Choose the same court and time you wrote on the paper sheet. A booking that does not match the sheet can be revoked.':
      '要选你在纸质签到表上写的同一个场号和时间。和签到表对不上的预约可能会被撤销。',
    'Yes, send it': '是的，发送', 'Send it': '发送', 'Go back': '返回修改',
    'They compare your photo with the app. The result appears under My reports.': '管理员会对照你的照片核对网站，结果会显示在"我的上报"里。',
    "Today's sheet: compare the photo with the app.": '是当天的签到表：请对照照片和网站。',
    'Needs your attention': '需要你处理', 'Sheet checks': '签到表核对', 'No sheet checks.': '没有签到表核对。',
    "Players at the courts say the paper sheet and the app disagree about one hour. Compare their photo of today's sheet with the app. If somebody did something wrong, press Warn.":
      '球员在球场报告某个时段纸质签到表和网站对不上。对照他们拍的当天签到表。有人做错了，就点警告。',
    'Nothing waiting. New items appear here and as a number on the Admin link at the top of every page.':
      '没有待处理的事项。有新的会显示在这里，每个页面顶部的「管理」旁边也会出现数字。',
    'the paper sheet and the app disagree': '纸质签到表和网站对不上',
    'Forgot your password?': '忘记密码？',
    'Enter your permit number or email. We email the account a link to choose a new password; it works once, within 24 hours. This is for players; administrators cannot reset a password by email.': '输入许可证号或邮箱。我们会给这个账号的邮箱发一个设置新密码的链接，24 小时内有效，只能用一次。只有球员可以用；管理员不能用邮件重置密码。',
    'Email me a link': '给我发链接',
    'Back to sign in': '返回登录',
    'If there is a player account with that permit number or email, a link is on its way to its email. Check your inbox (and spam) in a minute.': '如果有这个许可证号或邮箱的球员账号，链接已经发到它的邮箱。请一分钟后查看收件箱（和垃圾邮件）。',
    'Set your password': '设置密码',
    'Choose a password with at least 8 characters. Afterwards you sign in with your permit number or your email.': '设置一个至少 8 位的密码。之后用许可证号或邮箱登录。',
    'New password': '新密码',
    'Type it again': '再输入一次',
    'Set password': '设置密码',
    'Open this page from the link in your email, or ask for a new link on the sign-in page.': '请从邮件里的链接打开这个页面，或者在登录页重新申请链接。',
    'The two passwords are not the same.': '两次输入的密码不一样。',
    'Public profile': '公开资料',
    'Anyone can see your display name and picture next to your bookings. Your name on the sheet is shown only to signed-in users, and your permit number only to administrators.': '所有人都能在你的预约旁看到显示名和头像。签到表上的姓名只有登录用户能看到，许可证号只有管理员能看到。',
    'Profile picture (JPEG or PNG)': '头像（JPEG 或 PNG）',
    'Upload picture': '上传头像',
    'Remove picture': '删除头像',
    'Display name': '显示名',
    'About you (optional)': '个人简介（可选）',
    'Level 3.5, usually mornings at Fort Greene': '水平 3.5，通常早上在 Fort Greene',
    'No display name yet': '还没有显示名',
    'Edit profile': '编辑资料',
    'Settings': '设置',
    'Save': '保存',
    'Cancel': '取消',
    'Signed in as': '当前登录',
    'Name': '姓名',
    'Email': '邮箱',
    'We send a code to the new address. After the change, sign in again with the new email or your permit number.': '我们会给新邮箱发一个验证码。改好后，请用新邮箱或许可证号重新登录。',
    'New email': '新邮箱',
    'Email me a code': '给我发验证码',
    '6-digit code from the email': '邮件里的 6 位验证码',
    'Change email': '修改邮箱',
    'Email changed. Please sign in again with the new address.': '邮箱已修改。请用新邮箱重新登录。',
    'Demo server without email: the code is printed in the server log.': '演示服务器没有配邮件：验证码写在服务器日志里。',
    'Current password': '当前密码',
    'New password (at least 8 characters)': '新密码（至少 8 位）',
    'Change password': '修改密码',
    'Password changed.': '密码已修改。',
    'What are you sending?': '你要发送什么？',
    'Done': '完成',
    "See today's sheet": '查看今天的场地表',
    'RESOLVED': '已处理',
    'Accounts': '账号',
    'Search by name, email, or permit': '按姓名、邮箱或许可证号搜索',
    'Add account': '添加账号',
    'Name on the sheet': '签到表上的姓名',
    'Permit': '许可证号',
    'Status': '状态',
    '← Previous': '← 上一页',
    'Next →': '下一页 →',
    'Name on the paper sheet': '纸质签到表上的姓名',
    'Save changes': '保存修改',
    'Email a link to set it (works once, within 24 hours)': '发邮件链接让球员自己设置（24 小时内有效，只能用一次）',
    'I give the player a password in person': '我当面告诉球员密码',
    'Password (at least 8 characters)': '密码（至少 8 位）',
    'Send link': '发送链接',
    'Account': '账号',
    'Disabled: the player cannot sign in until you enable the account again. Delete cannot be undone.': '停用：重新启用之前球员不能登录。删除后不能恢复。',
    'Disable account': '停用账号',
    'Enable account': '启用账号',
    'Delete account': '删除账号',
    'Account disabled.': '账号已停用。',
    'Account enabled.': '账号已启用。',
    'Active': '正常',
    'Disabled': '已停用',
    'Deleted': '已删除',
    'No accounts found.': '没有找到账号。',
    'Revoke session': '撤销场次',
    'Revoke and warn the reporter': '撤销并警告上报人',
    'Revoke and warn': '撤销并警告',
    'Cover picture (optional, JPEG or PNG)': '封面图片（可选，JPEG 或 PNG）',
    'No cover picture.': '没有封面图片。',
    'Revoke the booking and mark it booked from the sheet': '撤销这条预约，按签到表标成已约',
    'Sign the sheet. Send a photo. Play.': '在签到表上签名，拍照上报，然后打球。',
    'Hidden from players': '对球员隐藏', 'Shown to players': '对球员显示', 'Hide from players': '对球员隐藏',
    'Show to players': '重新对球员显示',
    'Open its page': '打开场地页面',
    'Waiting for your decision': '等你决定', 'Explained by the player': '球员已解释', 'Appealed': '已申诉',
    'Revoked': '已撤销',
    'Checking the photo': '正在核对照片',
    'Waiting for an administrator': '等管理员处理',
    'Confirmed': '已确认',
    'Disputed': '有争议',
    'Not accepted': '未通过',
    'Cancelled': '已取消',
    'Revoked by an administrator': '被管理员撤销',
    'Fixed by an administrator': '管理员已修正',
    'To do': '待办',
    'Bookings': '预约',
    'Test clock': '测试时钟',
    'Demo test clock': '演示测试时钟',
    "Publish a day's sheet": '发布某一天的签到表',
    'Reports waiting for review': '待审核的上报',
    'Disputed reports': '有争议的上报',
    'Confirmed sessions': '已确认的场次',
    'Transcribe the whole sheet': '录入整张签到表',
    'Warnings and appeals to decide': '待决定的警告和申诉',
    'Venues': '场地',
    'Change log': '改动记录',
    'Set server time': '设置服务器时间',
    'Set time': '设置时间',
    'Back to real time': '回到真实时间',
    'Test clock set.': '测试时钟已设置。',
    'Date': '日期',
    'Publish': '发布',
    'Published.': '已发布。',
    'Nothing to review.': '没有待审核的。',
    'No disputed reports.': '没有有争议的上报。',
    'Reports that lost a slot or broke the one-session-per-day rule. After the session holding the slot is cancelled or revoked, you can approve one of these instead.': '没抢到时段或违反"每天一场"规则的上报。占着这个时段的场次被取消或撤销后，可以改为批准其中一条。',
    'Approve': '批准',
    'Approve instead': '改为批准',
    'Reject': '驳回',
    'Show sessions': '显示场次',
    'No confirmed sessions on this date.': '这一天没有已确认的场次。',
    'Add bookings by people who do not use the app, and rows observed blank.': '录入不用网站的人的预约，以及看到是空着的行。',
    'Start': '开始',
    'Row': '这一行',
    'Booked, singles': '已约，单打',
    'Booked, doubles, 2 hours': '已约，双打，2 小时',
    'Booked, doubles, 1 hour': '已约，双打，1 小时',
    'Blank (shows as Available)': '空着（显示为空闲）',
    'Clear an earlier blank (back to Unknown)': '清除之前的"空着"（回到未知）',
    'Record row': '记录这一行',
    'missed check in': '没有签到',
    'suspected false report': '疑似虚假上报',
    'PENDING': '待处理',
    'EXPLAINED': '已解释',
    'APPEALED': '已申诉',
    'Confirm warning': '确认警告',
    'Dismiss': '撤销警告',
    'No open warnings or appeals.': '没有待处理的警告或申诉。',
    'Courts players can choose. A new court count or opening time applies to sheets published afterwards.': '球员可以选的场地。改了场地数或开放时间，之后发布的签到表才会用新的。',
    'Edit': '编辑',
    'Open page': '打开页面',
    'Every decision and change, newest first.': '所有决定和改动，最新的在前。',
    'Refresh': '刷新',
    'No changes yet.': '还没有改动。',
    'Short name for links': '链接里用的短名',
    'Address': '地址',
    'Introduction': '介绍',
    'Latitude': '纬度',
    'Longitude': '经度',
    'Area radius (m)': '范围半径（米）',
    'Opens': '开门',
    'Closes': '关门',
    'Save venue': '保存场地',
    'Add a court': '添加场地', 'Type its mailing address, as you would for a delivery.': '像填快递地址一样，填它的邮寄地址。',
    'Street address': '街道地址', 'Apt / Suite': '公寓 / 套房号', 'optional': '可不填', 'City': '城市', 'State': '州',
    'ZIP code': '邮编', 'Court name': '场地名称', 'Same as the street address': '不填就用街道地址',
    'Cover picture': '封面图片', 'JPEG or PNG. Without one, a drawn court is shown.': 'JPEG 或 PNG。不选的话显示一张画的球场。',
    "Adds 6 courts, 07:00–22:00, a 150 m area, and today's sheet. You can change them later with Edit.":
      '会建好 6 片场、07:00–22:00、范围 150 米，并发布今天的签到表。之后可以用 Edit 修改。',
    'Find and add court': '查找并添加场地', "is added, with today's sheet.": '已添加，今天的签到表也已发布。', 'Found:': '查到的地址：',
    'View on map ↗': '在地图上查看 ↗',
    "We couldn't find this exact address. Check the house number, street, and ZIP code, as you would for a delivery.":
      '找不到这个确切的地址。请像填快递地址一样，检查门牌号、街道和邮编。',
    'The map service did not answer. Try again in a minute.': '地图服务没有回应，请过一分钟再试。',
    'start with the house number, like 370 Jay St': '以门牌号开头，比如 370 Jay St', 'use the 5-digit ZIP code': '填 5 位数字的邮编',
    'choose a state': '请选择州', 'Addresses are found with OpenStreetMap. © OpenStreetMap contributors': '地址由 OpenStreetMap 查询。© OpenStreetMap 贡献者',
    'singles': '单打',
    'doubles': '双打',
    'ACTIVE': '进行中',
    'from sheet transcription': '来自录入整张表',
    'Players:': '球员：',
  };
  const WEEKDAY_ZH = { Mon: '周一', Tues: '周二', Wednes: '周三', Thurs: '周四', Fri: '周五', Satur: '周六', Sun: '周日' };
  const ZH_PATTERNS = [
    [/^Saved email: (.+)$/, '已保存的邮箱：$1'],
    [/^(\d+) accounts?$/, '$1 个账号'], [/^(\d+) events?$/, '$1 条记录'],
    [/^(\d+) of (\d+) booked$/, '已约 $1/$2'], [/^(\d+)\/(\d+) booked$/, '已约 $1/$2'],
    [/^(\d\d:\d\d): (\d+) of (\d+) courts booked(, (\d+) seen free)?$/, (m, t, b, c, x, f) => t + '：' + c + ' 片中已约 ' + b + ' 片' + (f ? '，' + f + ' 片看到空着' : '')], [/^(\d+) courts$/, '$1 片场地'], [/^([\d.]+) mi away$/, '距离 $1 英里'], [/^(\d+) ft away$/, '距离 $1 英尺'],
    [/^Court (\d+)$/, '$1 号场'], [/^(\d+) seen free$/, '$1 片看到空着'],
    [/^(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec) (\d+)$/, (m, mon, day) => ('JanFebMarAprMayJunJulAugSepOctNovDec'.indexOf(mon) / 3 + 1) + '月' + day + '日'],
    [/^Usually busy on (\w+)days(, by hour)?$/, (m, d, by) => WEEKDAY_ZH[d] + '通常有多忙' + (by ? '（按小时）' : '')],
    [/^(Usually busiest around (\d\d:\d\d)\. )?Average confirmed bookings on the last (\d+) (\w+)days with a published sheet\. Bookings nobody reported are not counted, so the courts may be busier than shown\.$/,
      (m, p, peak, n, d) => (peak ? '通常 ' + peak + ' 左右最忙。' : '') + '按最近 ' + n + ' 个有签到表的' + WEEKDAY_ZH[d]
        + '统计已确认的预约平均数。没人上报的预约不计入，所以实际可能更忙。'],
    [/^Not enough history for (\w+)days yet\. The chart appears after two \w+days with a published sheet\.$/,
      (m, d) => WEEKDAY_ZH[d] + '的历史记录还不够。有两个' + WEEKDAY_ZH[d] + '发布过签到表后就会显示。'],
    [/^(\d\d:\d\d): usually (\d+) of (\d+) courts booked$/, '$1：通常 $3 片中已约 $2 片'],
    [/^Check-in opens at (\d\d:\d\d)\.$/, '$1 开始可以签到。'], [/^until (\d\d:\d\d)$/, '截止 $1'],
    [/^Court (\d+) at (\d\d:\d\d) is already booked; the next free hour is selected\.$/, '$1 号场 $2 已经被约了，已改选下一个空着的时段。'],
    [/^Court (\d+) at (\d\d:\d\d) is already booked\.$/, '$1 号场 $2 已经被约了。'],
    [/^Court (\d+) at (\d\d:\d\d) is already booked\. Choose another court or time\.$/, '$1 号场 $2 已经被约了，请换一个场地或时间。'],
    [/^Another player's report for Court (\d+) at (\d\d:\d\d) is being checked\.$/, '另一位球员对 $1 号场 $2 的上报正在核对中。'],
    [/^Court (\d+) at (\d\d:\d\d) was last seen blank on the sheet\.$/, '$1 号场 $2 上次看到签到表上是空的。'],
    [/^(\d\d:\d\d) \(ended\)$/, '$1（已结束）'],
    [/^(\d\d:\d\d) \(booked\)$/, '$1（已被约）'],
    [/^(\d+) courts? match(?:es)? "(.+)"\.$/, '找到 $1 个和"$2"匹配的场地。'],
    [/^No courts match "(.+)"\. Other courts(, nearest first)?:$/, (m, q, near) => '没有和"' + q + '"匹配的场地。其他场地' + (near ? '（由近到远）' : '') + '：'],
    [/^No exact match for "(.+)"\. Courts with a similar name:$/, '没有和"$1"完全匹配的。下面是名字相近的场地：'], [/^(\d\d:\d\d) \(free\)$/, '$1（空着）'],
    [/^(\d+) (sheet checks?|reports? waiting for review|disputed reports?|warnings? (or|and) appeals? to decide)$/, (m, n, what) => n + ' 条'
      + (what.startsWith('sheet') ? '签到表核对' : what.startsWith('report') ? '待审核的上报' : what.startsWith('disputed') ? '有争议的上报' : '警告和申诉待决定')],
    [/^Court (\d+) at (\d\d:\d\d) shows as free in the app(; the next booked hour is selected)?\.$/, (m, c, t, next) => c + ' 号场 ' + t + ' 在网站上是空的' + (next ? '，已改选下一个已约的时段。' : '。')],
    [/^No hour on court (\d+) shows as booked in the app\.$/, '$1 号场今天在网站上没有已约的时段。'],
    [/^Court (\d+) at (\d\d:\d\d) already shows as (booked|free) in the app\.$/, (m, c, t, s) => c + ' 号场 ' + t + ' 在网站上已经显示' + (s === 'booked' ? '已约' : '空着') + '。'],
    [/^Player (\d+) name$/, '球员 $1 的名字'],
    [/^(.+) · permit (.+) · (.+@.+)$/, '$1 · 许可证 $2 · $3'],
    [/^Code sent to (.+)\. It is valid for (\d+) minutes\.$/, '验证码已发到 $1，$2 分钟内有效。'],
    [/^Page (\d+) of (\d+) · (\d+) accounts$/, '第 $1/$2 页 · 共 $3 个账号'],
    [/^(Active|Disabled|Deleted) · added (.+)$/, (m, st, d) => ({ Active: '正常', Disabled: '已停用', Deleted: '已删除' })[st] + ' · 添加于 ' + d],
    [/^Players: (.+)$/, '球员：$1'],
    [/^(.+): (Missed check-in|Suspected false report|appeal of a missed check-in|appeal of a suspected false report)$/, (m, who, w) => who + '：'
      + ({ 'Missed check-in': '没有签到', 'Suspected false report': '疑似虚假上报', 'appeal of a missed check-in': '对"没有签到"的申诉',
        'appeal of a suspected false report': '对"疑似虚假上报"的申诉' })[w]],
    [/^(.+) is hidden from players\.$/, '$1 已对球员隐藏。'], [/^(.+) is shown to players again\.$/, '$1 已重新对球员显示。'],
    [/^Report #(\d+) from (.+?)(, (\d+(?:\.\d+)?) m from the courts)?$/, (m, id, who, x, d) => '上报 #' + id + '，来自 ' + who + (d ? '，离球场 ' + d + ' 米' : '')],
    [/^(Singles|Doubles), (\d) hours?( · from sheet transcription)?$/, (m, t, h, tr) => (t === 'Singles' ? '单打' : '双打') + '，' + h + ' 小时' + (tr ? ' · 来自录入整张表' : '')],
    [/^(\d{4}-\d\d-\d\d) · (.+)$/, (m, d, rest) => d + ' · ' + (zh(rest) || rest)],
    [/^Server time: (.+) \((test clock|real time)\)$/, (m, t, k) => '服务器时间：' + t + (k === 'test clock' ? '（测试时钟）' : '（真实时间）')],
    [/^(singles|doubles), (\d) h by (.+)$/, (m, t, h, who) => (t === 'singles' ? '单打' : '双打') + '，' + h + ' 小时，上报人 ' + who],
    [/^Appeal: (.+)$/, (m, t) => '申诉：' + (t === 'missed check in' ? '没有签到' : t === 'suspected false report' ? '疑似虚假上报' : t)],
    [/^Another confirmed session already holds this court and time\.$/, '另一个已确认的场次已经占了这个场地和时间。'],
    [/^Court (\d+) at (\d\d:\d\d) is (booked|free) in the app\.$/,
      (m, c, t, s) => c + ' 号场 ' + t + ' 在网站上显示' + (s === 'booked' ? '已约。' : '空着。')],
    [/^Court (\d+) at (\d\d:\d\d) is already booked; the next free hour is selected\. If the paper sheet disagrees, choose “The sheet doesn't match the app”\.$/,
      '$1 号场 $2 已经被约了，已改选下一个空着的时段。如果纸质签到表不一样，请选「签到表和网站对不上」。'],
    [/^Court (\d+) at (\d\d:\d\d) now shows as booked, as on the sheet\.$/, '$1 号场 $2 现在显示已约，和签到表一致。'],
    [/^Court (\d+) at (\d\d:\d\d) is free again: the booking that did not match the sheet was revoked\.$/, '$1 号场 $2 已空出：和签到表不一致的预约已被撤销。'],
    [/^Court (\d+) at (\d\d:\d\d) now shows the sheet's booking: the booking that did not match the sheet was revoked\.$/, '$1 号场 $2 现在按签到表显示已约：和签到表不一致的预约已被撤销。'],
    [/^Sheet check: (.+)$/, '签到表核对：$1'],
    [/^Court (\d+), (\d\d:\d\d)–(\d\d:\d\d), (.+?)\.$/, '$4 $1 号场 $2–$3。'],
    [/^booked by (.+)$/, '已约，上报人 $1'],
    [/^(.+) gets a warning that counts at once and can be appealed once\.( This report is then closed(?:, and the booking moves to Court (\d+) at (\d\d:\d\d)\.|\. The booking in the app does not change\.))?$/,
      (m, who, closes, c, t) => who + ' 会收到一条警告，马上算数，可以申诉一次。' + (!closes ? '' : c ? '这条上报会关闭，预约会改到 ' + c + ' 号场 ' + t + '。' : '这条上报会关闭，网站上的预约不变。')],
    [/^You reported Court (\d+) at (\d\d:\d\d)\. An administrator looked at the paper sheet and moved your booking to Court (\d+) at (\d\d:\d\d)\. Please go to Court \d+\.$/,
      '你上报的是 $1 号场 $2。管理员看了纸质签到表，把你的预约改到了 $3 号场 $4，请去 $3 号场。'],
    [/^Moved by an administrator to Court (\d+) at (\d\d:\d\d), as on the paper sheet\.$/, '管理员已按纸质签到表改到 $1 号场 $2。'],
    [/^Comment from the administrator: (.+)$/, '管理员的备注：$1'], [/^Warning sent to (.+?)\.( The booking is now on Court (\d+) at (\d\d:\d\d)\.)?$/, (m, who, moved, c, t) => '已向 ' + who + ' 发送警告。' + (moved ? '预约已改到 ' + c + ' 号场 ' + t + '。' : '')],
    [/^Confirmed warnings: (\d+)$/, '已确认的警告：$1'],
    [/^Warning #(\d+)$/, '警告 #$1'], [/^Your appeal: (.+)$/s, '你的申诉：$1'], [/^Your explanation: (.+)$/s, '你的解释：$1'],
    [/^Checking the QR code… (\d+) s$/, '正在核对二维码… $1 秒'],
    [/^Photo received \(report (\d+)\)(, sent with the demo venue location)?$/, (m, id, demo) => '照片已收到（上报 ' + id + '）' + (demo ? '，使用演示场地位置' : '')],
    [/^(.+) · Court (\d+) · (\d\d:\d\d)–(\d\d:\d\d) today\.( It now shows as booked on every open page\.)?$/,
      (m, place, c, from, to, ok) => place + ' ' + c + ' 号场，今天 ' + from + '–' + to + '。' + (ok ? '所有打开的页面上都已显示为已约。' : '')],
    [/^Booking confirmed: court (\d+) at (\d\d:\d\d) now shows as booked on every open page$/, '预约已确认：所有打开的页面上 $1 号场 $2 都显示为已预约'],
    [/^Sent to an administrator: (.+)$/, '已转交管理员：$1'], [/^Not confirmed: (.+)$/, '未确认：$1'], [/^Not accepted: (.+)$/, '未受理：$1'], [/^Reporting is paused until ([A-Z][a-z]{2} \d+, \d+:\d\d [AP]M)\.$/, '暂停上报，直到 $1。'],
  ];
  function zh(text) {
    const key = text.replace(/\s+/g, ' ').trim();
    if (!key) return null;
    // Keep the spaces around the text, so it still sits correctly next to links and icons.
    const wrap = (value) => text.match(/^\s*/)[0] + value + text.match(/\s*$/)[0];
    if (Object.hasOwn(ZH, key)) return wrap(ZH[key]);
    for (const [pattern, out] of ZH_PATTERNS) if (pattern.test(key)) return wrap(key.replace(pattern, out));
    return null;
  }
  function translate(root) {
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    for (let node = walker.nextNode(); node; node = walker.nextNode()) {
      const text = zh(node.data);
      if (text) node.data = text;
    }
    if (!root.querySelectorAll) return;
    for (const el of [root, ...root.querySelectorAll('[placeholder], [aria-label], [title]')]) {
      for (const attr of ['placeholder', 'aria-label', 'title']) {
        const text = el.getAttribute && el.getAttribute(attr) && zh(el.getAttribute(attr));
        if (text) el.setAttribute(attr, text);
      }
    }
  }
  const lang = stored('cw-lang') === 'zh' ? 'zh' : 'en';
  if (lang === 'zh') {
    document.documentElement.lang = 'zh-CN';
    translate(document.body);
    new MutationObserver((changes) => {
      for (const change of changes) {
        if (change.type === 'characterData') {
          const text = zh(change.target.data);
          if (text) change.target.data = text;
        }
        for (const node of change.addedNodes) {
          if (node.nodeType === Node.TEXT_NODE) {
            const text = zh(node.data);
            if (text) node.data = text;
          } else if (node.nodeType === Node.ELEMENT_NODE) {
            translate(node);
          }
        }
      }
    }).observe(document.body, { childList: true, subtree: true, characterData: true });
  }

  /** Footer with the language choice, added once per page. */
  function renderFooter() {
    if (document.querySelector('footer.site')) return;
    const footer = document.createElement('footer');
    footer.className = 'site';
    footer.innerHTML = '<span>CourtWatch NYC</span><span class="actions">'
      + '<label>Language <select id="langPick"><option value="en">English</option><option value="zh"'
        + (lang === 'zh' ? ' selected' : '') + '>中文</option></select></label></span>';
    document.body.appendChild(footer);
    footer.querySelector('#langPick').onchange = (event) => { store('cw-lang', event.target.value); location.reload(); };
  }

  /** A round profile picture, or the first letter of the name when there is none. */
  function avatar(name, avatarName, size = 32) {
    const style = 'width:' + size + 'px;height:' + size + 'px';
    if (avatarName) {
      return '<img class="avatar" style="' + style + '" alt="" src="/api/public/avatars/' + encodeURIComponent(avatarName) + '">';
    }
    const letter = (String(name || '?').trim()[0] || '?').toUpperCase();
    return '<span class="avatar" style="' + style + ';font-size:' + Math.round(size * 0.45) + 'px" aria-hidden="true">'
      + escape(letter) + '</span>';
  }

  /** Keyboard and screen-reader users can jump past the navigation, as on GOV.UK pages. */
  function addSkipLink() {
    const main = document.querySelector('main');
    if (!main || document.querySelector('.skip')) return;
    main.id = main.id || 'main';
    main.tabIndex = -1;
    document.body.insertAdjacentHTML('afterbegin', '<a class="skip" href="#' + main.id + '">Skip to main content</a>');
  }

  /**
   * A Show / Hide button inside every password field, so people can check what they typed. The field turns back
   * into a password field before the form is sent, so browsers keep treating it as one.
   */
  function addPasswordToggles() {
    for (const input of document.querySelectorAll('input[type="password"]')) {
      if (input.closest('.reveal')) continue; // a page may render its header again
      const wrap = document.createElement('span');
      wrap.className = 'reveal';
      input.replaceWith(wrap);
      const toggle = document.createElement('button');
      toggle.type = 'button';
      toggle.className = 'link';
      const set = (shown) => {
        input.type = shown ? 'text' : 'password';
        toggle.textContent = shown ? 'Hide' : 'Show';
        toggle.setAttribute('aria-label', (shown ? 'Hide' : 'Show') + ' password');
      };
      toggle.onclick = () => set(input.type === 'password');
      set(false);
      wrap.append(input, toggle);
      if (input.form) input.form.addEventListener('submit', () => set(false));
    }
  }

  let inboxLink = null;
  const pageTitle = document.title;

  /**
   * How much waits for an administrator: the total sits on the Admin link of every page and in the tab title, like an
   * unread count, and is refreshed every 30 seconds (every 10 on the admin page).
   */
  async function inbox() {
    const counts = await api('/api/admin/reports/inbox');
    if (inboxLink) {
      inboxLink.dataset.count = counts.total || '';
      inboxLink.setAttribute('aria-label', 'Admin' + (counts.total ? ', ' + counts.total + ' waiting' : ''));
    }
    document.title = (counts.total ? '(' + counts.total + ') ' : '') + pageTitle;
    return counts;
  }

  const PLAYER_PAGES = [['report.html', 'Report'], ['checkin.html', 'Check in'], ['warnings.html', 'Warnings']];

  async function renderHeader(current) {
    addSkipLink();
    addPasswordToggles();
    const header = document.querySelector('header');
    const user = await me();
    const links = [['index.html', 'Courts']];
    if (user.role === 'ADMIN') {
      links.push(['admin.html', 'Admin']);
    } else if (user.authenticated) {
      links.push(...PLAYER_PAGES);
    } else {
      links.push(['login.html', 'Sign in']);
    }
    header.innerHTML = '<a class="brand" href="index.html">CourtWatch NYC</a>';
    for (const [href, label] of links) {
      const a = document.createElement('a');
      a.href = href;
      a.textContent = label;
      if (href === current) a.setAttribute('aria-current', 'page');
      if (href === 'admin.html') inboxLink = a;
      header.appendChild(a);
    }
    if (user.role === 'ADMIN' && current !== 'admin.html') {
      const refresh = () => inbox().catch(() => {});
      refresh();
      setInterval(refresh, 30000);
    }
    if (user.authenticated) {
      const who = document.createElement('a');
      who.className = 'who';
      who.href = 'account.html';
      if (current === 'account.html') who.setAttribute('aria-current', 'page');
      who.title = 'Your account';
      who.innerHTML = avatar(user.displayName || user.fullName, user.avatarName, 26) + '<span>'
        + escape(user.displayName || user.fullName) + ' · ' + escape(user.permitNumber) + '</span>';
      header.appendChild(who);
      const out = document.createElement('button');
      out.className = 'link signout';
      out.textContent = 'Sign out';
      out.onclick = async () => {
        await api('/api/auth/logout', { method: 'POST' });
        location.href = 'index.html';
      };
      header.appendChild(out);
    }
    // Reporting, checking in, and warnings are a player's own; the page script never runs for an administrator.
    const playerPage = user.role === 'ADMIN' && PLAYER_PAGES.some(([href]) => href === current);
    if (playerPage) {
      document.querySelector('main').innerHTML = '<section class="panel"><h1>This page is for players</h1>'
        + '<p class="muted">Administrators manage bookings, warnings, and accounts on the Admin page.</p>'
        + '<div class="actions"><a class="button" href="admin.html">Go to Admin</a></div></section>';
    }
    const cfg = await config();
    if (cfg.demoMode && !document.querySelector('.demo-banner')) {
      const banner = document.createElement('div');
      banner.className = 'demo-banner';
      banner.textContent = 'Demo profile: synthetic test data and a test clock.';
      document.querySelector('main').prepend(banner);
    }
    renderFooter();
    return playerPage ? new Promise(() => {}) : user;
  }

  /** What a report's status means, in words a player understands; the badge color follows how it ended. */
  const STATUS = {
    PENDING_PROCESSING: ['Checking the photo', 'wait'], PENDING_REVIEW: ['Waiting for an administrator', 'wait'],
    CONFIRMED: ['Confirmed', 'good'], CONFLICT: ['Disputed', 'bad'], REJECTED: ['Not accepted', 'bad'],
    CANCELLED: ['Cancelled', 'off'], REVOKED: ['Revoked by an administrator', 'bad'], RESOLVED: ['Fixed by an administrator', 'good'],
  };
  function statusBadge(status) {
    const [text, tone] = STATUS[status] || [String(status).replaceAll('_', ' ').toLowerCase(), 'off'];
    return '<span class="badge ' + tone + '">' + escape(text) + '</span>';
  }

  async function requireSignIn() {
    const user = await me();
    if (!user.authenticated) location.href = 'login.html';
    return user;
  }

  function show(element, text, ok = true) {
    element.textContent = text;
    element.className = 'message show ' + (ok ? 'ok' : 'error');
  }

  /**
   * A failed form submission, shown the GOV.UK way: the message box lists each field the server rejected, linked to
   * the field, and each field gets its own message underneath. A field is found by its id or its data-field name.
   * Without field details this is the same as show(element, error.message, false).
   */
  function showErrors(form, element, error) {
    for (const old of form.querySelectorAll('.field-error')) old.remove();
    for (const input of form.querySelectorAll('[aria-invalid]')) input.removeAttribute('aria-invalid');
    const fields = Object.entries((error.data && error.data.fields) || {})
      .map(([name, text]) => [form.querySelector('#' + CSS.escape(name) + ', [data-field="' + name + '"]'), text])
      .filter(([input]) => input);
    if (!fields.length) return show(element, error.message, false);
    show(element, '', false);
    element.innerHTML = '<strong>There is a problem</strong><ul>' + fields.map(([input, text]) => {
      const label = form.querySelector('label[for="' + input.id + '"]');
      return '<li><a href="#' + input.id + '">' + escape(label ? label.textContent : input.id) + ': ' + escape(text) + '</a></li>';
    }).join('') + '</ul>';
    for (const [input, text] of fields) {
      input.setAttribute('aria-invalid', 'true');
      input.setAttribute('aria-describedby', input.id + '-error');
      (input.closest('.reveal') || input).insertAdjacentHTML('afterend',
        '<p class="field-error" id="' + input.id + '-error">' + escape(text) + '</p>');
    }
    element.tabIndex = -1;
    element.focus();
  }

  function escape(value) {
    return String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  }

  /**
   * Shows a small modal and resolves with the value of the button pressed (or '' when closed).
   * When the dialog has a text box, its action buttons wait for some text and resolve with that text instead.
   */
  function dialog(html, buttons) {
    return new Promise((resolve) => {
      const box = document.createElement('dialog');
      box.className = 'dialog';
      box.innerHTML = html + '<div class="actions">' + buttons.map(([value, label, cls]) =>
        '<button type="button" class="' + (cls || '') + '" value="' + value + '">' + escape(label) + '</button>').join('') + '</div>';
      const field = box.querySelector('textarea');
      if (field) {
        const actions = [...box.querySelectorAll('button')].filter((button) => button.value);
        const update = () => actions.forEach((button) => { button.disabled = !field.value.trim(); });
        field.addEventListener('input', update);
        update();
      }
      box.addEventListener('click', (event) => {
        if (event.target.tagName === 'BUTTON') box.close(event.target.value && field ? field.value.trim() : event.target.value);
      });
      box.addEventListener('close', () => { box.remove(); resolve(box.returnValue); });
      document.body.appendChild(box);
      box.showModal();
    });
  }

  /**
   * Asks before an action that cannot be undone or counts against someone; true only when the red button is pressed.
   * With a reason label it also asks why, and resolves with that text ('' when the person backs out).
   */
  async function confirmAction(title, text, yes, no = 'Cancel', reasonLabel = '') {
    const reason = reasonLabel ? '<label>' + escape(reasonLabel) + ' <textarea rows="2" maxlength="200" required></textarea></label>' : '';
    const choice = await dialog('<h2>' + escape(title) + '</h2><p>' + escape(text) + '</p>' + reason,
      [['yes', yes, 'danger'], ['', no, 'secondary']]);
    return reasonLabel ? choice : choice === 'yes';
  }

  const BLOCKED_HELP = 'Location is blocked for this site. Open the site settings (the icon to the left of the address) '
    + 'or your phone\'s browser settings, allow Location, and press the button again.';

  /**
   * Asks for the current position only after explaining why. The browser then offers its own choices
   * (allow this time, allow while visiting, or block). Nothing is tracked: one reading per button press.
   * In the demo profile the venue's own position can be used instead, and the result says so.
   */
  async function askLocation({ venue, purpose }) {
    const cfg = await config();
    const place = venue ? escape(venue.name) : 'the courts';
    const demo = cfg.demoMode && venue ? [['demo', 'Use the venue location (demo only)', 'secondary']] : [];
    let state = null;
    try {
      state = navigator.permissions ? (await navigator.permissions.query({ name: 'geolocation' })).state : null;
    } catch { /* Older browsers: just ask. */ }
    if (!window.isSecureContext || !navigator.geolocation) {
      const choice = demo.length ? await dialog('<h2>Location is not available here</h2><p>Browsers share location only on '
        + 'HTTPS pages or on this computer. You can continue with the demo venue location.</p>', [...demo, ['', 'Cancel', 'secondary']]) : '';
      if (choice === 'demo') return { latitude: venue.latitude, longitude: venue.longitude, demo: true };
      throw new Error('Location is not available on this page. Open the site over HTTPS to ' + purpose + '.');
    }
    if (state !== 'granted') {
      const blocked = state === 'denied';
      const choice = await dialog('<h2>' + (blocked ? 'Location is blocked' : 'Share your location this time?') + '</h2>'
        + (blocked ? '<p>' + escape(BLOCKED_HELP) + '</p>'
          : '<p>To ' + escape(purpose) + ', CourtWatch must check that you are at ' + place + '. Your location is read once, '
            + 'only now, and is not tracked.</p><p class="muted">Next, your browser asks. Choose <strong>Allow this time</strong> '
            + 'or <strong>Allow while visiting the site</strong>.</p>'),
        [['allow', blocked ? 'I allowed it, try again' : 'Continue'], ...demo, ['', 'Not now', 'secondary']]);
      if (choice === 'demo') return { latitude: venue.latitude, longitude: venue.longitude, demo: true };
      if (choice !== 'allow') {
        throw new Error('Your location is needed to ' + purpose + '. Press the button again when you are ready to allow it.');
      }
    }
    return new Promise((resolve, reject) => {
      navigator.geolocation.getCurrentPosition(
        (pos) => resolve({ latitude: pos.coords.latitude, longitude: pos.coords.longitude, demo: false }),
        (error) => reject(new Error(error.code === 1
          ? 'You did not allow location, so you cannot ' + purpose + ' this time. ' + BLOCKED_HELP
          : 'Your location could not be read. Try again in a moment, ideally outdoors.')),
        { enableHighAccuracy: true, timeout: 15000, maximumAge: 0 });
    });
  }

  /**
   * Lets the browser's password manager save the sign-in. Pages submit with fetch, so Chromium browsers
   * are told explicitly; others detect the form (name, autocomplete) and the navigation that follows.
   */
  async function rememberLogin(form) {
    if (!window.PasswordCredential) return;
    try {
      await navigator.credentials.store(new PasswordCredential(form));
    } catch { /* Saving a password is optional. */ }
  }

  /** Straight-line distance in miles. */
  function miles(from, to) {
    const rad = (d) => d * Math.PI / 180;
    const a = Math.sin(rad(to.latitude - from.latitude) / 2) ** 2
      + Math.cos(rad(from.latitude)) * Math.cos(rad(to.latitude)) * Math.sin(rad(to.longitude - from.longitude) / 2) ** 2;
    return 2 * 3958.8 * Math.asin(Math.min(1, Math.sqrt(a)));
  }

  /**
   * A clock that starts at the server's "now" (HH:MM, so the demo test clock counts) and keeps running while the
   * page is open; calling it gives minutes since midnight.
   */
  function serverClock(now) {
    const base = Number(now.slice(0, 2)) * 60 + Number(now.slice(3, 5));
    const at = Date.now();
    return () => base + Math.floor((Date.now() - at) / 60000);
  }

  /**
   * Phones keep a tab open for days and show it again without reloading, so a page built for one day ("Today",
   * past hours, today's sheet) reloads once the server's date has moved on: checked every minute and whenever
   * the page is shown again.
   */
  function reloadOnNewDay(today) {
    const check = async () => {
      const latest = await api('/api/public/config').catch(() => null);
      if (latest && latest.today !== today) location.reload();
    };
    setInterval(check, 60000);
    document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') check(); });
  }

  /** Closing time as an hour number; 23:59:59.999999 (until midnight) is 24. */
  function endHour(closes) {
    return closes.startsWith('23:59') ? 24 : Number(closes.slice(0, 2));
  }

  /** Shows a venue time for people: 24:00 for midnight. */
  function clock(time) {
    return endHour(time) === 24 && time.startsWith('23:59') ? '24:00' : time.slice(0, 5);
  }

  return { api, me, config, statusBadge, renderHeader, inbox, requireSignIn, show, showErrors, escape, avatar, dialog, confirmAction, askLocation, miles, rememberLogin, serverClock, reloadOnNewDay, endHour, clock };
})();
