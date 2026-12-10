// Demo-only helper: draws a fake sheet with the player's row and today's QR code for the venue, like a photo of
// the real sheet. It never uses a real sheet or person.
const SyntheticPhoto = (() => {
  /** Today's sheet QR code as its dark modules, drawn as squares (an SVG image could taint the canvas in some browsers). */
  async function qrModules(venue) {
    const response = await fetch('/api/reports/demo-sheet-qr.svg?venue=' + encodeURIComponent(venue), { credentials: 'same-origin' });
    if (!response.ok) throw new Error("Could not load today's sheet QR code.");
    const svg = await response.text();
    const size = Number(svg.match(/viewBox="0 0 (\d+)/)[1]);
    return { size, cells: [...svg.matchAll(/M(\d+) (\d+)h1/g)].map((m) => [Number(m[1]), Number(m[2])]) };
  }

  async function create({ venue, name, permit, court, time }) {
    const qr = await qrModules(venue);
    const canvas = document.createElement('canvas');
    canvas.width = 640;
    canvas.height = 480;
    const g = canvas.getContext('2d');
    g.fillStyle = '#fbfaf3';
    g.fillRect(0, 0, canvas.width, canvas.height);
    g.strokeStyle = '#9aa59f';
    for (let y = 40; y < 240; y += 40) { g.beginPath(); g.moveTo(0, y); g.lineTo(640, y); g.stroke(); }
    g.fillStyle = '#1d2a6b';
    g.font = '22px "Comic Sans MS", cursive';
    g.fillText('Court ' + court + '   ' + time, 16, 30);
    g.fillText(name + '   #' + permit, 16, 72);
    // The day's QR code, printed at the bottom of the sheet.
    const unit = Math.floor(210 / qr.size);
    g.fillStyle = '#fff';
    g.fillRect(16, 250, unit * qr.size, unit * qr.size);
    g.fillStyle = '#000';
    for (const [x, y] of qr.cells) g.fillRect(16 + x * unit, 250 + y * unit, unit, unit);
    g.fillStyle = '#a33a22';
    g.font = '14px system-ui';
    g.fillText('SYNTHETIC TEST PHOTO', 250, 450);

    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'));
    return new File([blob], 'synthetic-sheet.png', { type: 'image/png' });
  }

  return { create };
})();
