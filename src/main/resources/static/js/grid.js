// Shared court grid for a venue page and the kiosk view: renders the public grid and keeps it
// current through Server-Sent Events. The server pushes a message after each committed change.
window.CourtGrid = (() => {
  let scrolled = false;
  const LABELS = { OBSERVED_BLANK: 'Available', CONFLICT: 'Conflict', UNKNOWN: 'Unknown' };

  function time(value) {
    return value ? new Date(value).toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit', timeZone: 'America/New_York' }) : '';
  }

  function render(grid, gridEl, clickable, now) {
    if (!grid.published) {
      gridEl.innerHTML = '<p class="muted">No sheet has been published for today yet. An administrator publishes each day\'s sheet.</p>';
      return;
    }
    const byKey = new Map(grid.cells.map((c) => [c.court + '|' + c.time, c]));
    // A live update redraws the grid; keep the keyboard on the cell it was on.
    const focused = gridEl.contains(document.activeElement) && document.activeElement.matches('button.cell');
    if (focused) remember(gridEl, document.activeElement);
    let html = '<table class="grid"><thead><tr><th scope="col">Time</th>';
    for (const court of grid.courts) html += '<th scope="col"><span class="court-word">Court </span>' + court + '</th>';
    html += '</tr></thead><tbody>';
    for (const hour of grid.hours) {
      html += '<tr id="t' + hour + '"><th scope="row">' + hour + '</th>';
      for (const court of grid.courts) {
        const cell = byKey.get(court + '|' + hour);
        // Not booked yet but a photo for it is being read: say so right away instead of a quiet Unknown.
        const checking = cell.pendingReports > 0 && (cell.state === 'UNKNOWN' || cell.state === 'OBSERVED_BLANK');
        const label = cell.state === 'CONFIRMED' ? (cell.playType === 'DOUBLES' ? 'Doubles' : 'Singles')
          : checking ? 'Checking photo' : LABELS[cell.state];
        const extra = [];
        if (cell.observedAt) extra.push('seen ' + time(cell.observedAt));
        if (cell.pendingReports && !checking) extra.push(cell.pendingReports + ' checking');
        if (cell.conflictingReports) extra.push(cell.conflictingReports + ' disputed');
        // A visible dash distinguishes missing reports from confirmed availability without filling every cell with text.
        const content = cell.state === 'UNKNOWN' && !extra.length && !checking
          ? '<span class="unknown-mark" aria-hidden="true">—</span><span class="sr-only">' + label + '</span>'
          : (checking ? '<span class="pulse" aria-hidden="true"></span>' : '') + label
            + (extra.length ? '<br><small>' + CW.escape(extra.join(' · ')) + '</small>' : '');
        html += '<td class="' + cell.state + (checking ? ' checking' : '') + '">' + (clickable
          ? '<button type="button" class="cell" tabindex="-1" data-court="' + court + '" data-time="' + hour + '" data-state="'
            + cell.state + '" title="' + (cell.state === 'UNKNOWN' && !checking ? 'No report yet does not mean available.' : label)
            + '" aria-label="Court ' + court + ' at ' + hour + ': ' + label + '">' + content + '</button>'
          : content) + '</td>';
      }
      html += '</tr>';
    }
    gridEl.innerHTML = html + '</tbody></table>';
    if (clickable) {
      const active = cellAt(gridEl, gridEl.dataset.active) || gridEl.querySelector('button.cell');
      remember(gridEl, active);
      if (focused) active.focus({ preventScroll: true });
    }
    // Arriving from a time on the court list (venue.html#t09:00): show that row once.
    const row = !scrolled && location.hash && document.getElementById(decodeURIComponent(location.hash.slice(1)));
    if (row) {
      row.scrollIntoView({ block: 'center' });
      row.classList.add('focus');
      scrolled = true;
    }
    // Otherwise the sheet opens at the current hour (the last hour that has started), inside its own scroll box.
    const hour = now && grid.hours.filter((h) => h <= now.slice(0, 5)).pop();
    const current = hour && document.getElementById('t' + hour);
    if (current) {
      current.classList.add('now');
      // Hours that are over fade back, so the eye goes to what is still to come.
      for (let row = current.previousElementSibling; row; row = row.previousElementSibling) row.classList.add('past');
      if (!scrolled) {
        const head = gridEl.querySelector('thead');
        gridEl.scrollTop += current.getBoundingClientRect().top - gridEl.getBoundingClientRect().top - (head ? head.offsetHeight : 0) - 4;
        scrolled = true;
      }
    }
  }

  function cellAt(gridEl, key) {
    const [court, hour] = (key || '').split('|');
    return key ? gridEl.querySelector('button.cell[data-court="' + court + '"][data-time="' + hour + '"]') : null;
  }

  /** The one cell the Tab key lands on, kept across redraws. */
  function remember(gridEl, cell) {
    for (const other of gridEl.querySelectorAll('button.cell[tabindex="0"]')) other.tabIndex = -1;
    cell.tabIndex = 0;
    gridEl.dataset.active = cell.dataset.court + '|' + cell.dataset.time;
  }

  /**
   * The grid is one stop for the Tab key; arrow keys, Home, and End move between slots (the WAI-ARIA grid pattern),
   * so a keyboard user does not tab through a hundred buttons.
   */
  function enableKeyboard(gridEl) {
    gridEl.addEventListener('focusin', (event) => { if (event.target.matches('button.cell')) remember(gridEl, event.target); });
    gridEl.addEventListener('keydown', (event) => {
      const cell = event.target.closest('button.cell');
      const moves = { ArrowUp: [-1, 0], ArrowDown: [1, 0], ArrowLeft: [0, -1], ArrowRight: [0, 1] };
      if (!cell || !(event.key in moves || event.key === 'Home' || event.key === 'End')) return;
      const rows = [...gridEl.querySelectorAll('tbody tr')].map((tr) => [...tr.querySelectorAll('button.cell')]);
      let row = rows.findIndex((r) => r.includes(cell));
      let col = rows[row].indexOf(cell);
      if (event.key === 'Home') col = 0;
      else if (event.key === 'End') col = rows[row].length - 1;
      else {
        row = Math.min(rows.length - 1, Math.max(0, row + moves[event.key][0]));
        col = Math.min(rows[row].length - 1, Math.max(0, col + moves[event.key][1]));
      }
      event.preventDefault();
      remember(gridEl, rows[row][col]);
      rows[row][col].focus();
    });
  }

  /**
   * Loads venue()'s grid for date() now and on every server push, then calls onLoad(grid); returns a function that
   * reloads it (the kiosk calls it when the day changes, the report page when another venue is chosen). now() gives the
   * server's clock time, so the current hour is marked and the sheet opens there.
   */
  function mount({ gridEl, statusEl, venue, date, now = () => null, clickable = false, onLoad = () => {} }) {
    if (clickable) enableKeyboard(gridEl);
    let stream;
    let loadSequence = 0;
    const load = async () => {
      const request = ++loadSequence;
      const grid = await CW.api('/api/public/venues/' + encodeURIComponent(venue()) + '/schedules/' + date());
      if (request !== loadSequence) return;
      render(grid, gridEl, clickable, now());
      onLoad(grid);
    };
    const subscribe = () => {
      if (stream) stream.close();
      stream = new EventSource('/api/public/schedules/' + date() + '/stream');
      stream.addEventListener('open', () => { statusEl.textContent = 'Live updates on'; });
      stream.addEventListener('schedule', () => load());
      stream.addEventListener('error', () => { statusEl.textContent = 'Reconnecting…'; });
    };
    const refresh = () => load().then(subscribe);
    refresh().catch((e) => { statusEl.textContent = e.message; });
    return refresh;
  }

  return { mount };
})();
