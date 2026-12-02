// Firestore access. Writes mirror the Android app so the same security rules apply.
import { initializeApp } from 'https://www.gstatic.com/firebasejs/11.0.2/firebase-app.js';
import * as A from 'https://www.gstatic.com/firebasejs/11.0.2/firebase-auth.js';
import * as F from 'https://www.gstatic.com/firebasejs/11.0.2/firebase-firestore.js';
import * as L from './logic.js';

export let auth, db, me;
export { A, F };

export async function init(onUser) {
  const config = await (await fetch('/__/firebase/init.json')).json();
  if (!config.apiKey) throw new Error('Web app is not linked to Hosting in Firebase console');
  const app = initializeApp(config);
  auth = A.getAuth(app);
  db = F.getFirestore(app);
  A.onAuthStateChanged(auth, async user => {
    me = null;
    if (user) {
      const snap = await F.getDoc(F.doc(db, 'users', user.uid));
      const d = snap.data();
      me = { id: user.uid, email: user.email, name: d?.name || '', controller: d?.status === 'active' && d.roles.includes('controller') };
    }
    onUser(me);
  });
}

const now = () => F.serverTimestamp();
const by = () => ({ createdBy: me.id, createdAt: now() });
const ref = (c, id) => F.doc(db, c, String(id));
const fresh = c => F.doc(F.collection(db, c));
const docs = async (c, ...filters) =>
  (await F.getDocs(F.query(F.collection(db, c), ...filters))).docs.map(d => ({ id: d.id, ...d.data() }));
const one = async (c, id) => { const s = await F.getDoc(ref(c, id)); return s.exists() ? s.data() : null; };
const where = (f, v) => F.where(f, '==', v);

export const users = async () => (await docs('users')).sort((a, b) => a.name.localeCompare(b.name));

export async function mealConfig() {
  const [types, deadlines] = await Promise.all([one('mess_config', 'meals'), one('mess_config', 'deadlines')]);
  return Object.fromEntries(L.SLOT_IDS.map(id => [id, { ...L.DEFAULT_SLOTS[id], ...types?.[id], ...deadlines?.[id] }]));
}
export async function marketConfig() {
  const saved = await one('mess_config', 'market');
  const base = ['bazar', 'rent', 'electricity', 'wifi', 'maid', 'bhushi', 'maintenance', 'cleaning', 'other'];
  return saved || { approvalLimit: 200000, receiptLimit: 50000, receiptUrl: '',
    categories: Object.fromEntries(base.map(id => [id, { name: '', meal: id === 'bazar' }])) };
}

/** Everything needed for one month's screens. */
export async function month(ym) {
  const q = c => docs(c, where('ym', ym));
  const [config, closing, previous, meals, expenses, payments, openings, adjustments, closed, members, market] =
    await Promise.all([one('month_configs', ym), one('closings', ym), one('closings', L.shiftMonth(ym, -1)),
      q('meals'), q('expenses'), q('payments'), q('opening_balances'), q('adjustments'), q('closing_members'),
      users(), marketConfig()]);
  const d = { ym, config, closing, previous, expenses, payments, adjustments, members, market,
    meals: Object.fromEntries(meals.map(m => [m.uid, m])),
    openings: Object.fromEntries(openings.map(o => [o.uid, o.amount])) };
  derive(d, closed);
  return d;
}

const byKey = (list, key, value) => list.reduce((o, x) => (o[x[key]] = (o[x[key]] || 0) + x[value], o), {});

function derive(d, closed) {
  const c = d.config;
  d.mealCategories = Object.entries(d.market.categories).filter(([, v]) => v.meal).map(([k]) => k);
  d.approved = d.expenses.filter(e => e.status === 'approved');
  d.verified = d.payments.filter(p => p.status === 'verified');
  d.names = Object.fromEntries([...d.members.map(m => [m.id, m.name]),
    ...Object.entries(c?.members || {}).map(([k, v]) => [k, v.name]), ...closed.map(s => [s.uid, s.name])]);
  const people = Object.entries(c?.members || {}).map(([uid, m]) => ({ uid, days: m.days, custom: m.custom,
    weighted: L.sum(L.SLOT_IDS.map(s => L.mealTotal(d.meals[uid], s, L.upTo(d.ym)) * (c.weights[s] ?? 100))) }));
  d.account = L.calculate(people, c?.charges || [], byKey(d.approved, 'category', 'total'), d.mealCategories);
  d.rows = d.closing ? closed : L.snapshots(d.account, d.names, d.openings,
    byKey(d.verified, 'uid', 'amount'), byKey(d.adjustments, 'uid', 'amount'));
  const flow = method => [L.sum(d.verified.filter(p => p.method === method).map(p => p.amount)),
    L.sum(d.approved.filter(e => e.payment === method).map(e => e.total))];
  d.cash = flow('cash');
  d.digital = flow('digital');
  d.expectedCash = d.closing?.cashExpected ?? (c?.openingCash || 0) + d.cash[0] - d.cash[1];
}

export async function setAccess(user, status, roles) {
  const batch = F.writeBatch(db), log = fresh('audit_logs');
  batch.set(log, { action: 'member_access', targetId: user.id, before: { status: user.status, roles: user.roles },
    after: { status, roles }, ...by() });
  batch.update(ref('users', user.id), { status, roles, lastAuditId: log.id, updatedAt: now() });
  await batch.commit();
}

function addMeals(batch, uid, ym, changes, source) {
  const log = fresh('meal_logs');
  batch.set(log, { uid, ym, changes, source, ...by() });
  batch.set(ref('meals', `${ym}_${uid}`), { uid, ym, ...changes, lastLogId: log.id, updatedBy: me.id, updatedAt: now() }, { merge: true });
}
export async function setMeal(uid, ym, slot, day, count) {
  const batch = F.writeBatch(db);
  addMeals(batch, uid, ym, { [slot]: { [L.dayKey(day)]: count } }, 'manager');
  await batch.commit();
}
export const pendingRequests = () => docs('meal_requests', where('status', 'pending'));
export async function decideRequest(r, approve) {
  const batch = F.writeBatch(db);
  batch.update(ref('meal_requests', r.id), { status: approve ? 'approved' : 'rejected', decidedBy: me.id, decidedAt: now() });
  if (approve) addMeals(batch, r.uid, r.ym, { [r.slot]: { [r.day]: r.count } }, 'request');
  await batch.commit();
}

const decision = (status, reason = '') => ({ status, reason, decidedBy: me.id, decidedAt: now() });
export async function addExpense(e, original) {
  const batch = F.writeBatch(db), item = fresh('expenses');
  batch.set(item, { ...e, status: 'approved', replaces: original?.id || '', createdByName: me.name, ...by() });
  if (original) batch.update(ref('expenses', original.id), { ...decision('replaced'), replacedBy: item.id });
  await batch.commit();
}
export async function decideExpense(e, status, reason = '') {
  const batch = F.writeBatch(db);
  batch.update(ref('expenses', e.id), decision(status, reason));
  if (status === 'approved' && e.replaces) batch.update(ref('expenses', e.replaces), { ...decision('replaced'), replacedBy: e.id });
  await batch.commit();
}
export const objections = ym => docs('expense_objections', where('ym', ym));
export const reply = (o, text) => F.updateDoc(ref('expense_objections', o.id), { reply: text, repliedBy: me.id, repliedByName: me.name });

export async function uploadReceipt(url, file) {
  const image = await createImageBitmap(file);
  const scale = Math.min(1, 1600 / Math.max(image.width, image.height));
  const canvas = Object.assign(document.createElement('canvas'), { width: image.width * scale, height: image.height * scale });
  canvas.getContext('2d').drawImage(image, 0, 0, canvas.width, canvas.height);
  return (await script(url, { action: 'upload', data: canvas.toDataURL('image/jpeg', 0.7).split(',')[1] })).id;
}
export async function receipt(url, id) {
  return 'data:image/jpeg;base64,' + (await script(url, { action: 'get', id })).data;
}
async function script(url, body) {
  body.token = await auth.currentUser.getIdToken();
  const result = await (await fetch(url, { method: 'POST', headers: { 'Content-Type': 'text/plain' }, body: JSON.stringify(body) })).json();
  if (result.error) throw new Error(result.error);
  return result;
}

export const addPayment = (uid, name, ym, amount, method, note) => F.addDoc(F.collection(db, 'payments'),
  { uid, name, ym, day: L.today().day, amount, method, note, status: 'verified', dispute: '', reply: '', createdByName: me.name, ...by() });
export const decidePayment = (p, status, reason = '') => F.updateDoc(ref('payments', p.id), decision(status, reason));
export const replyPayment = (p, text) => F.updateDoc(ref('payments', p.id), { reply: text, repliedByName: me.name });
export const setOpening = (ym, uid, amount) => F.setDoc(ref('opening_balances', `${ym}_${uid}`), { ym, uid, amount, ...by() });
export const addAdjustment = (ym, uid, name, refYm, amount, reason) => F.addDoc(F.collection(db, 'adjustments'),
  { ym, refYm, uid, name, amount, reason, createdByName: me.name, ...by() });

export async function saveMonth(ym, c) {
  const batch = F.writeBatch(db), log = fresh('audit_logs');
  const data = { members: c.members, charges: c.charges, weights: c.weights, budget: c.budget, dueDay: c.dueDay,
    openingCash: c.openingCash, lastAuditId: log.id, updatedBy: me.id };
  if (c.actualCash != null) data.actualCash = c.actualCash;
  batch.set(log, { action: 'month_config', targetId: String(ym), after: data, ...by() });
  batch.set(ref('month_configs', ym), { ...data, updatedAt: now() });
  await batch.commit();
}

/** New month = previous month's settings plus current active members. */
export async function prepareMonth(d) {
  const previous = await one('month_configs', L.shiftMonth(d.ym, -1));
  const c = d.config || { charges: previous?.charges || L.DEFAULT_CHARGES,
    weights: previous?.weights || Object.fromEntries(L.SLOT_IDS.map(s => [s, L.DEFAULT_SLOTS[s].weight])),
    budget: previous?.budget ?? 3000, dueDay: previous?.dueDay ?? 10, openingCash: 0, members: {} };
  const members = { ...c.members };
  for (const u of d.members.filter(u => u.status === 'active' && !members[u.id])) {
    const joined = L.today(u.createdAt?.toMillis?.() ?? Date.now());
    members[u.id] = { name: u.name, custom: 1,
      days: joined.ym === d.ym ? L.daysIn(d.ym) - joined.day + 1 : L.daysIn(d.ym) };
  }
  await saveMonth(d.ym, { ...c, members });
}

export const saveMealConfig = async slots => {
  const pick = keys => Object.fromEntries(L.SLOT_IDS.map(id => [id, Object.fromEntries(keys.map(k => [k, slots[id][k]]))]));
  await F.setDoc(ref('mess_config', 'meals'), pick(['name', 'enabled', 'weight', 'rice']));
  await F.setDoc(ref('mess_config', 'deadlines'), pick(['before', 'minute']));
};
export const saveMarketConfig = c => F.setDoc(ref('mess_config', 'market'), c);

/** Same steps as closeMonth() in AccountStore.kt: read from the server, then one atomic batch. */
export async function closeMonth(ym, incomingMeal, incomingMarket) {
  const next = L.shiftMonth(ym, 1), t = L.today();
  if (!(ym < t.ym || (ym === t.ym && t.day === L.daysIn(ym)))) throw new Error('A month can be closed only on its last day or later');
  const server = async (c, id) => { const s = await F.getDocFromServer(ref(c, id)); return s.exists() ? s.data() : null; };
  const list = async (c, ...f) => (await F.getDocsFromServer(F.query(F.collection(db, c), ...f))).docs.map(x => ({ id: x.id, ...x.data() }));
  const of = c => list(c, where('ym', ym));
  if (await server('closings', ym)) throw new Error('Already closed');
  const before = L.shiftMonth(ym, -1);
  if (await server('month_configs', before) && !(await server('closings', before))) throw new Error('Close the previous month first');
  const config = await server('month_configs', ym);
  if (!config) throw new Error('Month is not started');
  const [expenses, payments, requests, meals, openings, adjustments, ledger, types, members, market, nextConfig] =
    await Promise.all([of('expenses'), of('payments'), list('meal_requests', where('status', 'pending')), of('meals'),
      of('opening_balances'), of('adjustments'), of('rice_ledger'), server('mess_config', 'meals'), list('users'),
      server('mess_config', 'market'), server('month_configs', next)]);
  if ([...expenses, ...payments].some(x => x.status === 'pending') || requests.some(r => r.ym === ym))
    throw new Error('Decide all pending expenses, payments and meal requests first');
  const mealMap = Object.fromEntries(meals.map(m => [m.uid, m]));
  const people = Object.entries(config.members).map(([uid, m]) => ({ uid, days: m.days, custom: m.custom,
    weighted: L.sum(L.SLOT_IDS.map(s => L.mealTotal(mealMap[uid], s) * (config.weights[s] ?? 100))) }));
  const approved = expenses.filter(e => e.status === 'approved');
  const verified = payments.filter(p => p.status === 'verified');
  const spent = byKey(approved, 'category', 'total');
  const account = L.calculate(people, config.charges, spent,
    Object.entries(market.categories).filter(([, v]) => v.meal).map(([k]) => k));
  const names = Object.fromEntries([...members.map(m => [m.id, m.name]),
    ...Object.entries(config.members).map(([k, v]) => [k, v.name])]);
  const given = byKey(ledger, 'uid', 'amount');
  const rows = L.snapshots(account, names, Object.fromEntries(openings.map(o => [o.uid, o.amount])),
    byKey(verified, 'uid', 'amount'), byKey(adjustments, 'uid', 'amount'));
  const expected = config.openingCash + L.sum(verified.filter(p => p.method === 'cash').map(p => p.amount))
    - L.sum(approved.filter(e => e.payment === 'cash').map(e => e.total));
  const holders = role => Object.fromEntries(members.filter(m => m.status === 'active' && m.roles.includes(role)).map(m => [m.id, m.name]));

  const batch = F.writeBatch(db), log = fresh('audit_logs'), nextLog = fresh('audit_logs');
  batch.set(log, { action: 'month_close', targetId: String(ym), ...by() });
  const summary = { ym, mealCost: account.mealCost, totalWeighted: account.totalWeighted, rate: account.rate,
    spent: L.sum(Object.values(spent)), cashExpected: expected,
    mealManagers: holders('meal_manager'), marketManagers: holders('market_manager'),
    nextMealManagers: Object.fromEntries(incomingMeal.map(u => [u.id, u.name])),
    nextMarketManagers: Object.fromEntries(incomingMarket.map(u => [u.id, u.name])),
    closedBy: me.id, closedByName: me.name, closedAt: now() };
  if (config.actualCash != null) summary.cashActual = config.actualCash;
  batch.set(ref('closings', ym), summary);
  for (const s of rows) {
    const riceUsed = L.sum(L.SLOT_IDS.map(id => L.mealTotal(mealMap[s.uid], id) * (types?.[id]?.rice ?? L.DEFAULT_SLOTS[id].rice)));
    batch.set(ref('closing_members', `${ym}_${s.uid}`), { ym, ...s, riceGiven: given[s.uid] || 0, riceUsed });
    batch.set(ref('opening_balances', `${next}_${s.uid}`), { ym: next, uid: s.uid, amount: s.due, ...by() });
  }
  batch.set(nextLog, { action: 'month_config', targetId: String(next), ...by() });
  const stamp = { openingCash: config.actualCash ?? expected, lastAuditId: nextLog.id, updatedBy: me.id, updatedAt: now() };
  if (nextConfig) batch.set(ref('month_configs', next), stamp, { merge: true });
  else {
    const active = members.filter(m => m.status === 'active').map(m => m.id);
    const { actualCash, ...copy } = config;
    copy.members = Object.fromEntries(Object.entries(config.members).filter(([id]) => active.includes(id))
      .map(([id, m]) => [id, { name: m.name, custom: m.custom, days: L.daysIn(next) }]));
    batch.set(ref('month_configs', next), { ...copy, ...stamp });
  }
  await batch.commit();
}

export const accepts = ym => docs('handover_accepts', where('ym', ym));
export const auditLogs = () => docs('audit_logs', F.orderBy('createdAt', 'desc'), F.limit(200));

export const COLLECTIONS = ['users', 'mess_config', 'month_configs', 'meals', 'meal_logs', 'meal_requests', 'rice_ledger',
  'expenses', 'market_duties', 'expense_objections', 'payments', 'opening_balances', 'adjustments', 'closings',
  'closing_members', 'handover_accepts', 'delegates', 'audit_logs'];
export async function exportAll() {
  const data = {};
  for (const c of COLLECTIONS) data[c] = await docs(c);
  return { app: 'MessMate', version: 1, exportedAt: new Date().toISOString(), data };
}
