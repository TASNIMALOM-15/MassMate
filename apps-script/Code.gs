// MessMate receipt + push service.
// 1) Fill API_KEY and PROJECT_ID (Firebase console > Project settings > General).
// 2) Push needs a service account: Project settings > Service accounts > Generate new private key,
//    then in Apps Script: Project Settings > Script properties > add SERVICE_ACCOUNT = the whole JSON.
// 3) Deploy > New deployment > Web app (Execute as: Me, Access: Anyone) and paste the URL into PushConfig.URL (Push.kt).
const API_KEY = 'PASTE_WEB_API_KEY';
const PROJECT_ID = 'PASTE_PROJECT_ID';
const FS = 'https://firestore.googleapis.com/v1/projects/' + PROJECT_ID + '/databases/(default)/documents';

function doPost(e) {
  try {
    const body = JSON.parse(e.postData.contents);
    // push actions are checked against the Firestore data itself
    if (body.action === 'notify_join') return reply(notifyJoin(callerUid(body.token)));
    if (body.action === 'notify_user') return reply(notifyUser(callerUid(body.token), body));
    requireActiveMember(body.token);
    const folder = receiptsFolder();
    if (body.action === 'upload') {
      if (!body.data || body.data.length > 2000000) throw new Error('Image too large');
      const blob = Utilities.newBlob(Utilities.base64Decode(body.data), 'image/jpeg', Date.now() + '.jpg');
      return reply({ id: folder.createFile(blob).getId() });
    }
    if (body.action === 'get') {
      const file = DriveApp.getFileById(body.id);
      const parents = file.getParents();
      // never serve anything outside the receipts folder
      if (!parents.hasNext() || parents.next().getId() !== folder.getId()) throw new Error('Not a receipt');
      return reply({ data: Utilities.base64Encode(file.getBlob().getBytes()) });
    }
    throw new Error('Unknown action');
  } catch (err) {
    return reply({ error: String(err.message || err) });
  }
}

function callerUid(token) {
  const who = JSON.parse(UrlFetchApp.fetch(
    'https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=' + API_KEY,
    { method: 'post', contentType: 'application/json', payload: JSON.stringify({ idToken: token }) }
  ).getContentText());
  return who.users[0].localId;
}

function requireActiveMember(token) {
  const uid = callerUid(token);
  const doc = JSON.parse(UrlFetchApp.fetch(FS + '/users/' + uid, { headers: { Authorization: 'Bearer ' + token } }).getContentText());
  if (doc.fields.status.stringValue !== 'active') throw new Error('Not allowed');
}

// ---------------- push (FCM) ----------------

function str(f, k) { return f && f[k] && f[k].stringValue ? f[k].stringValue : ''; }
function roles(f) { return ((f && f.roles && f.roles.arrayValue.values) || []).map(function (v) { return v.stringValue; }); }

// service-account access token (cached ~50 min)
function adminToken() {
  const cache = CacheService.getScriptCache();
  const hit = cache.get('sa_token');
  if (hit) return hit;
  const sa = JSON.parse(PropertiesService.getScriptProperties().getProperty('SERVICE_ACCOUNT'));
  const now = Math.floor(Date.now() / 1000);
  const enc = function (o) { return Utilities.base64EncodeWebSafe(JSON.stringify(o)).replace(/=+$/, ''); };
  const unsigned = enc({ alg: 'RS256', typ: 'JWT' }) + '.' + enc({
    iss: sa.client_email, aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600,
    scope: 'https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging'
  });
  const sig = Utilities.base64EncodeWebSafe(Utilities.computeRsaSha256Signature(unsigned, sa.private_key)).replace(/=+$/, '');
  const res = JSON.parse(UrlFetchApp.fetch('https://oauth2.googleapis.com/token', {
    method: 'post', payload: { grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer', assertion: unsigned + '.' + sig }
  }).getContentText());
  cache.put('sa_token', res.access_token, 3000);
  return res.access_token;
}

function adminGet(path) {
  const r = UrlFetchApp.fetch(FS + '/' + path, { headers: { Authorization: 'Bearer ' + adminToken() }, muteHttpExceptions: true });
  return r.getResponseCode() === 200 ? JSON.parse(r.getContentText()) : null;
}

function usersOfMess(messId) {
  const r = JSON.parse(UrlFetchApp.fetch(FS + ':runQuery', {
    method: 'post', contentType: 'application/json', headers: { Authorization: 'Bearer ' + adminToken() },
    payload: JSON.stringify({ structuredQuery: { from: [{ collectionId: 'users' }], limit: 200,
      where: { fieldFilter: { field: { fieldPath: 'messId' }, op: 'EQUAL', value: { stringValue: messId } } } } })
  }).getContentText());
  return r.filter(function (x) { return x.document; }).map(function (x) {
    const id = x.document.name.split('/').pop();
    return { id: id, f: x.document.fields };
  });
}

function pushTo(uid, title, text) {
  const t = adminGet('fcm_tokens/' + uid);
  const token = t && t.fields && str(t.fields, 'token');
  if (!token) return 0;
  const r = UrlFetchApp.fetch('https://fcm.googleapis.com/v1/projects/' + PROJECT_ID + '/messages:send', {
    method: 'post', contentType: 'application/json', headers: { Authorization: 'Bearer ' + adminToken() }, muteHttpExceptions: true,
    payload: JSON.stringify({ message: { token: token, data: { title: String(title).slice(0, 80), body: String(text).slice(0, 200) },
      android: { priority: 'HIGH' } } })
  });
  return r.getResponseCode() === 200 ? 1 : 0;
}

// a person asked to join a mess -> tell that mess's active controllers (max once / 10 min per person)
function notifyJoin(uid) {
  const cache = CacheService.getScriptCache();
  if (cache.get('join_' + uid)) return { sent: 0 };
  cache.put('join_' + uid, '1', 600);
  const me = adminGet('users/' + uid);
  const messId = me && str(me.fields, 'messId');
  if (!messId || str(me.fields, 'status') !== 'pending') throw new Error('No pending request');
  let sent = 0;
  usersOfMess(messId).forEach(function (u) {
    if (str(u.f, 'status') === 'active' && roles(u.f).indexOf('controller') >= 0)
      sent += pushTo(u.id, 'নতুন যোগ দেওয়ার অনুরোধ', str(me.fields, 'name'));
  });
  return { sent: sent };
}

// a manager/controller tells one member of the same mess (legacy mess = users without messId)
function notifyUser(callerId, body) {
  const caller = adminGet('users/' + callerId);
  const target = adminGet('users/' + body.uid);
  if (!caller || !target || str(caller.fields, 'status') !== 'active') throw new Error('Not allowed');
  const r = roles(caller.fields);
  if (!r.some(function (x) { return x === 'controller' || x === 'meal_manager' || x === 'market_manager'; })) throw new Error('Not allowed');
  if (str(caller.fields, 'messId') !== str(target.fields, 'messId')) throw new Error('Not allowed');
  return { sent: pushTo(body.uid, body.title || 'MessMate', body.body || '') };
}

function receiptsFolder() {
  const name = 'MessMate Receipts';
  const it = DriveApp.getFoldersByName(name);
  return it.hasNext() ? it.next() : DriveApp.createFolder(name);
}

function reply(o) {
  return ContentService.createTextOutput(JSON.stringify(o)).setMimeType(ContentService.MimeType.JSON);
}
