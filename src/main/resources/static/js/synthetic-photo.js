// Demo-only helper: draws a fake sheet row and embeds its text in a PNG tEXt chunk that the
// server's demo text-recognition engine reads. It never uses a real sheet or person.
const SyntheticPhoto = (() => {
  const CRC_TABLE = (() => {
    const table = new Uint32Array(256);
    for (let n = 0; n < 256; n++) {
      let c = n;
      for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
      table[n] = c >>> 0;
    }
    return table;
  })();

  function crc32(bytes) {
    let crc = 0xffffffff;
    for (const b of bytes) crc = CRC_TABLE[(crc ^ b) & 0xff] ^ (crc >>> 8);
    return (crc ^ 0xffffffff) >>> 0;
  }

  function textChunk(keyword, text) {
    const data = new TextEncoder().encode(keyword + '\0' + text);
    const type = new TextEncoder().encode('tEXt');
    const chunk = new Uint8Array(12 + data.length);
    const view = new DataView(chunk.buffer);
    view.setUint32(0, data.length);
    chunk.set(type, 4);
    chunk.set(data, 8);
    const crcInput = new Uint8Array(type.length + data.length);
    crcInput.set(type, 0);
    crcInput.set(data, type.length);
    view.setUint32(8 + data.length, crc32(crcInput));
    return chunk;
  }

  async function create({ name, permit, court, time, code, confidence = 0.95 }) {
    const canvas = document.createElement('canvas');
    canvas.width = 640;
    canvas.height = 160;
    const g = canvas.getContext('2d');
    g.fillStyle = '#fbfaf3';
    g.fillRect(0, 0, canvas.width, canvas.height);
    g.strokeStyle = '#9aa59f';
    for (let y = 40; y < 160; y += 40) { g.beginPath(); g.moveTo(0, y); g.lineTo(640, y); g.stroke(); }
    g.fillStyle = '#1d2a6b';
    g.font = '22px "Comic Sans MS", cursive';
    g.fillText('Court ' + court + '   ' + time, 16, 30);
    g.fillText(name + '   #' + permit, 16, 72);
    if (code) {
      // The on-site code, written right next to the entry like a player would.
      g.fillStyle = '#7a1f1f';
      g.font = 'bold 26px "Comic Sans MS", cursive';
      g.fillText(code, 470, 72);
      g.strokeStyle = '#7a1f1f';
      g.strokeRect(458, 44, 90, 38);
    }
    g.fillStyle = '#a33a22';
    g.font = '14px system-ui';
    g.fillText('SYNTHETIC TEST PHOTO', 16, 140);

    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'));
    const png = new Uint8Array(await blob.arrayBuffer());
    const chunk = textChunk('courtwatch-demo-ocr',
      'name=' + name + ';permit=' + permit + ';court=' + court + ';time=' + time + (code ? ';code=' + code : '')
        + ';confidence=' + confidence);
    const insertAt = 8 + 25; // After the PNG signature and IHDR chunk.
    const result = new Uint8Array(png.length + chunk.length);
    result.set(png.subarray(0, insertAt), 0);
    result.set(chunk, insertAt);
    result.set(png.subarray(insertAt), insertAt + chunk.length);
    return new File([result], 'synthetic-entry.png', { type: 'image/png' });
  }

  return { create };
})();
