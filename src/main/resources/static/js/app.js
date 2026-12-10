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
  function me() {
    if (!mePromise) mePromise = api('/api/auth/me');
    return mePromise;
  }

  let configPromise;
  function config() {
    if (!configPromise) configPromise = api('/api/public/config');
    return configPromise;
  }

  // Per-viewer display choices (design version and language). Browser storage may be blocked; the defaults then apply.
  function stored(key) { try { return localStorage.getItem(key); } catch { return null; } }
  function store(key, value) { try { localStorage.setItem(key, value); } catch { /* choice just isn't remembered */ } }

  const DESIGNS = [['court', 'Night Court'], ['clean', 'Clean'], ['clay', 'Clay'], ['grass', 'Grass'], ['editorial', 'Editorial']];
  const designParam = new URLSearchParams(location.search).get('design');
  if (DESIGNS.some(([key]) => key === designParam)) store('cw-design', designParam);
  function applyDesign(key) {
    if (key && key !== 'court') document.documentElement.dataset.design = key;
    else delete document.documentElement.dataset.design;
  }
  applyDesign(stored('cw-design'));

  // Chinese is an optional reading aid: English stays the source text, and in Chinese mode text nodes and a few
  // attributes are swapped for the entries below as pages render. Anything without an entry stays in English.
  const ZH = {
    'Courts': '场地', 'Report': '上报', 'Check in': '签到', 'Warnings': '警告', 'Admin': '管理', 'Sign in': '登录',
    'Activate permit': '激活许可证', 'Sign out': '退出', 'Your account': '我的账户', 'Design': '设计', 'Language': '语言',
    'Demo profile: synthetic test data and a test clock.': '演示模式：虚构的测试数据和可调的测试时钟。',
    'Find a court.': '找一个场地。',
    'Back to welcome': '返回欢迎页',
    "NYC permit courts and what their paper sheets say. Bookings are confirmed from players' photos of the sheet.":
      '纽约需要许可证的网球场，以及纸质签到表上的记录。预约由球员拍下的签到表照片来确认。',
    'Search by park or address': '按公园或地址搜索', 'Search courts': '搜索场地', 'Use my location': '使用我的位置',
    "Only today's sheet is shown: these courts are booked on the day, at the courts.": '只显示今天的签到表：这些球场只能当天在现场预约。',
    'Booked': '已预约', 'Seen free by an administrator': '管理员看到是空的', 'No report yet (not necessarily free)': '还没人上报（不一定空）',
    'What the bars mean': '颜色条的含义', 'Loading…': '加载中…', 'No sheet published for today yet.': '今天的签到表还没有发布。',
    'No more hours today.': '今天已经没有剩余时段。', 'All booked': '已约满', 'No reports': '没人上报', 'Permit required': '需要许可证',
    'Open the court sheet': '查看场地表', 'No courts match.': '没有符合的场地。', 'Sorted by distance from you.': '已按离你的距离排序。',
    'How it works': '使用步骤', 'Activate your permit': '激活你的许可证',
    'Use your own NYC Parks permit number, the name you write on the sheet, and your email.': '填写你自己的纽约公园许可证号、你在签到表上写的名字和邮箱。',
    'Activate a permit': '去激活', 'Sign the paper sheet': '在纸质签到表上签名',
    'At the courts, write your name and permit number on the sheet, as you always do.': '到了球场，像平常一样在签到表上写下名字和许可证号。',
    'Report it with a photo': '拍照上报',
    'Inside the court area, get a 3-character on-site code, write it next to your signature and send a photo of your row. If the photo matches, the booking is confirmed; otherwise an administrator checks it.':
      '在球场范围内领取一个 3 位现场码，写在签名旁边，然后拍下你那一行发送。照片对得上就自动确认，否则由管理员核对。',
    'Report a booking': '上报预约', 'Check in when you play': '开打时签到',
    'After the start time, check in from the courts. A missed check-in creates a warning that an administrator reviews.':
      '开场后在球场签到。没有签到会产生一条警告，由管理员审核。',
    'Open on your phone': '在手机上打开',
    "Scan the code with your phone's camera. On a local demo, the phone must be on the same Wi-Fi.": '用手机相机扫描二维码。本地演示时，手机需要和电脑连同一个 Wi-Fi。',
    'Court sheet': '场地表', 'Live updates on': '实时更新中', 'Reconnecting…': '正在重新连接…',
    'Select a slot to report it or to see who booked it. With a keyboard, the arrow keys move between slots.':
      '点一个时段可以上报，或查看是谁预约的。用键盘时，方向键可以在时段之间移动。',
    'Confirmed booking': '已确认的预约', 'Available (seen blank)': '空闲（管理员看到是空的）', 'Conflict': '冲突', 'Unknown (no report yet)': '未知（还没人上报）',
    'Open the kiosk view': '打开展示屏视图', 'Time': '时间', 'Available': '空闲', 'Unknown': '未知', 'Singles': '单打', 'Doubles': '双打',
    'NYC Parks permit required': '需要纽约公园许可证',
    'Confirmed bookings come from players\' photos of the paper sheet. "Available" means an administrator saw the row blank; a slot without any report is unknown, not free.':
      '已确认的预约来自球员拍的签到表照片。"空闲"表示管理员看到这一行是空的；没有任何上报的时段是"未知"，不代表空闲。',
    'Report it': '去上报',
    'This booking was just cancelled.': '这个预约刚刚被取消了。', 'Sign in to see the names written on the sheet.': '登录后可以看到签到表上写的名字。',
    "No sheet has been published for today yet. An administrator publishes each day's sheet.": '今天的签到表还没有发布。签到表由管理员每天发布。',
    'Publish this sheet': '发布今天的签到表', 'Directions ↗': '路线 ↗', 'Got it': '知道了', 'Close': '关闭',
    'Report your sheet entry': '上报你的签到记录', 'Court and time': '场地和时间', 'Players': '球员', 'On-site code': '现场码', 'Photo': '照片',
    'Court': '场号', 'Start time': '开始时间', 'Play type': '打法', 'Length': '时长', '1 hour': '1 小时', '2 hours': '2 小时',
    'Singles (2 players, 1 hour)': '单打（2 人，1 小时）', 'Doubles or group (4–8 players)': '双打或多人（4–8 人）',
    'Your name': '你的名字', 'Permit number': '许可证号', 'Add a player': '添加球员', 'Remove the last player': '删除最后一位球员',
    'Get on-site code': '领取现场码', 'Send report': '发送上报', 'My reports': '我的上报',
    'Photo of your sheet entry, with the code next to your name: take one now or choose one you just took': '你那一行签到记录的照片，现场码写在名字旁边：可以现在拍，也可以从相册选刚拍的',
    'Get a code while you stand at the courts. It works once, for this court and time, for 10 minutes.': '站在球场范围内时领取。只能用一次，只对这个场号和时间有效，10 分钟内有效。',
    'Use a synthetic test photo instead': '改用合成测试照片',
    'You have no confirmed session today. Signed the paper sheet?': '你今天没有已确认的场次。已经在纸质表上签名了？',
    'Report your booking': '先上报预约', 'first; check-in opens here once it is confirmed and the start time has passed.': '；预约确认并且到了开始时间后，就可以在这里签到。',
    'No warnings. A warning appears here only if you miss a check-in or an administrator rejects a report as suspected false, and it counts only after an administrator confirms it.':
      '没有警告。只有错过签到，或者管理员认定某条上报疑似虚假时，才会出现警告，并且要管理员确认后才算数。',
    'Warnings start as pending. Only warnings an administrator confirms count against you. Three confirmed warnings pause reporting for seven days after the latest one.':
      '警告一开始是待处理。只有管理员确认的警告才算数。确认的警告满 3 条后，从最近一条起 7 天内不能上报。',
    'Check in with your location after your session starts and before it ends.': '在场次开始后、结束前，用你的位置签到。',
    "Today's sessions": '今天的场次', 'My warnings': '我的警告', 'My account': '我的账户',
    'Permit number or email': '许可证号或邮箱', 'Password': '密码', 'First time here?': '第一次来？',
    'Administration': '管理', 'Check in here': '在这里签到', '← All courts': '← 所有场地', 'Report a booking here': '在这里上报预约',
    "Today's sheet for these courts has not been published yet, so reports cannot be sent.": '今天这个场地的签到表还没有发布，暂时不能上报。', 'This session has ended.': '这个场次已经结束。', 'Add to calendar': '加到日历',
    'Cannot reach CourtWatch right now. Check your connection and try again.': '现在连不上 CourtWatch。请检查网络后再试。',
    'Your sign-in has ended. Please sign in again.': '登录已失效，请重新登录。',
    'Check that your name, permit number, and the code are sharp and readable before you send.': '发送前确认照片里你的名字、许可证号和现场码都清楚可读。',
    'Appeal this warning (once): why should it not count?': '申诉这条警告（只能一次）：为什么它不应该算数？', 'Send appeal': '提交申诉',
    'Your appeal is waiting for an administrator. Until then the warning still counts.': '你的申诉正在等管理员处理，处理前这条警告仍然算数。',
    'Your appeal has been decided. This decision is final.': '申诉已经处理，这是最终决定。',
    'Appeal sent to an administrator.': '申诉已提交给管理员。', 'Explanation sent to an administrator.': '解释已提交给管理员。',
    'Send explanation': '提交解释', 'Explain what happened': '说明发生了什么',
    'Show': '显示', 'Hide': '隐藏', 'Show password': '显示密码', 'Hide password': '隐藏密码', 'Skip to main content': '跳到正文',
    'Page not found': '找不到这个页面', 'Find a court': '找场地',
    'There is no page at this address. It may have moved, or the link may have a typo.': '这个地址没有页面。可能已经移动，或者链接有错字。',
    'Cancel this booking?': '取消这个预约？', 'Cancel booking': '取消预约', 'Keep it': '保留', 'Booking cancelled.': '预约已取消。',
    'The court slot becomes free for others, and the other players are emailed your reason. Cancelling before the start never counts as a warning.':
      '这个时段会空出来给别人，同场的其他球员会收到邮件，看到你写的理由。开场前取消不会记警告。',
    'Reason (for example: rain, injury)': '理由（例如：下雨、受伤）', 'Write a short reason for cancelling.': '请写一句取消的理由。',
    'Checking your photo': '正在核对你的照片', 'Sending the photo': '正在上传照片', 'The photo you sent': '你上传的照片',
    'Reading your line: names, permit number, court, time and code': '正在读取你那一行：名字、permit 号、场地、时间和现场码',
    'Booking confirmed or sent to an administrator': '确认预约，或转交管理员', 'Booking confirmed': '预约已确认',
    'Your line matched: names, permit number, court, time and code': '你那一行全部对上：名字、permit 号、场地、时间和现场码',
    'Photo checked': '照片已核对', 'An administrator will check it': '管理员会核对', 'Not confirmed': '未确认',
    'You get an email when it is decided.': '处理结果会发邮件通知你。', 'Checking photo': '核对照片中', 'Checking photo (a report is being checked)': '核对照片中（有人的上报正在核对）',
    'Still checking. The result will appear under My reports.': '还在核对，结果会显示在"我的上报"里。',
  };
  const WEEKDAY_ZH = { Mon: '周一', Tues: '周二', Wednes: '周三', Thurs: '周四', Fri: '周五', Satur: '周六', Sun: '周日' };
  const ZH_PATTERNS = [
    [/^(\d+) of (\d+) booked$/, '已约 $1/$2'], [/^(\d+)\/(\d+) booked$/, '已约 $1/$2'],
    [/^(\d\d:\d\d): (\d+) of (\d+) courts booked(, (\d+) seen free)?$/, (m, t, b, c, x, f) => t + '：' + c + ' 片中已约 ' + b + ' 片' + (f ? '，' + f + ' 片看到空着' : '')], [/^(\d+) courts$/, '$1 片场地'], [/^([\d.]+) mi away$/, '距离 $1 英里'],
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
    [/^Court (\d+) at (\d\d:\d\d) already has a confirmed booking\. If you signed this row too, your report is kept for an administrator to check\.$/,
      '$1 号场 $2 已有确认的预约。如果你也在这一行签了名，你的上报会保留给管理员核对。'],
    [/^Court (\d+) at (\d\d:\d\d) is marked as a conflict; an administrator is checking it\.$/, '$1 号场 $2 有冲突，管理员正在核对。'],
    [/^Another player's report for Court (\d+) at (\d\d:\d\d) is being checked\.$/, '另一位球员对 $1 号场 $2 的上报正在核对中。'],
    [/^Court (\d+) at (\d\d:\d\d) was last seen blank on the sheet\.$/, '$1 号场 $2 上次看到签到表上是空的。'],
    [/^(\d\d:\d\d) \(ended\)$/, '$1（已结束）'],
    [/^Confirmed warnings: (\d+)$/, '已确认的警告：$1'],
    [/^A background worker is reading the sheet… (\d+) s$/, '后台正在读取签到表… $1 秒'], [/^Checked in (\d+) s\.$/, '用时 $1 秒。'],
    [/^Photo received \(report (\d+)\)(, sent with the demo venue location)?$/, (m, id, demo) => '照片已收到（上报 ' + id + '）' + (demo ? '，使用演示场地位置' : '')],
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

  /** Footer with the design and language choices, added once per page. */
  function renderFooter() {
    if (document.querySelector('footer.site')) return;
    const footer = document.createElement('footer');
    footer.className = 'site';
    const current = document.documentElement.dataset.design || 'court';
    footer.innerHTML = '<span>CourtWatch NYC</span><span class="actions">'
      + '<label>Design <select id="designPick">' + DESIGNS.map(([key, name]) => '<option value="' + key + '"'
        + (key === current ? ' selected' : '') + '>' + name + '</option>').join('') + '</select></label>'
      + '<label>Language <select id="langPick"><option value="en">English</option><option value="zh"'
        + (lang === 'zh' ? ' selected' : '') + '>中文</option></select></label></span>';
    document.body.appendChild(footer);
    footer.querySelector('#designPick').onchange = (event) => { store('cw-design', event.target.value); applyDesign(event.target.value); };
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

  async function renderHeader(current) {
    addSkipLink();
    addPasswordToggles();
    const header = document.querySelector('header');
    const user = await me();
    const links = [['index.html', 'Courts']];
    if (user.authenticated) {
      links.push(['report.html', 'Report'], ['checkin.html', 'Check in'], ['warnings.html', 'Warnings']);
      if (user.role === 'ADMIN') links.push(['admin.html', 'Admin']);
    } else {
      links.push(['login.html', 'Sign in'], ['register.html', 'Activate permit']);
    }
    header.innerHTML = '<a class="brand" href="index.html">CourtWatch NYC</a>';
    for (const [href, label] of links) {
      const a = document.createElement('a');
      a.href = href;
      a.textContent = label;
      if (href === current) a.setAttribute('aria-current', 'page');
      header.appendChild(a);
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
      out.className = 'link';
      out.textContent = 'Sign out';
      out.onclick = async () => {
        await api('/api/auth/logout', { method: 'POST' });
        location.href = 'index.html';
      };
      header.appendChild(out);
    }
    const cfg = await config();
    if (cfg.demoMode && !document.querySelector('.demo-banner')) {
      const banner = document.createElement('div');
      banner.className = 'demo-banner';
      banner.textContent = 'Demo profile: synthetic test data and a test clock.';
      document.querySelector('main').prepend(banner);
    }
    renderFooter();
    return user;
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

  return { api, config, renderHeader, requireSignIn, show, showErrors, escape, avatar, dialog, confirmAction, askLocation, miles, rememberLogin, serverClock, reloadOnNewDay, endHour, clock };
})();
