import * as D from './db.js';
import * as L from './logic.js';

let lang = 'bn';
try { lang = localStorage.getItem('lang') || 'bn'; } catch {}
const T = (en, bn) => lang === 'bn' ? bn : en;
const $ = id => document.getElementById(id);
let page = 'dashboard', ym = L.today().ym, run = 0;

/** All text goes in as text nodes, so stored data can never become markup. */
function h(tag, props = {}, ...kids) {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(props)) {
    if (k.startsWith('on')) el.addEventListener(k.slice(2), v);
    else if (k === 'class') el.className = v;
    else el[k] = v;
  }
  el.append(...kids.flat().filter(x => x !== null && x !== undefined && x !== false));
  return el;
}
function toast(text) {
  $('toast').textContent = text;
  $('toast').style.display = 'block';
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => $('toast').style.display = 'none', 5000);
}
const button = (label, action, props = {}) => h('button', { ...props, onclick: async e => {
  e.target.disabled = true;
  try { await action(); } catch (x) { toast(x.message); }
  e.target.disabled = false;
} }, label);
/** Run a write, then reload the screen. */
const act = (label, fn, props) => button(label, async () => {
  if (await fn() === false) return;
  toast(T('Saved', 'সংরক্ষিত'));
  await render();
}, props);
const ask = text => (prompt(text) || '').trim();
const row = (...kids) => h('div', { class: 'row' }, ...kids);
const table = (head, rows) => rows.length
  ? h('div', { class: 'scroll' }, h('table', {}, h('tr', {}, head.map(x => h('th', {}, x))),
    rows.map(r => h('tr', {}, r.map(x => h('td', {}, x))))))
  : h('p', {}, T('Nothing here', 'কিছু নেই'));
const card = (title, value) => h('div', { class: 'card' }, title, h('strong', {}, String(value)));
const input = (value = '', props = {}) => h('input', { value, ...props });
const check = on => h('input', { type: 'checkbox', checked: on });
const select = (options, value) => {
  const el = h('select', {}, options.map(([v, label]) => h('option', { value: v }, label)));
  if (value !== undefined) el.value = value;
  return el;
};
const field = (label, el) => h('label', {}, label, el);
function need(value, message) { if (value === null || value === '' || value === undefined) throw new Error(message || T('Check the inputs', 'ইনপুট ঠিক করুন')); return value; }

const CATS = { bazar: ['Market (food)', 'বাজার'], rent: ['Mess rent', 'মেস ভাড়া'], electricity: ['Electricity', 'বিদ্যুৎ'], wifi: ['Wi-Fi', 'ওয়াই-ফাই'],
  maid: ['Maid/Bua', 'বুয়া'], bhushi: ['Bhushi/Gas', 'ভুষি/গ্যাস'], maintenance: ['Maintenance', 'মেরামত'], cleaning: ['Cleaning', 'পরিচ্ছন্নতা'], other: ['Other', 'অন্যান্য'] };
const SLOT_NAMES = { breakfast: ['Breakfast', 'নাস্তা'], lunch: ['Lunch', 'দুপুর'], dinner: ['Dinner', 'রাত'], extra1: ['Extra 1', 'অতিরিক্ত ১'], extra2: ['Extra 2', 'অতিরিক্ত ২'] };
const catName = (d, id) => d.market.categories[id]?.name || (CATS[id] ? T(...CATS[id]) : id);
const slotName = (slots, id) => slots?.[id]?.name || T(...SLOT_NAMES[id]);
const ROLES = [['student', 'Student', 'ছাত্র'], ['meal_manager', 'Meal Manager', 'মিল ম্যানেজার'], ['market_manager', 'Market Manager', 'বাজার ম্যানেজার'], ['controller', 'Controller', 'কন্ট্রোলার']];
const holders = (members, role) => members.filter(m => m.status === 'active' && m.roles.includes(role)).map(m => m.name).join(', ') || '—';
const balanceText = v => (v > 0 ? T('Due ', 'বকেয়া ') : T('Advance ', 'অগ্রিম ')) + L.taka(Math.abs(v));
const methods = () => [['cash', T('Cash', 'নগদ')], ['digital', T('Digital', 'ডিজিটাল')]];
const when = t => t?.toDate ? t.toDate().toLocaleString() : '';

function download(name, content, type) {
  const url = URL.createObjectURL(new Blob([content], { type }));
  h('a', { href: url, download: name }).click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

function notStarted(d) {
  return [h('p', {}, T('This month is not started.', 'এ মাসের হিসাব চালু হয়নি।')),
    act(T('Start month', 'হিসাব চালু করুন'), () => D.prepareMonth(d), { class: 'primary' })];
}

const dueTable = d => table([T('Name', 'নাম'), T('Previous', 'আগের জের'), T('Meals', 'মিল'), T('Meal cost', 'মিল খরচ'), T('Fixed', 'নির্ধারিত'), T('Other', 'অন্যান্য'), T('Adjust', 'সমন্বয়'), T('Paid', 'জমা'), T('Balance', 'ব্যালেন্স')],
  d.rows.map(r => [r.name, L.taka(r.opening), L.plain(r.weighted), L.taka(r.meal), L.taka(r.fixed), L.taka(r.other), L.taka(r.adjust), L.taka(r.paid), balanceText(r.due)]));

const PAGES = {
  dashboard: ['Dashboard', 'ড্যাশবোর্ড', async () => {
    const d = await D.month(ym);
    const fixed = L.sum(Object.values(d.account.bills).map(b => b.fixed));
    return [h('div', { class: 'cards' },
      card(T('Active members', 'সক্রিয় সদস্য'), d.members.filter(m => m.status === 'active').length),
      card(T('Waiting approval', 'অনুমোদন বাকি'), d.members.filter(m => m.status === 'pending').length),
      card(T('Meal managers', 'মিল ম্যানেজার'), holders(d.members, 'meal_manager')),
      card(T('Market managers', 'বাজার ম্যানেজার'), holders(d.members, 'market_manager')),
      card(T('Food spending', 'খাবার খরচ'), L.taka(d.account.mealCost)),
      card(T('All spending', 'মোট খরচ'), L.taka(L.sum(d.approved.map(e => e.total)))),
      card(T('Fixed charges billed', 'নির্ধারিত চার্জ'), L.taka(fixed)),
      card(T('Weighted meals', 'ওজনসহ মিল'), L.plain(d.account.totalWeighted)),
      card(T('Meal rate', 'মিল রেট'), L.taka(d.account.rate)),
      card(T('Expected cash', 'নগদ থাকার কথা'), L.taka(d.expectedCash)),
      card(T('Digital in / out', 'ডিজিটাল জমা / খরচ'), `${L.taka(d.digital[0])} / ${L.taka(d.digital[1])}`),
      card(T('Total due', 'মোট বকেয়া'), L.taka(L.sum(d.rows.map(r => Math.max(r.due, 0))))),
      card(T('Total advance', 'মোট অগ্রিম'), L.taka(L.sum(d.rows.map(r => Math.max(-r.due, 0)))))),
      d.config || d.closing ? dueTable(d) : notStarted(d)];
  }],

  students: ['Students', 'সদস্য', async () => {
    const users = await D.users();
    return [h('p', {}, T('Members register in the app; approve them here.', 'সদস্যরা অ্যাপে অ্যাকাউন্ট খুলবেন; এখানে অনুমোদন দিন।')),
      table([T('Name', 'নাম'), T('Contact', 'যোগাযোগ'), T('Status', 'অবস্থা'), T('Roles', 'দায়িত্ব'), ''],
        users.sort((a, b) => (b.status === 'pending') - (a.status === 'pending')).map(u => {
          const self = u.id === D.me.id;
          const status = select([['pending', T('Pending', 'অপেক্ষমাণ')], ['active', T('Active', 'সক্রিয়')], ['inactive', T('Inactive', 'নিষ্ক্রিয়')]], u.status);
          status.disabled = self;
          const boxes = ROLES.map(([id, en, bn]) => { const c = check(u.roles.includes(id)); c.disabled = self && id === 'controller'; return [id, c, T(en, bn)]; });
          return [u.name, [u.email, h('br'), `${u.phone} ${u.room}`], status,
            boxes.map(([, c, label]) => h('div', {}, h('label', {}, c, label))),
            act(T('Save', 'সংরক্ষণ'), () => D.setAccess(u, status.value, boxes.filter(b => b[1].checked).map(b => b[0])))];
        }))];
  }],

  meals: ['Meals', 'মিল', async () => {
    const [d, slots, requests] = await Promise.all([D.month(ym), D.mealConfig(), D.pendingRequests()]);
    const on = L.SLOT_IDS.filter(s => slots[s].enabled);
    const active = d.members.filter(m => m.status === 'active');
    const dayInput = input(ym === L.today().ym ? L.today().day : 1, { type: 'number', min: 1, max: L.daysIn(ym) });
    const list = h('div');
    const showDay = () => list.replaceChildren(table(on.map(s => `${slotName(slots, s)}: ${L.sum(active.map(m => d.meals[m.id]?.[s]?.[L.dayKey(dayInput.value)] || 0))}`),
      [on.map(s => active.filter(m => d.meals[m.id]?.[s]?.[L.dayKey(dayInput.value)] > 0)
        .map(m => h('div', {}, `${m.name} × ${d.meals[m.id][s][L.dayKey(dayInput.value)]}`)))]));
    dayInput.addEventListener('change', showDay);
    showDay();
    const who = select(active.map(m => [m.id, m.name])), slot = select(on.map(s => [s, slotName(slots, s)]));
    const date = input(dayInput.value, { type: 'number', min: 1, max: L.daysIn(ym) }), count = input(1, { type: 'number', min: 0, max: 10 });
    return [h('h3', {}, T('Requests', 'অনুরোধ')),
      table([T('Name', 'নাম'), T('Date', 'তারিখ'), T('Change', 'পরিবর্তন'), ''], requests.map(r => [r.name, `${r.day}/${r.ym % 100}`,
        `${slotName(slots, r.slot)} → ${r.count}`, row(act(T('Approve', 'অনুমোদন'), () => D.decideRequest(r, true)), act(T('Reject', 'বাতিল'), () => D.decideRequest(r, false)))])),
      h('h3', {}, T('Daily list', 'দৈনিক তালিকা')), row(field(T('Day', 'তারিখ'), dayInput)), list,
      h('h3', {}, T('Change a meal', 'মিল পরিবর্তন')),
      row(who, field(T('Day', 'তারিখ'), date), slot, field(T('Count', 'সংখ্যা'), count), act(T('Save', 'সংরক্ষণ'), () => {
        const n = Number(date.value), c = Number(count.value);
        if (!(n >= 1 && n <= L.daysIn(ym) && Number.isInteger(c) && c >= 0 && c <= 10)) need(null);
        return D.setMeal(need(who.value), ym, slot.value, n, c);
      })),
      h('h3', {}, T('Monthly summary (up to today)', 'মাসিক হিসাব (আজ পর্যন্ত)')),
      table([T('Name', 'নাম'), ...on.map(s => slotName(slots, s))], active.map(m => [m.name, ...on.map(s => L.mealTotal(d.meals[m.id], s, L.upTo(ym)))]))];
  }],

  market: ['Market & Expenses', 'বাজার ও খরচ', async () => {
    const [d, notes] = await Promise.all([D.month(ym), D.objections(ym)]);
    const form = h('div');
    const openForm = original => {
      const day = input(original?.day ?? (ym === L.today().ym ? L.today().day : 1), { type: 'number', min: 1, max: L.daysIn(ym) });
      const category = select(Object.keys(d.market.categories).map(id => [id, catName(d, id)]), original?.category || 'bazar');
      const method = select(methods(), original?.payment || 'cash');
      const shopper = select(d.members.filter(m => m.status === 'active').map(m => [m.id, m.name]), original?.shopperId || D.me.id);
      const note = input(original?.note || '', { placeholder: T('Description', 'বিবরণ'), maxLength: 300 });
      const file = input('', { type: 'file', accept: 'image/*' });
      const lines = h('div'), items = [];
      const addLine = (it = {}) => {
        const x = { name: input(it.name || '', { placeholder: T('Product', 'পণ্য') }), qty: input(it.qty ? L.plain(it.qty) : '1', { size: 5 }),
          unit: select(['kg', 'g', 'L', 'pcs', 'month'].map(u => [u, u]), it.unit || 'kg'), price: input(it.price ? L.plain(it.price) : '', { placeholder: T('Unit price', 'একক মূল্য'), size: 8 }) };
        items.push(x);
        lines.append(row(x.name, x.qty, x.unit, x.price));
      };
      (original?.items || [{}]).forEach(addLine);
      form.replaceChildren(h('h3', {}, original ? T('Correct entry', 'সংশোধন') : T('Add expense', 'খরচ যোগ')),
        row(field(T('Day', 'তারিখ'), day), category, method, field(T('Bought by', 'বাজার করেছেন'), shopper)), lines,
        row(button(T('+ item', '+ পণ্য'), () => addLine())), row(note, field(T('Receipt', 'রিসিট'), file)),
        row(act(T('Save', 'সংরক্ষণ'), async () => {
          const list = items.filter(x => x.name.value.trim()).map(x => {
            const qty = need(L.parse(x.qty.value) || null), price = need(L.parse(x.price.value) || null);
            return { name: x.name.value.trim(), qty, unit: x.unit.value, price, total: Math.floor((qty * price + 50) / 100) };
          });
          const total = L.sum(list.map(i => i.total)), n = Number(day.value);
          if (!list.length || list.length > 50 || !(n >= 1 && n <= L.daysIn(ym))) need(null);
          let receiptId = original?.receiptId || '';
          if (file.files[0] && d.market.receiptUrl) receiptId = await D.uploadReceipt(d.market.receiptUrl, file.files[0]);
          if (d.market.receiptUrl && total > d.market.receiptLimit && !receiptId) throw new Error(T('Receipt required', 'রিসিট বাধ্যতামূলক'));
          await D.addExpense({ ym, day: n, category: category.value, items: list, total, payment: method.value, note: note.value.trim(),
            shopperId: shopper.value, shopperName: d.names[shopper.value] || '', receiptId }, original);
        }, { class: 'primary' })));
      form.scrollIntoView();
    };
    const reason = () => ask(T('Reason', 'কারণ')) || null;
    return [!d.closing && row(button(T('Add expense', 'খরচ যোগ'), () => openForm(), { class: 'primary' })), form,
      table([T('Day', 'তারিখ'), T('Category', 'খাত'), T('Items', 'পণ্য'), T('Total', 'মোট'), T('Who', 'কে'), T('Status', 'অবস্থা'), ''],
        d.expenses.sort((a, b) => (b.status === 'pending') - (a.status === 'pending') || b.day - a.day).map(e => [e.day, catName(d, e.category),
          [e.items.map(i => h('div', {}, `${i.name}: ${L.plain(i.qty)} ${i.unit} × ${L.taka(i.price)}`)),
            e.total !== L.sum(e.items.map(i => i.total)) && h('div', { class: 'bad' }, T('Total mismatch!', 'যোগফল মেলে না!'))],
          L.taka(e.total), [e.shopperName, h('br'), `✎ ${e.createdByName}`], [e.status, e.reason && `: ${e.reason}`],
          row(e.receiptId && button(T('Receipt', 'রিসিট'), async () => {
            const img = h('img', { src: await D.receipt(d.market.receiptUrl, e.receiptId), style: 'max-width:100%' });
            form.replaceChildren(img); img.scrollIntoView();
          }),
          !d.closing && e.status === 'pending' && [act(T('Approve', 'অনুমোদন'), () => D.decideExpense(e, 'approved')),
            act(T('Reject', 'বাতিল'), () => D.decideExpense(e, 'rejected', reason() || ''))],
          !d.closing && e.status === 'approved' && [button(T('Correct', 'সংশোধন'), () => openForm(e)),
            act(T('Void', 'বাতিল'), () => { const r = reason(); return r ? D.decideExpense(e, 'void', r) : false; })])])),
      h('h3', {}, T('Objections', 'আপত্তি')),
      table([T('Name', 'নাম'), T('Objection', 'আপত্তি'), T('Answer', 'উত্তর')], notes.map(o => [o.name, o.text,
        o.reply ? `${o.repliedByName}: ${o.reply}` : act(T('Answer', 'উত্তর দিন'), () => { const r = ask(T('Answer', 'উত্তর')); return r ? D.reply(o, r) : false; })]))];
  }],

  payments: ['Payments', 'জমা', async () => {
    const d = await D.month(ym);
    const who = select(d.members.filter(m => m.status === 'active' || m.id in d.openings).map(m => [m.id, m.name]));
    const amount = input('', { placeholder: '৳', size: 8 }), method = select(methods()), note = input('', { placeholder: T('Note', 'নোট') });
    return [!d.closing && row(who, amount, method, note, act(T('Record', 'জমা নিন'), () =>
      D.addPayment(need(who.value), d.names[who.value], ym, need(L.parse(amount.value) || null), method.value, note.value.trim()), { class: 'primary' })),
      table([T('Day', 'তারিখ'), T('Name', 'নাম'), T('Amount', 'অঙ্ক'), T('Method', 'মাধ্যম'), T('Entered by', 'এন্ট্রি'), T('Status', 'অবস্থা'), T('Dispute', 'আপত্তি'), ''],
        d.payments.sort((a, b) => (b.status === 'pending') - (a.status === 'pending') || b.day - a.day).map(p => [p.day, p.name, L.taka(p.amount), p.method, p.createdByName, p.status,
          p.dispute && [p.dispute, h('br'), p.reply || act(T('Answer', 'উত্তর দিন'), () => { const r = ask(T('Answer', 'উত্তর')); return r ? D.replyPayment(p, r) : false; })],
          !d.closing && row(p.status === 'pending' && [act(T('Verify', 'যাচাই'), () => D.decidePayment(p, 'verified')), act(T('Reject', 'বাতিল'), () => D.decidePayment(p, 'rejected', ask(T('Reason', 'কারণ'))))],
            p.status === 'verified' && act(T('Reverse', 'ফেরত'), () => { const r = ask(T('Reason', 'কারণ')); return r ? D.decidePayment(p, 'reversed', r) : false; }))]))];
  }],

  accounts: ['Accounts', 'হিসাব', async () => {
    const d = await D.month(ym);
    if (!d.config && !d.closing) return notStarted(d);
    const people = d.members.map(m => [m.id, m.name]);
    const who = select(people), opening = input('', { placeholder: T('Previous due (- advance)', 'আগের জের (অগ্রিম -)') });
    const who2 = select(people), amount = input('', { placeholder: '+ / - ৳', size: 8 }), month = input(L.shiftMonth(ym, -1), { size: 7 }), reason = input('', { placeholder: T('Reason', 'কারণ') });
    return [d.account.undistributed > 0 && h('p', { class: 'bad' }, T('Not shared yet: ', 'ভাগ হয়নি: ') + L.taka(d.account.undistributed)),
      dueTable(d),
      !d.closing && [h('h3', {}, T('Previous balance', 'আগের জের')),
        row(who, opening, act(T('Save', 'সংরক্ষণ'), () => D.setOpening(ym, who.value, need(L.parse(opening.value, true))))),
        h('h3', {}, T('Adjustment', 'সমন্বয়')),
        row(who2, amount, field('YYYYMM', month), reason, act(T('Add', 'যোগ'), () => {
          const ref = Number(month.value);
          if (!(ref > 202000 && ref % 100 >= 1 && ref % 100 <= 12)) need(null);
          return D.addAdjustment(ym, who2.value, d.names[who2.value], ref, need(L.parse(amount.value, true) || null), need(reason.value.trim()));
        }))],
      table([T('Adjustment for', 'সমন্বয়'), T('Month', 'মাস'), T('Amount', 'অঙ্ক'), T('Reason', 'কারণ'), T('By', 'কে')],
        d.adjustments.map(a => [a.name, a.refYm, L.taka(a.amount), a.reason, a.createdByName]))];
  }],

  reports: ['Reports', 'রিপোর্ট', async () => {
    const [d, slots] = await Promise.all([D.month(ym), D.mealConfig()]);
    const n = v => v / 100;
    const group = (list, key, value) => Object.entries(list.reduce((o, x) => (o[key(x)] = (o[key(x)] || 0) + value(x), o), {}));
    const reports = {
      expense: [T('Monthly expense', 'মাসিক খরচ'), [T('Category', 'খাত'), '৳'], () => group(d.approved, e => catName(d, e.category), e => e.total).map(([k, v]) => [k, n(v)])],
      market: [T('Daily market', 'দৈনিক বাজার'), [T('Day', 'তারিখ'), T('Category', 'খাত'), T('Items', 'পণ্য'), T('Who', 'কে'), T('Status', 'অবস্থা'), '৳'],
        () => [...d.expenses].sort((a, b) => a.day - b.day).map(e => [e.day, catName(d, e.category), e.items.map(i => `${i.name} ${L.plain(i.qty)} ${i.unit}`).join('; '), e.shopperName, e.status, n(e.total)])],
      member: [T('Member statements', 'সদস্যদের হিসাব'), [T('Name', 'নাম'), T('Previous', 'আগের জের'), T('Meals', 'মিল'), T('Meal cost', 'মিল খরচ'), T('Fixed', 'নির্ধারিত'), T('Other', 'অন্যান্য'), T('Adjust', 'সমন্বয়'), T('Paid', 'জমা'), T('Due(+)/Advance(-)', 'বকেয়া(+)/অগ্রিম(-)')],
        () => d.rows.map(r => [r.name, n(r.opening), n(r.weighted), n(r.meal), n(r.fixed), n(r.other), n(r.adjust), n(r.paid), n(r.due)])],
      meals: [T('Meal summary', 'মিলের হিসাব'), [T('Name', 'নাম'), ...L.SLOT_IDS.map(s => slotName(slots, s))],
        () => Object.keys(d.config?.members || {}).map(id => [d.names[id], ...L.SLOT_IDS.map(s => L.mealTotal(d.meals[id], s, L.upTo(ym)))])],
      rice: [T('Rice (glass)', 'চাল (গ্লাস)'), [T('Name', 'নাম'), T('Given', 'জমা'), T('Used', 'খরচ'), T('Left', 'বাকি')], async () => {
        const ledger = d.closing ? [] : (await D.F.getDocs(D.F.query(D.F.collection(D.db, 'rice_ledger'), D.F.where('ym', '==', ym)))).docs.map(x => x.data());
        const ids = d.closing ? d.rows.map(r => r.uid) : Object.keys(d.config?.members || {});
        return ids.map(id => {
          const frozen = d.closing && d.rows.find(r => r.uid === id);
          const given = frozen ? frozen.riceGiven : L.sum(ledger.filter(x => x.uid === id).map(x => x.amount));
          const used = frozen ? frozen.riceUsed : L.sum(L.SLOT_IDS.map(s => L.mealTotal(d.meals[id], s, L.upTo(ym)) * slots[s].rice));
          return [d.names[id], n(given), n(used), n(given - used)];
        });
      }],
      fixed: [T('Fixed expense', 'নির্ধারিত খরচ'), [T('Category', 'খাত'), T('Billed', 'ধার্য'), T('Actual', 'আসল'), T('Difference', 'পার্থক্য')], () => {
        const ids = [...new Set((d.config?.charges || []).filter(c => c.active).map(c => c.category))];
        return ids.map(id => {
          const billed = L.sum(Object.values(d.account.bills).flatMap(b => b.charges.filter(([c]) => c.category === id).map(x => x[1])));
          const actual = L.sum(d.approved.filter(e => e.category === id).map(e => e.total));
          return [catName(d, id), n(billed), n(actual), n(billed - actual)];
        });
      }],
      payments: [T('Payments', 'জমা'), [T('Day', 'তারিখ'), T('Name', 'নাম'), '৳', T('Method', 'মাধ্যম'), T('Status', 'অবস্থা'), T('Entered by', 'এন্ট্রি')], () => d.payments.map(p => [p.day, p.name, n(p.amount), p.method, p.status, p.createdByName])],
      cash: [T('Cash reconciliation', 'নগদ মিলানো'), [T('Item', 'বিবরণ'), '৳'], () => {
        const actual = d.closing ? d.closing.cashActual : d.config?.actualCash;
        return [[T('Opening cash', 'শুরুর নগদ'), n(d.config?.openingCash || 0)], [T('Received', 'জমা'), n(d.cash[0])], [T('Spent', 'খরচ'), n(d.cash[1])],
          [T('Expected', 'থাকার কথা'), n(d.expectedCash)], ...(actual != null ? [[T('In hand', 'হাতে আছে'), n(actual)], [T('Difference', 'পার্থক্য'), n(actual - d.expectedCash)]] : [])];
      }],
      manager: [T('Manager-wise expense', 'ম্যানেজার অনুযায়ী খরচ'), [T('Entered by', 'এন্ট্রি'), '৳'], () => group(d.approved, e => e.createdByName, e => e.total).map(([k, v]) => [k, n(v)])],
      summary: [T('Balance summary', 'ব্যালেন্স সারাংশ'), [T('Item', 'বিবরণ'), '৳'], () => {
        const billed = L.sum(d.rows.map(r => r.meal + r.fixed + r.other)), spent = L.sum(d.approved.map(e => e.total));
        return [[T('Billed', 'ধার্য'), n(billed)], [T('Spent', 'খরচ'), n(spent)], [T('Surplus / deficit', 'উদ্বৃত্ত / ঘাটতি'), n(billed - spent)], [T('Net due', 'নিট বকেয়া'), n(L.sum(d.rows.map(r => r.due)))]];
      }]
    };
    const out = h('div');
    const kind = select(Object.entries(reports).map(([k, v]) => [k, v[0]]));
    const show = async () => {
      const [title, head, build] = reports[kind.value];
      const rows = await build();
      const name = `MessMate-${kind.value}-${ym}`;
      out.replaceChildren(row(button('CSV', () => download(name + '.csv', L.csv(head, rows), 'text/csv')),
        button('Excel', () => download(name + '.xlsx', L.xlsx(head, rows), 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet')),
        button(T('PDF / Print', 'PDF / প্রিন্ট'), () => print())), h('h3', {}, `${title} - ${ym % 100}/${Math.floor(ym / 100)}`), table(head, rows));
    };
    kind.addEventListener('change', () => show().catch(e => toast(e.message)));
    await show();
    return [row(kind), out];
  }],

  handover: ['Manager Handover', 'দায়িত্ব হস্তান্তর', async () => {
    const [d, accepted] = await Promise.all([D.month(ym), D.accepts(ym)]);
    const k = d.closing;
    const names = o => Object.values(o || {}).join(', ') || '—';
    return [h('div', { class: 'cards' },
      card(T('Cash expected', 'নগদ থাকার কথা'), L.taka(d.expectedCash)),
      card(T('Pending expenses', 'অপেক্ষমাণ খরচ'), d.expenses.filter(e => e.status === 'pending').length),
      card(T('Pending payments', 'অপেক্ষমাণ জমা'), d.payments.filter(p => p.status === 'pending').length),
      card(T('Entries without receipt', 'রিসিট ছাড়া খরচ'), d.approved.filter(e => !e.receiptId).length)),
      k ? table([T('Role', 'দায়িত্ব'), T('Outgoing', 'বিদায়ী'), T('Incoming', 'নতুন')], [
        [T('Meal', 'মিল'), names(k.mealManagers), names(k.nextMealManagers)], [T('Market', 'বাজার'), names(k.marketManagers), names(k.nextMarketManagers)]])
        : h('p', {}, T('Handover is completed from Monthly Closing.', 'মাস বন্ধ করার সময় হস্তান্তর সম্পন্ন হয়।')),
      k && h('p', {}, T('Accepted by: ', 'দায়িত্ব বুঝে নিয়েছেন: ') + (accepted.map(a => a.name).join(', ') || '—'))];
  }],

  closing: ['Monthly Closing', 'মাস বন্ধ', async () => {
    const d = await D.month(ym);
    if (d.closing) return [h('p', {}, `${T('Closed by', 'বন্ধ করেছেন')} ${d.closing.closedByName}, ${when(d.closing.closedAt)}`), dueTable(d)];
    if (!d.config) return notStarted(d);
    const active = d.members.filter(m => m.status === 'active');
    const pick = role => active.map(u => { const c = check(u.roles.includes(role)); return [u, c]; });
    const meal = pick('meal_manager'), market = pick('market_manager');
    const boxes = list => row(...list.map(([u, c]) => h('label', {}, c, u.name)));
    return [dueTable(d), h('h3', {}, T('Next meal managers', 'পরবর্তী মিল ম্যানেজার')), boxes(meal),
      h('h3', {}, T('Next market managers', 'পরবর্তী বাজার ম্যানেজার')), boxes(market),
      h('p', { class: 'bad' }, T('Closing cannot be undone.', 'মাস বন্ধ করলে আর ফেরানো যাবে না।')),
      act(T('Close month', 'মাস বন্ধ করুন'), async () => {
        if (!confirm(T('Close this month permanently?', 'এ মাস স্থায়ীভাবে বন্ধ করবেন?'))) return false;
        const chosen = list => list.filter(x => x[1].checked).map(x => x[0]);
        const m = chosen(meal), k = chosen(market);
        await D.closeMonth(ym, m, k);
        for (const u of active) {
          const roles = u.roles.filter(r => r !== 'meal_manager' && r !== 'market_manager');
          if (m.includes(u)) roles.push('meal_manager');
          if (k.includes(u)) roles.push('market_manager');
          if ([...roles].sort().join() !== [...u.roles].sort().join()) await D.setAccess(u, u.status, roles);
        }
      }, { class: 'primary' })];
  }],

  config: ['Mess Configuration', 'কনফিগারেশন', async () => {
    const [d, slots] = await Promise.all([D.month(ym), D.mealConfig()]);
    const out = [h('h3', {}, T('Month settings', 'মাসের সেটিং'))];
    const c = d.config;
    if (!c || d.closing) out.push(d.closing ? h('p', {}, T('Closed month', 'বন্ধ মাস')) : notStarted(d));
    else {
      const spendable = Object.keys(d.market.categories).filter(id => !d.mealCategories.includes(id)).map(id => [id, catName(d, id)]);
      const charges = [], box = h('div');
      const addCharge = x => {
        const f = { x, on: check(x.active), amount: input(L.plain(x.amount), { size: 7 }), category: select(spendable, x.category),
          basis: select([['member', T('Per member', 'জনপ্রতি')], ['mess', T('Whole mess', 'পুরো মেস')]], x.basis),
          rule: select([['equal', T('Equal', 'সমান')], ['meal', T('By meals', 'মিল অনুযায়ী')], ['days', T('By days', 'দিন অনুযায়ী')], ['custom', T('Custom', 'নিজস্ব')]], x.rule) };
        charges.push(f);
        box.append(row(f.on, x.name || catName(d, x.category), f.amount, f.category, f.basis, f.rule));
      };
      c.charges.forEach(addCharge);
      const weights = L.SLOT_IDS.slice(0, 3).map(s => [s, input(L.plain(c.weights[s] ?? 100), { size: 4 })]);
      const budget = input(L.plain(c.budget), { size: 6 }), due = input(c.dueDay, { size: 3 }), cash = input(L.plain(c.openingCash), { size: 8 });
      const actual = input(c.actualCash != null ? L.plain(c.actualCash) : '', { size: 8 });
      const members = Object.entries(c.members).map(([id, m]) => ({ id, m, keep: check(true), days: input(m.days, { size: 3 }), custom: input(m.custom, { size: 3 }) }));
      out.push(box, row(button(T('+ charge', '+ চার্জ'), () => addCharge({ id: 'f' + Date.now(), name: ask(T('Name', 'নাম')), category: 'other', amount: 0, basis: 'member', rule: 'equal', active: true }))),
        row(...weights.map(([s, el]) => field(slotName(slots, s), el))),
        row(field(T('Daily budget', 'দৈনিক বাজেট'), budget), field(T('Pay-by day', 'জমার শেষ দিন'), due), field(T('Opening cash', 'শুরুর নগদ'), cash), field(T('Cash in hand', 'হাতে নগদ'), actual)),
        table([T('In month', 'তালিকায়'), T('Name', 'নাম'), T('Days', 'দিন'), T('Custom share', 'অনুপাত')], members.map(x => [x.keep, x.m.name, x.days, x.custom])),
        row(act(T('Save month', 'মাস সংরক্ষণ'), () => {
          const dueDay = Number(due.value);
          if (!(dueDay >= 1 && dueDay <= 31)) need(null);
          return D.saveMonth(ym, {
            charges: charges.map(f => ({ ...f.x, active: f.on.checked, amount: need(L.parse(f.amount.value)), category: f.category.value, basis: f.basis.value, rule: f.rule.value })),
            weights: { ...c.weights, ...Object.fromEntries(weights.map(([s, el]) => [s, need(L.parse(el.value))])) },
            budget: need(L.parse(budget.value)), dueDay, openingCash: need(L.parse(cash.value, true)),
            actualCash: actual.value.trim() ? need(L.parse(actual.value, true)) : null,
            members: Object.fromEntries(members.filter(x => x.keep.checked).map(x => [x.id, { name: x.m.name,
              days: Math.min(31, Math.max(0, parseInt(x.days.value) || 0)), custom: Math.min(1000, Math.max(0, parseInt(x.custom.value) || 0)) }]))
          });
        }, { class: 'primary' }), d.members.some(u => u.status === 'active' && !c.members[u.id]) && act(T('Add new members', 'নতুন সদস্য যোগ'), () => D.prepareMonth(d))));
    }
    const time = m => `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`;
    const meals = L.SLOT_IDS.map(id => {
      const s = slots[id];
      return { id, s, on: check(s.enabled), name: input(s.name, { size: 10, maxLength: 20 }), weight: input(L.plain(s.weight), { size: 4 }),
        rice: input(L.plain(s.rice), { size: 4 }), prev: check(s.before === 1), at: input(time(s.minute), { type: 'time' }) };
    });
    out.push(h('h3', {}, T('Meal types & deadlines', 'মিলের ধরন ও সময়সীমা')),
      table([T('On', 'চালু'), T('Meal', 'মিল'), T('Custom name', 'নাম'), T('Weight', 'ওজন'), T('Rice', 'চাল'), T('Previous day', 'আগের দিন'), T('Time', 'সময়')],
        meals.map(x => [x.on, slotName(slots, x.id), x.name, x.weight, x.rice, x.prev, x.at])),
      row(act(T('Save meals', 'মিল সংরক্ষণ'), () => D.saveMealConfig(Object.fromEntries(meals.map(x => {
        const [hh, mm] = need(x.at.value).split(':').map(Number);
        return [x.id, { name: x.name.value.trim(), enabled: x.on.checked, weight: need(L.parse(x.weight.value)), rice: need(L.parse(x.rice.value)), before: x.prev.checked ? 1 : 0, minute: hh * 60 + mm }];
      }))))));
    const m = d.market;
    const approval = input(L.plain(m.approvalLimit), { size: 8 }), receipt = input(L.plain(m.receiptLimit), { size: 8 }), url = input(m.receiptUrl, { size: 30 });
    const newName = input('', { placeholder: T('New category', 'নতুন খাত') }), inMeal = check(false);
    out.push(h('h3', {}, T('Market rules', 'বাজারের নিয়ম')), row(field(T('Approval above ৳', 'অনুমোদন লাগবে ৳-এর বেশি'), approval), field(T('Receipt above ৳', 'রিসিট লাগবে ৳-এর বেশি'), receipt)),
      row(field('Apps Script URL', url)), row(newName, field(T('In meal rate', 'মিল রেটে'), inMeal)),
      row(act(T('Save rules', 'নিয়ম সংরক্ষণ'), () => {
        const u = url.value.trim();
        if (u && !u.startsWith('https://script.google.com/')) need(null);
        const categories = { ...m.categories };
        if (newName.value.trim()) categories['c' + Date.now()] = { name: newName.value.trim().slice(0, 30), meal: inMeal.checked };
        return D.saveMarketConfig({ approvalLimit: need(L.parse(approval.value)), receiptLimit: need(L.parse(receipt.value)), receiptUrl: u, categories });
      })));
    return out;
  }],

  backup: ['Backup', 'ব্যাকআপ', async () => [
    h('p', {}, T('Download all data as a JSON file. Keep it private. Automatic Drive backup and restore come in Phase 7.', 'সব ডেটা JSON ফাইলে নামান। ফাইলটি গোপন রাখুন। স্বয়ংক্রিয় Drive ব্যাকআপ ও Restore Phase 7-এ আসবে।')),
    button(T('Download backup', 'ব্যাকআপ নামান'), async () => download(`MessMate-backup-${new Date().toISOString().slice(0, 10)}.json`, JSON.stringify(await D.exportAll()), 'application/json'), { class: 'primary' })]],

  audit: ['Audit Logs', 'অডিট লগ', async () => {
    const [logs, users] = await Promise.all([D.auditLogs(), D.users()]);
    const name = id => users.find(u => u.id === id)?.name || id;
    return [table([T('Time', 'সময়'), T('By', 'কে'), T('Action', 'কাজ'), T('Target', 'বিষয়'), T('Details', 'বিস্তারিত')],
      logs.map(l => [when(l.createdAt), name(l.createdBy), l.action, name(l.targetId),
        l.after ? h('details', {}, h('summary', {}, '…'), h('code', {}, JSON.stringify({ before: l.before, after: l.after }))) : '']))];
  }],

  settings: ['Settings', 'সেটিংস', async () => [h('p', {}, `${D.me.name} · ${D.me.email}`),
    row(button('বাংলা', () => setLang('bn')), button('English', () => setLang('en'))),
    button(T('Sign out', 'লগআউট'), () => D.A.signOut(D.auth))]]
};

function setLang(value) {
  lang = value;
  try { localStorage.setItem('lang', value); } catch {}
  frame();
}

async function render() {
  const mine = ++run;
  const main = $('main');
  main.setAttribute('aria-busy', 'true');
  try {
    const content = await PAGES[page][2]();
    if (mine === run) main.replaceChildren(...[content].flat(3).filter(Boolean));
  } catch (e) {
    if (mine === run) main.replaceChildren(h('p', { class: 'bad' }, e.message));
  }
  main.removeAttribute('aria-busy');
}

function frame() {
  const picker = input(`${Math.floor(ym / 100)}-${L.dayKey(ym % 100)}`, { type: 'month' });
  picker.addEventListener('change', () => { const v = Number(picker.value.replace('-', '')); if (v) { ym = v; render(); } });
  $('tools').replaceChildren(picker);
  $('nav').replaceChildren(...Object.entries(PAGES).map(([id, [en, bn]]) =>
    h('button', { class: id === page ? 'on' : '', onclick: () => { page = id; frame(); } }, T(en, bn))));
  $('main').replaceChildren(h('p', {}, '…'));
  render();
}

function login() {
  $('nav').replaceChildren();
  $('tools').replaceChildren();
  const email = input('', { type: 'email', placeholder: 'Email' }), password = input('', { type: 'password', placeholder: 'Password' });
  $('main').replaceChildren(h('h2', {}, T('Controller sign in', 'কন্ট্রোলার লগইন')), row(email, password,
    button(T('Sign in', 'লগইন'), () => D.A.signInWithEmailAndPassword(D.auth, email.value.trim(), password.value), { class: 'primary' })),
    row(button('Google', () => D.A.signInWithPopup(D.auth, new D.A.GoogleAuthProvider()))));
}

D.init(user => {
  if (!user) return login();
  if (user.controller) return frame();
  $('nav').replaceChildren();
  $('main').replaceChildren(h('p', {}, T('Only the Mess Controller can use this panel.', 'এই প্যানেল শুধু মেস কন্ট্রোলারের জন্য।')),
    button(T('Sign out', 'লগআউট'), () => D.A.signOut(D.auth)));
}).catch(e => $('main').textContent = e.message);
