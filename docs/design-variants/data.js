// Mock data shared by the five design prototypes. Synthetic values only.
const VENUE = {
  name: 'Fort Greene Park',
  address: 'Fort Greene, Brooklyn',
  courts: 6,
  hours: '7:00 AM – 8:00 PM',
  image: 'img/fort-greene-park.jpg',
};

// Start times for the day.
const HOURS = Array.from({ length: 13 }, (_, i) => String(i + 7).padStart(2, '0') + ':00');

// booked = courts confirmed on the sheet, free = courts an administrator saw blank.
const SLOTS = {
  '08:00': { booked: 2, free: 1 },
  '09:00': { booked: 6 },
  '10:00': { booked: 0 },
  '11:00': { booked: 3, free: 1 },
  '12:00': { booked: 1 },
  '13:00': { booked: 0 },
  '17:00': { booked: 4 },
  '18:00': { booked: 5 },
};

// 'full' | 'some' | 'open'. A slot with no report is "unknown", not free.
function statusOf(hour) {
  const s = SLOTS[hour] || { booked: 0 };
  if (s.booked >= VENUE.courts) return 'full';
  if (s.booked > 0) return 'some';
  return 'open';
}

// One entry per court: confirmed, free (seen blank) or unknown.
function courtsAt(hour) {
  const s = SLOTS[hour] || { booked: 0 };
  return Array.from({ length: VENUE.courts }, (_, i) => ({
    court: i + 1,
    state: i < s.booked ? 'confirmed' : i < s.booked + (s.free || 0) ? 'free' : 'unknown',
  }));
}

const STATE_LABEL = { confirmed: 'Booked', free: 'Free', unknown: 'Unknown' };
