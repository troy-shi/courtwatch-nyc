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

  async function renderHeader(current) {
    const header = document.querySelector('header');
    const user = await me();
    const links = [['index.html', 'Schedule']];
    if (user.authenticated) {
      links.push(['report.html', 'Report'], ['checkin.html', 'Check in'], ['warnings.html', 'Warnings'],
        ['account.html', 'Account']);
      if (user.role === 'ADMIN') links.push(['admin.html', 'Admin']);
    }
    header.innerHTML = '<span class="brand">CourtWatch NYC</span>';
    for (const [href, label] of links) {
      const a = document.createElement('a');
      a.href = href;
      a.textContent = label;
      if (href === current) a.setAttribute('aria-current', 'page');
      header.appendChild(a);
    }
    if (user.authenticated) {
      const who = document.createElement('span');
      who.className = 'who';
      who.textContent = user.fullName + ' · ' + user.permitNumber;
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
      for (const [href, label] of [['login.html', 'Sign in'], ['register.html', 'Register']]) {
        const a = document.createElement('a');
        a.href = href;
        a.textContent = label;
        header.appendChild(a);
      }
    }
    const cfg = await config();
    if (cfg.demoMode && !document.querySelector('.demo-banner')) {
      const banner = document.createElement('div');
      banner.className = 'demo-banner';
      banner.textContent = 'Demo profile: synthetic test data, test clock, and configurable venue area.';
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

  // Real location if the browser allows it; the demo profile can fall back to the configured venue.
  async function currentLocation({ preferDemo = false } = {}) {
    const cfg = await config();
    if (preferDemo && cfg.demoVenue) return cfg.demoVenue;
    if (!navigator.geolocation) {
      if (cfg.demoVenue) return cfg.demoVenue;
      throw new Error('This browser cannot share location.');
    }
    return new Promise((resolve, reject) => {
      navigator.geolocation.getCurrentPosition(
        (pos) => resolve({ latitude: pos.coords.latitude, longitude: pos.coords.longitude }),
        () => (cfg.demoVenue ? resolve(cfg.demoVenue) : reject(new Error('Location permission is needed.'))),
        { enableHighAccuracy: true, timeout: 10000 });
    });
  }

  return { api, me, config, renderHeader, requireSignIn, show, escape, currentLocation };
})();
