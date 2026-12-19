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

  /** Footer, added once per page. */
  function renderFooter() {
    if (document.querySelector('footer.site')) return;
    const footer = document.createElement('footer');
    footer.className = 'site';
    footer.innerHTML = '<span>CourtWatch NYC</span>';
    document.body.appendChild(footer);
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
