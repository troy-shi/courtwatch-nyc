// The player's next steps, refreshed from the same APIs as Report, Check in, and Warnings.
window.MyDay = (() => {
  const minutes = (time) => Number(time.slice(0, 2)) * 60 + Number(time.slice(3, 5));
  const hhmm = (m) => String(Math.floor(m / 60)).padStart(2, '0') + ':' + String(m % 60).padStart(2, '0');
  const label = (text, tag = 'span', className = '') => {
    const element = document.createElement(tag);
    element.className = className;
    element.textContent = text;
    return element;
  };
  const link = (text, href) => Object.assign(label(text, 'a'), { href });

  function sessionItem(s, now) {
    const start = minutes(s.startTime);
    const end = start + s.durationHours * 60;
    const item = document.createElement('li');
    const head = label('', 'div', 'item-head');
    head.append(label(s.venueName, 'strong'));
    const state = s.checkedIn ? 'Checked in' : now >= end ? 'Session ended'
      : !s.attendanceTracked ? 'No check-in needed' : now >= start ? 'Check-in open' : 'Upcoming';
    head.append(label(state, 'span', 'badge' + (state === 'Check-in open' ? ' good' : '')));
    const details = label('', 'p', 'muted');
    details.append(label('Court ' + s.court), ' · ', label(s.startTime.slice(0, 5) + '–' + hhmm(end)), ' · ',
      label(s.playType === 'SINGLES' ? 'Singles' : 'Doubles'));
    item.append(head, details);
    if (s.sheetMismatch) item.append(label('Your booking changed. Review the court and time before you play.', 'p', 'task-alert'));
    if (s.attendanceTracked && !s.checkedIn && now < start) {
      const next = label('', 'p', 'muted');
      next.append(label('Check-in opens at'), ' ', label(s.startTime.slice(0, 5)));
      item.append(next);
    }
    item.append(link(s.sheetMismatch ? 'Review booking' : state === 'Check-in open' ? 'Check in here' : "Today's sessions", 'checkin.html'));
    return item;
  }

  function reportItem(r) {
    const item = document.createElement('li');
    const head = label('', 'div', 'item-head');
    head.append(label(r.venueName, 'strong'));
    const badge = document.createElement('span');
    badge.innerHTML = CW.statusBadge(r.status);
    head.append(badge);
    const details = label('', 'p', 'muted');
    details.append(label('Court ' + r.court), ' · ', label(r.startTime.slice(0, 5)), ' · ',
      label(r.source === 'SHEET_CHECK' ? 'Sheet check' : 'My booking'));
    item.append(head, details);
    if (r.reason) item.append(label(r.reason, 'p', 'reason'));
    item.append(link('View report', 'report.html#r' + r.id));
    return item;
  }

  function mount() {
    const panel = document.getElementById('todayTasks');
    const list = document.getElementById('todayTasksList');
    const status = document.getElementById('todayTasksStatus');
    const retry = document.getElementById('retryTasks');
    panel.hidden = false;
    let loading = false;
    async function load() {
      if (loading) return;
      loading = true;
      retry.hidden = true;
      try {
        const [cfg, sessions, reports, warningData] = await Promise.all([
          CW.api('/api/public/config'), CW.api('/api/sessions/mine'), CW.api('/api/reports/mine'), CW.api('/api/warnings/mine')
        ]);
        const now = minutes(cfg.now);
        const fragment = document.createDocumentFragment();
        // Ongoing and upcoming sessions come first; completed sessions remain available below.
        const ordered = [...sessions].sort((a, b) =>
          Number(now >= minutes(a.startTime) + a.durationHours * 60) - Number(now >= minutes(b.startTime) + b.durationHours * 60)
          || a.startTime.localeCompare(b.startTime));
        for (const session of ordered) fragment.append(sessionItem(session, now));
        const outstanding = reports.filter((r) => r.date === cfg.today && !['CONFIRMED', 'CANCELLED'].includes(r.status));
        for (const report of outstanding) fragment.append(reportItem(report));
        if (!sessions.length && !outstanding.length) {
          const empty = document.createElement('li');
          empty.append(label('No sessions or reports today.', 'p', 'muted'), link('Report a booking', 'report.html'));
          fragment.append(empty);
        }
        // Only warnings the player can still act on, or that are still being decided; final decisions need nothing.
        const has = (test) => warningData.warnings.some(test);
        const warningNote = warningData.reportingPausedUntil ? 'Reporting is paused. Review your warnings for details.'
          : has((w) => w.status === 'PENDING') ? 'A warning is waiting for your explanation.'
          : has((w) => w.status === 'CONFIRMED' && !w.appealedAt) ? 'You have a warning you can still appeal once.'
          : has((w) => w.status === 'EXPLAINED' || w.status === 'APPEALED') ? 'An administrator is reviewing your warning or appeal.'
          : null;
        if (warningNote) {
          const warning = document.createElement('li');
          warning.append(label(warningNote, 'p', 'task-alert'), link('Review warnings', 'warnings.html'));
          fragment.append(warning);
        }
        list.replaceChildren(fragment);
        status.textContent = '';
        status.hidden = true;
      } catch (error) {
        // Never leave old check-in guidance looking current after a failed refresh.
        list.replaceChildren();
        status.textContent = error.message;
        status.hidden = false;
        retry.hidden = false;
      } finally {
        loading = false;
      }
    }
    retry.onclick = load;
    load();
    setInterval(() => { if (!document.hidden) load(); }, 30000);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) load(); });
  }
  return { mount };
})();
