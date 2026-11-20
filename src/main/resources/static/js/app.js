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
    const response = await fetch(path, { method, headers, body, credentials: 'same-origin' });
    const text = await response.text();
    let data = null;
    if (text) {
      try { data = JSON.parse(text); } catch { data = { message: text }; }
    }
    if (!response.ok) {
      const error = new Error((data && data.message) || response.statusText || 'Request failed');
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

  async function renderHeader(current) {
    const header = document.querySelector('header');
    const user = await me();
    const links = [['index.html', 'Courts']];
    if (user.authenticated) {
      links.push(['report.html', 'Report'], ['checkin.html', 'Check in'], ['warnings.html', 'Warnings']);
      if (user.role === 'ADMIN') links.push(['admin.html', 'Admin']);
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
    } else {
      for (const [href, label] of [['login.html', 'Sign in'], ['register.html', 'Activate permit']]) {
        const a = document.createElement('a');
        a.href = href;
        a.textContent = label;
        if (href === current) a.setAttribute('aria-current', 'page');
        header.appendChild(a);
      }
    }
    const cfg = await config();
    if (cfg.demoMode && !document.querySelector('.demo-banner')) {
      const banner = document.createElement('div');
      banner.className = 'demo-banner';
      banner.textContent = 'Demo profile: synthetic test data and a test clock.';
      document.querySelector('main').prepend(banner);
    }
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

  function escape(value) {
    return String(value ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  }

  /** Shows a small modal and resolves with the value of the button pressed (or '' when closed). */
  function dialog(html, buttons) {
    return new Promise((resolve) => {
      const box = document.createElement('dialog');
      box.className = 'dialog';
      box.innerHTML = html + '<div class="actions">' + buttons.map(([value, label, cls]) =>
        '<button type="button" class="' + (cls || '') + '" value="' + value + '">' + escape(label) + '</button>').join('') + '</div>';
      box.addEventListener('click', (event) => {
        if (event.target.tagName === 'BUTTON') box.close(event.target.value);
      });
      box.addEventListener('close', () => { box.remove(); resolve(box.returnValue); });
      document.body.appendChild(box);
      box.showModal();
    });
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

  return { api, me, config, renderHeader, requireSignIn, show, escape, avatar, dialog, askLocation, miles, rememberLogin };
})();
