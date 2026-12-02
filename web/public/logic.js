// Pure rules shared with the Android app. Must match MealLogic.kt, AccountLogic.kt and ReportLogic.kt.
export const SLOT_IDS = ['breakfast', 'lunch', 'dinner', 'extra1', 'extra2'];
export const DEFAULT_SLOTS = {
  breakfast: { name: '', enabled: true, weight: 50, rice: 50, before: 1, minute: 1320 },
  lunch: { name: '', enabled: true, weight: 100, rice: 100, before: 0, minute: 480 },
  dinner: { name: '', enabled: true, weight: 100, rice: 100, before: 0, minute: 900 },
  extra1: { name: '', enabled: false, weight: 100, rice: 100, before: 0, minute: 480 },
  extra2: { name: '', enabled: false, weight: 100, rice: 100, before: 0, minute: 480 }
};
export const DEFAULT_CHARGES = [['rent', 80000], ['electricity', 15000], ['wifi', 5000], ['maid', 20000], ['bhushi', 15000]]
  .map(([id, amount]) => ({ id, name: '', category: id, amount, basis: 'member', rule: 'equal', active: true }));

export const sum = list => list.reduce((a, b) => a + b, 0);
export const today = (now = Date.now()) => {
  const d = new Date(now + 6 * 3600e3); // Asia/Dhaka
  return { ym: d.getUTCFullYear() * 100 + d.getUTCMonth() + 1, day: d.getUTCDate() };
};
export const daysIn = ym => new Date(Date.UTC(Math.floor(ym / 100), ym % 100, 0)).getUTCDate();
export const shiftMonth = (ym, by) => {
  const d = new Date(Date.UTC(Math.floor(ym / 100), ym % 100 - 1 + by, 1));
  return d.getUTCFullYear() * 100 + d.getUTCMonth() + 1;
};
export const upTo = ym => { const n = today(); return ym < n.ym ? 31 : ym === n.ym ? n.day : 0; };
export const dayKey = d => String(d).padStart(2, '0');
export const mealTotal = (meals, slot, limit = 31) =>
  sum(Object.entries(meals?.[slot] || {}).filter(([d]) => Number(d) <= limit).map(([, n]) => n));

export function split(total, weights) {
  const all = sum(weights);
  if (all <= 0) return weights.map(() => 0);
  const parts = weights.map(w => Math.floor(total * w / all));
  const left = total - sum(parts);
  weights.map((w, i) => [(total * w) % all, i]).sort((a, b) => b[0] - a[0]).slice(0, left)
    .forEach(([, i]) => parts[i]++);
  return parts;
}

export function calculate(people, charges, spent, mealCategories) {
  const list = [...people].sort((a, b) => a.uid < b.uid ? -1 : a.uid > b.uid ? 1 : 0);
  let lost = 0;
  const share = (amount, weights) => { const p = split(amount, weights); lost += amount - sum(p); return p; };
  const mealCost = sum(Object.entries(spent).filter(([c]) => mealCategories.includes(c)).map(([, v]) => v));
  const meals = share(mealCost, list.map(p => p.weighted));
  const active = charges.filter(c => c.active);
  const charged = active.map(c => [c, c.basis === 'member' ? list.map(() => c.amount)
    : share(c.amount, list.map(p => c.rule === 'meal' ? p.weighted : c.rule === 'days' ? p.days : c.rule === 'custom' ? p.custom : 1))]);
  const covered = active.map(c => c.category);
  const others = Object.keys(spent).sort()
    .filter(c => !mealCategories.includes(c) && !covered.includes(c) && spent[c] > 0)
    .map(c => [c, share(spent[c], list.map(() => 1))]);
  const bills = {};
  list.forEach((p, i) => {
    const fixed = sum(charged.map(x => x[1][i])), other = sum(others.map(x => x[1][i]));
    bills[p.uid] = { weighted: p.weighted, meal: meals[i], fixed, other, total: meals[i] + fixed + other,
      charges: charged.map(([c, v]) => [c, v[i]]) };
  });
  const totalWeighted = sum(list.map(p => p.weighted));
  const rate = totalWeighted ? Math.floor((mealCost * 100 + Math.floor(totalWeighted / 2)) / totalWeighted) : 0;
  return { mealCost, totalWeighted, rate, bills, undistributed: lost };
}

export function snapshots(account, names, openings, paid, adjust) {
  const ids = [...new Set([account.bills, openings, paid, adjust].flatMap(o => Object.keys(o)))].sort();
  return ids.map(uid => {
    const b = account.bills[uid] || { weighted: 0, meal: 0, fixed: 0, other: 0, total: 0 };
    const s = { uid, name: names[uid] || uid, opening: openings[uid] || 0, weighted: b.weighted, meal: b.meal,
      fixed: b.fixed, other: b.other, adjust: adjust[uid] || 0, paid: paid[uid] || 0 };
    s.due = s.opening + b.total - s.paid + s.adjust;
    return s;
  });
}

/** "12.5" -> 1250; null if invalid. */
export function parse(text, signed = false) {
  const m = String(text).trim().match(/^(-?)(\d{1,8})(?:\.(\d{1,2}))?$/);
  if (!m || (m[1] && !signed)) return null;
  const v = Number(m[2]) * 100 + Number((m[3] || '').padEnd(2, '0'));
  return m[1] ? -v : v;
}
export const plain = v => (v < 0 ? '-' : '') + Math.floor(Math.abs(v) / 100) +
  (Math.abs(v) % 100 ? '.' + String(Math.abs(v) % 100).padStart(2, '0') : '');
export const taka = v => (v < 0 ? '-৳' : '৳') + plain(Math.abs(v));

export function csv(headers, rows) {
  const cell = v => {
    let s = String(v);
    if (typeof v === 'string' && /^[=+\-@]/.test(s)) s = "'" + s;
    return '"' + s.replaceAll('"', '""') + '"';
  };
  return '﻿' + [headers, ...rows].map(r => r.map(cell).join(',')).join('\r\n') + '\r\n';
}

const CRC = Array.from({ length: 256 }, (_, n) => {
  for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1;
  return n >>> 0;
});
const crc32 = bytes => (bytes.reduce((c, b) => CRC[(c ^ b) & 255] ^ (c >>> 8), 0xffffffff) ^ 0xffffffff) >>> 0;

/** Uncompressed zip, enough for a one-sheet .xlsx. */
function zip(files) {
  const enc = new TextEncoder(), out = [], central = [];
  let offset = 0;
  const le = (...f) => f.flatMap(([v, n]) => Array.from({ length: n }, (_, i) => (v >>> (8 * i)) & 255));
  for (const [name, text] of files) {
    const n = enc.encode(name), data = enc.encode(text);
    const info = [[20, 2], [0x800, 2], [0, 2], [0, 2], [33, 2], [crc32(data), 4], [data.length, 4], [data.length, 4], [n.length, 2], [0, 2]];
    const head = new Uint8Array(le([0x04034b50, 4], ...info));
    out.push(head, n, data);
    central.push(new Uint8Array(le([0x02014b50, 4], [20, 2], ...info, [0, 2], [0, 2], [0, 2], [0, 4], [offset, 4])), n);
    offset += head.length + n.length + data.length;
  }
  const size = sum(central.map(c => c.length));
  const end = new Uint8Array(le([0x06054b50, 4], [0, 2], [0, 2], [files.length, 2], [files.length, 2], [size, 4], [offset, 4], [0, 2]));
  const parts = [...out, ...central, end];
  const all = new Uint8Array(sum(parts.map(p => p.length)));
  parts.reduce((at, p) => { all.set(p, at); return at + p.length; }, 0);
  return all;
}

export function xlsx(headers, rows) {
  const esc = s => String(s).replace(/[\x00-\x08\x0b\x0c\x0e-\x1f]/g, '')
    .replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
  const body = [headers, ...rows].map(r => '<row>' + r.map(v => typeof v === 'number' ? `<c><v>${v}</v></c>`
    : `<c t="inlineStr"><is><t xml:space="preserve">${esc(v)}</t></is></c>`).join('') + '</row>').join('');
  const ns = 'http://schemas.openxmlformats.org', ct = 'application/vnd.openxmlformats-officedocument.spreadsheetml';
  const rel = (type, target) => `<Relationships xmlns="${ns}/package/2006/relationships"><Relationship Id="rId1" Type="${ns}/officeDocument/2006/relationships/${type}" Target="${target}"/></Relationships>`;
  return zip([
    ['[Content_Types].xml', `<Types xmlns="${ns}/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="${ct}.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="${ct}.worksheet+xml"/></Types>`],
    ['_rels/.rels', rel('officeDocument', 'xl/workbook.xml')],
    ['xl/workbook.xml', `<workbook xmlns="${ns}/spreadsheetml/2006/main" xmlns:r="${ns}/officeDocument/2006/relationships"><sheets><sheet name="Report" sheetId="1" r:id="rId1"/></sheets></workbook>`],
    ['xl/_rels/workbook.xml.rels', rel('worksheet', 'worksheets/sheet1.xml')],
    ['xl/worksheets/sheet1.xml', `<worksheet xmlns="${ns}/spreadsheetml/2006/main"><sheetData>${body}</sheetData></worksheet>`]
  ]);
}
