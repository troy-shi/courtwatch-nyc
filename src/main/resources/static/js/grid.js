// Shared court grid for a venue page and the kiosk view: renders the public grid and keeps it
// current through Server-Sent Events. The server pushes a message after each committed change.
window.CourtGrid = (() => {
  let scrolled = false;
  const LABELS = { OBSERVED_BLANK: 'Available', CONFLICT: 'Conflict', UNKNOWN: 'Unknown' };

  function time(value) {
    return value ? new Date(value).toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' }) : '';
  }

  function render(grid, gridEl, clickable) {
    if (!grid.published) {
      gridEl.innerHTML = '<p class="muted">No sheet has been published for this date.</p>';
      return;
    }
    const byKey = new Map(grid.cells.map((c) => [c.court + '|' + c.time, c]));
    let html = '<table class="grid"><thead><tr><th scope="col">Time</th>';
    for (const court of grid.courts) html += '<th scope="col">Court ' + court + '</th>';
    html += '</tr></thead><tbody>';
    for (const hour of grid.hours) {
      html += '<tr id="t' + hour + '"><th scope="row">' + hour + '</th>';
      for (const court of grid.courts) {
        const cell = byKey.get(court + '|' + hour);
        const label = cell.state === 'CONFIRMED' ? (cell.playType === 'DOUBLES' ? 'Doubles' : 'Singles') : LABELS[cell.state];
        const extra = [];
        if (cell.observedAt) extra.push('seen ' + time(cell.observedAt));
        if (cell.pendingReports) extra.push(cell.pendingReports + ' checking');
        if (cell.conflictingReports) extra.push(cell.conflictingReports + ' disputed');
        const content = label + (extra.length ? '<br><small>' + CW.escape(extra.join(' · ')) + '</small>' : '');
        html += '<td class="' + cell.state + '">' + (clickable
          ? '<button type="button" class="cell" data-court="' + court + '" data-time="' + hour + '" data-state="'
            + cell.state + '" aria-label="Court ' + court + ' at ' + hour + ': ' + label + '">' + content + '</button>'
          : content) + '</td>';
      }
      html += '</tr>';
    }
    gridEl.innerHTML = html + '</tbody></table>';
    // Arriving from a time on the court list (venue.html#t09:00): show that row once.
    const row = !scrolled && location.hash && document.getElementById(decodeURIComponent(location.hash.slice(1)));
    if (row) {
      row.scrollIntoView({ block: 'center' });
      row.classList.add('focus');
      scrolled = true;
    }
  }

  /** Loads one venue's grid for date() now and on every server push; returns a function to switch dates. */
  function mount({ gridEl, statusEl, venue, date, clickable = false }) {
    let stream;
    const load = async () => render(await CW.api('/api/public/venues/' + encodeURIComponent(venue) + '/schedules/'
      + date()), gridEl, clickable);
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
