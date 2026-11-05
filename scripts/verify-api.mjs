const BASE = 'http://localhost:8080';
const PASSWORD = 'Hospital@2026';
let pass = 0, fail = 0;

function check(name, ok, detail) {
  if (ok) { pass++; console.log(`PASS  ${name}${detail ? '  -> ' + detail : ''}`); }
  else { fail++; console.log(`FAIL  ${name}  -> ${detail}`); }
}

async function req(method, path, { token, body } = {}) {
  const headers = {};
  if (token) headers.Authorization = 'Bearer ' + token;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(BASE + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* not JSON */ }
  return { status: res.status, json, text };
}

async function login(who) {
  const r = await req('POST', '/auth/login', { body: { email: who + '@example.com', password: PASSWORD } });
  if (r.status !== 200 || !r.json?.accessToken) throw new Error(`login failed for ${who}: ${r.status} ${r.text}`);
  return r.json;
}

function dateOffset(days) {
  const d = new Date();
  d.setDate(d.getDate() + days);
  return d.toISOString().slice(0, 10);
}

const tokens = {};
for (const who of ['admin', 'reception', 'doctor1', 'patient1']) {
  tokens[who] = (await login(who)).accessToken;
}

// ---- auth ----
check('login rejects a bad password', (await req('POST', '/auth/login', { body: { email: 'admin@example.com', password: 'wrong' } })).status === 401);
check('unknown email gets the same 401', (await req('POST', '/auth/login', { body: { email: 'ghost@example.com', password: PASSWORD } })).status === 401);
check('anonymous request is 401', (await req('GET', '/api/patients')).status === 401);
check('a garbage token is 401', (await req('GET', '/api/patients', { token: 'not.a.jwt' })).status === 401);
const me = await req('GET', '/auth/me', { token: tokens.patient1 });
check('GET /auth/me returns the token subject', me.status === 200 && me.json?.email === 'patient1@example.com', `role=${me.json?.role}`);

// ---- read paths ----
const doctorsPage = await req('GET', '/api/doctors?page=0&size=50', { token: tokens.reception });
check('reception lists doctors', doctorsPage.status === 200 && doctorsPage.json.totalElements >= 8, `total=${doctorsPage.json?.totalElements}`);
const patientsPage = await req('GET', '/api/patients?page=0&size=50', { token: tokens.reception });
check('reception searches patients', patientsPage.status === 200 && patientsPage.json.totalElements >= 16, `total=${patientsPage.json?.totalElements}`);
const firstName = patientsPage.json.content[0].name.split(' ')[0];
const byName = await req('GET', `/api/patients?term=${encodeURIComponent(firstName)}`, { token: tokens.reception });
check('patient search matches on name', byName.status === 200 && byName.json.totalElements >= 1, `"${firstName}" hits=${byName.json?.totalElements}`);
const paged = await req('GET', '/api/patients?page=0&size=3&sort=name,asc', { token: tokens.reception });
const sortedNames = (paged.json?.content || []).map(p => p.name);
check('pagination honours size and sort', paged.status === 200 && sortedNames.length === 3
  && JSON.stringify(sortedNames) === JSON.stringify([...sortedNames].sort()), sortedNames.join(' | '));
check('an unmatched search is an empty page', (await req('GET', '/api/patients?term=zzzznosuchpatient', { token: tokens.reception })).json?.totalElements === 0);
const badEnum = await req('GET', '/api/patients?gender=NOTAGENDER', { token: tokens.reception });
check('an unknown enum parameter is a 4xx, not a 500', badEnum.status >= 400 && badEnum.status < 500, String(badEnum.status));
const missing = await req('GET', '/api/patients/999999', { token: tokens.reception });
check('a missing id is 404', missing.status === 404, missing.json?.message);

// ---- role and row level access ----
const own = await req('GET', '/api/patients/me', { token: tokens.patient1 });
check('patient reads own profile', own.status === 200, own.json?.name);
const otherId = patientsPage.json.content.find(p => p.id !== own.json?.id)?.id;
const peek = await req('GET', `/api/patients/${otherId}`, { token: tokens.patient1 });
check('patient reading another patient is 403', peek.status === 403, peek.json?.message);
check('patient cannot read the audit trail', (await req('GET', '/api/audit/records/1', { token: tokens.patient1 })).status === 403);
const doctorBills = await req('GET', '/api/invoices', { token: tokens.doctor1 });
check('doctor is refused billing', doctorBills.status === 403, doctorBills.json?.message);
const doctorSelf = await req('GET', '/api/doctors/me', { token: tokens.doctor1 });
check('a doctor resolves their own record', doctorSelf.status === 200, `${doctorSelf.json?.name} id=${doctorSelf.json?.id}`);
const doctorPatients = await req('GET', '/api/patients?page=0&size=100', { token: tokens.doctor1 });
check('a doctor listing patients is auto-scoped to own', doctorPatients.status === 200
  && doctorPatients.json.totalElements < patientsPage.json.totalElements,
  `doctor1 sees ${doctorPatients.json?.totalElements} of ${patientsPage.json?.totalElements} without sending a filter`);
const foreignFilter = await req('GET', `/api/patients?doctorId=${doctorsPage.json.content.find(d => d.id !== doctorSelf.json?.id).id}`, { token: tokens.doctor1 });
check('a doctor asking for another register is 403', foreignFilter.status === 403, foreignFilter.json?.message);
const probe = await req('POST', '/api/patients', { token: tokens.reception, body: {
  name: 'Verify Probe', dateOfBirth: '1990-04-04', gender: 'MALE', phone: '9000000001', email: 'verify.probe@example.com' } });
check('reception can register a patient', probe.status === 201, `id=${probe.json?.id}`);
const dup = await req('POST', '/api/patients', { token: tokens.reception, body: {
  name: 'Duplicate Probe', dateOfBirth: '1990-04-04', gender: 'MALE', phone: '9000000002', email: 'verify.probe@example.com' } });
check('a duplicate patient email is 409', dup.status === 409, dup.json?.message);
const invalid = await req('POST', '/api/patients', { token: tokens.reception, body: {
  name: '', dateOfBirth: '2030-01-01', gender: 'OTHER', phone: '12', email: 'not-an-email' } });
check('field validation reports each violation', invalid.status === 400 && (invalid.json?.violations || []).length >= 4,
  (invalid.json?.violations || []).map(v => v.field).join(','));
check('a patient cannot register a patient', (await req('POST', '/api/patients', { token: tokens.patient1, body: {
  name: 'Nope', dateOfBirth: '1990-04-04', gender: 'MALE', phone: '9000000003', email: 'nope@example.com' } })).status === 403);

// ---- slot generation ----
const probeDoctor = doctorsPage.json.content[0];
async function slotsOn(doctorId, date) {
  const r = await req('GET', `/api/appointments/availability?doctorId=${doctorId}&date=${date}`, { token: tokens.reception });
  return r.status === 200 ? r.json : [];
}
let farDate = null, allSlots = null, far = null, farOffset = null;
for (let i = 3; i <= 20 && !far; i++) {
  const date = dateOffset(i);
  const day = await slotsOn(probeDoctor.id, date);
  const free = day.filter(s => s.available);
  if (free.length >= 3) { farDate = date; farOffset = i; allSlots = day; far = free; }
}
check('availability generates a slot grid', !!far, far ? `${allSlots.length} slots on ${farDate} for ${probeDoctor.name}, ${far.length} free, first ${far[0].start}` : 'none in 20 days');
check('unavailable slots carry a reason', allSlots ? allSlots.every(s => s.available || s.reason) : false,
  allSlots ? [...new Set(allSlots.filter(s => !s.available).map(s => s.reason))].join(' | ') || 'all open' : 'n/a');
const past = await req('GET', `/api/appointments/availability?doctorId=${probeDoctor.id}&date=2020-01-01`, { token: tokens.reception });
check('a past date is refused, not an empty success', past.status >= 400, `${past.status} ${past.json?.message}`);
const ghostDoctor = await req('GET', `/api/appointments/availability?doctorId=999999&date=${farDate}`, { token: tokens.reception });
check('availability for an unknown doctor is 404', ghostDoctor.status === 404, ghostDoctor.json?.message);

// slots that start inside the next 24 hours, for the patient notice rule
const urgentSlots = [];
for (let i = 0; i <= 3 && urgentSlots.length < 8; i++) {
  const date = dateOffset(i);
  for (const s of await slotsOn(probeDoctor.id, date)) {
    if (!s.available) continue;
    const lead = new Date(s.start).getTime() - Date.now();
    if (lead > 0 && lead < 24 * 3600 * 1000) urgentSlots.push({ slot: s.start, date });
  }
}
const urgent = urgentSlots[0] || null;

// ---- booking ----
const slot = far[0].start;
const book = await req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: probeDoctor.id, patientId: own.json.id, slotStart: slot, reason: 'API verification' } });
check('reception books a slot', book.status === 201, `${book.json?.status} ${book.json?.slotStart} to ${book.json?.slotEnd}`);
const clash = await req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: probeDoctor.id, patientId: otherId, slotStart: slot, reason: 'clash attempt' } });
check('double booking one doctor+slot is 409', clash.status === 409, clash.json?.message);
const sameDay = await req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: probeDoctor.id, patientId: own.json.id, slotStart: far[1].start, reason: 'second visit same doctor' } });
check('one visit per patient-doctor per day', sameDay.status === 409, sameDay.json?.message);
const overlap = await req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: doctorsPage.json.content[1].id, patientId: own.json.id, slotStart: slot, reason: 'two rooms at once' } });
check('a patient cannot be in two rooms at once', overlap.status === 409, overlap.json?.message);
const pastBook = await req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: probeDoctor.id, patientId: otherId, slotStart: '2020-01-02T10:00:00', reason: 'past' } });
check('booking in the past is 409', pastBook.status === 409, pastBook.json?.message);
const offGrid = await req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: probeDoctor.id, patientId: patientsPage.json.content[3].id, slotStart: slot.slice(0, 14) + '37', reason: 'off grid' } });
check('a slot off the consultation grid is refused', offGrid.status === 409, offGrid.json?.message);
const bookedNow = await req('GET', `/api/appointments/availability?doctorId=${probeDoctor.id}&date=${farDate}`, { token: tokens.patient1 });
const markedSlot = (bookedNow.json || []).find(s => s.start === slot);
check('the grid shows a taken slot as unavailable with a reason', markedSlot && !markedSlot.available && !!markedSlot.reason,
  markedSlot ? `${markedSlot.available} "${markedSlot.reason}"` : 'slot missing from grid');
// The one-visit-per-patient-doctor-per-day rule is already in force on probeDoctor
// today, so the patient's own booking goes to a different doctor on a later date.
let selfBook = null;
for (let d = 1; d <= 8 && !selfBook; d++) {
  for (const cand of doctorsPage.json.content.slice(1, 6)) {
    const free = (await slotsOn(cand.id, dateOffset(farOffset + d))).filter(s => s.available);
    if (!free.length) continue;
    const attempt = await req('POST', '/api/appointments', { token: tokens.patient1, body: {
      doctorId: cand.id, patientId: otherId, slotStart: free[0].start, reason: 'booked by the patient' } });
    if (attempt.status === 201) { selfBook = attempt; break; }
  }
}
check('a patient booking always books themselves', selfBook?.status === 201 && selfBook.json?.patientId === own.json.id,
  selfBook ? `asked for patient ${otherId}, booked for ${selfBook.json?.patientName}` : 'no self-booking succeeded');
const doctorBooks = await req('POST', '/api/appointments', { token: tokens.doctor1, body: {
  doctorId: probeDoctor.id, patientId: otherId, slotStart: far[3] ? far[3].start : far[2].start, reason: 'doctor booking' } });
check('a doctor cannot book a visit', doctorBooks.status === 403, doctorBooks.json?.message);

if (urgent) {
  const moveTarget = far[2].start;
  const near = await req('POST', '/api/appointments', { token: tokens.reception, body: {
    doctorId: probeDoctor.id, patientId: otherId, slotStart: urgent.slot, reason: 'inside the notice window' } });
  const otherMove = await req('PUT', `/api/appointments/${near.json.id}/reschedule`, { token: tokens.patient1, body: {
    slotStart: moveTarget, reason: 'moved by the wrong patient' } });
  check('a patient cannot move another patients visit', otherMove.status === 403, otherMove.json?.message);
  const deskMove = await req('PUT', `/api/appointments/${near.json.id}/reschedule`, { token: tokens.reception, body: {
    slotStart: moveTarget, reason: 'moved by the desk' } });
  check('the desk can move a visit without notice', deskMove.status === 200, `${deskMove.status} ${deskMove.json?.slotStart}`);
  const deskCancel = await req('PUT', `/api/appointments/${near.json.id}/cancel`, { token: tokens.reception, body: { reason: 'desk cancels' } });
  check('the desk can cancel without notice', deskCancel.status === 200 && deskCancel.json?.status === 'CANCELLED', deskCancel.json?.status);
  // stay on probeDoctor so the slot matches the grid these slots came from;
  // today is already taken by the one-visit-per-day rule, so try each near-term slot
  let ownNear = null;
  for (const candidate of urgentSlots) {
    const attempt = await req('POST', '/api/appointments', { token: tokens.patient1, body: {
      doctorId: probeDoctor.id, slotStart: candidate.slot, reason: 'own near-term visit' } });
    if (attempt.status === 201) { ownNear = attempt; break; }
  }
  if (ownNear) {
    const tooLate = await req('PUT', `/api/appointments/${ownNear.json.id}/cancel`, { token: tokens.patient1, body: { reason: 'changed my mind' } });
    check('a patient needs 24h notice to change their own visit', tooLate.status === 403, `${tooLate.status} ${tooLate.json?.message}`);
    await req('PUT', `/api/appointments/${ownNear.json.id}/cancel`, { token: tokens.reception, body: { reason: 'cleanup' } });
  } else {
    check('a patient needs 24h notice to change their own visit', false, 'no near-term slot was bookable for the patient');
  }
} else {
  check('a slot inside the 24h window exists to test the notice rule', false, 'none found');
}

const cancelled = await req('PUT', `/api/appointments/${book.json.id}/cancel`, { token: tokens.reception, body: { reason: 'cleanup' } });
check('cancelling frees the slot', cancelled.status === 200 && cancelled.json?.status === 'CANCELLED', cancelled.json?.status);
const rebooked = await req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: probeDoctor.id, patientId: otherId, slotStart: slot, reason: 're-book after cancel' } });
check('a cancelled slot is bookable again', rebooked.status === 201, `${rebooked.status}`);
const firstCancel = await req('PUT', `/api/appointments/${rebooked.json.id}/cancel`, { token: tokens.reception, body: { reason: 'first' } });
check('the desk frees the race slot', firstCancel.status === 200, String(firstCancel.status));
const twice = await req('PUT', `/api/appointments/${rebooked.json.id}/cancel`, { token: tokens.reception, body: { reason: 'again' } });
check('cancelling twice is refused', twice.status === 409, `${twice.status} ${twice.json?.message}`);
const completeFuture = selfBook ? await req('PUT', `/api/appointments/${selfBook.json.id}/complete`, { token: tokens.reception }) : null;
check('a visit cannot be closed before its slot ends', completeFuture?.status === 400, completeFuture?.json?.message);

const racers = await Promise.all(Array.from({ length: 10 }, (_, i) => req('POST', '/api/appointments', { token: tokens.reception, body: {
  doctorId: probeDoctor.id, patientId: patientsPage.json.content[i].id, slotStart: slot, reason: 'race ' + i } })));
const created = racers.filter(r => r.status === 201).length;
const conflicted = racers.filter(r => r.status === 409).length;
const odd = racers.filter(r => r.status !== 201 && r.status !== 409);
check('exactly one of ten concurrent bookings wins', created === 1 && conflicted === 9 && odd.length === 0,
  `created=${created} 409=${conflicted} other=${odd.map(r => r.status + ':' + r.json?.message).join(' / ')}`);
const winner = racers.find(r => r.status === 201)?.json;
const gridAfterRace = (await slotsOn(probeDoctor.id, farDate)).find(s => s.start === slot);
check('the winner holds the slot', gridAfterRace && !gridAfterRace.available && winner, `booked by ${gridAfterRace?.appointmentId ? 'appointment ' + gridAfterRace.appointmentId : '?'}`);

const daySheet = await req('GET', `/api/appointments/day-sheet?doctorId=${probeDoctor.id}&date=${farDate}`, { token: tokens.reception });
check('day sheet lists that day for staff', daySheet.status === 200 && daySheet.json.length >= 1, `${daySheet.json?.length} scheduled`);
const otherDoctorId = doctorsPage.json.content.find(d => d.id !== doctorSelf.json?.id).id;
const doctorSheet = await req('GET', `/api/appointments/day-sheet?doctorId=${otherDoctorId}&date=${farDate}`, { token: tokens.doctor1 });
check('a doctor cannot open another day sheet', doctorSheet.status === 403, doctorSheet.json?.message);
check('a doctor can open their own day sheet', (await req('GET', `/api/appointments/day-sheet?doctorId=${doctorSelf.json.id}&date=${farDate}`, { token: tokens.doctor1 })).status === 200);
const byStatus = await req('GET', '/api/appointments?status=CANCELLED&page=0&size=50', { token: tokens.reception });
check('appointments filter by status', byStatus.status === 200 && byStatus.json.content.every(a => a.status === 'CANCELLED'), `cancelled=${byStatus.json?.totalElements}`);
const byRange = await req('GET', `/api/appointments?from=${farDate}&to=${farDate}&page=0&size=50`, { token: tokens.reception });
check('appointments filter by date range', byRange.status === 200 && byRange.json.content.every(a => a.slotStart.startsWith(farDate)), `rows=${byRange.json?.totalElements}`);
const patientAppts = await req('GET', '/api/appointments?page=0&size=50', { token: tokens.patient1 });
check('a patient only sees own appointments', patientAppts.status === 200 && patientAppts.json.content.every(a => a.patientId === own.json.id), `rows=${patientAppts.json?.totalElements}`);
check('a patient cannot ask for another patient list', (await req('GET', `/api/appointments?patientId=${otherId}`, { token: tokens.patient1 })).status === 403);
check('a doctor cannot ask for another doctor list', (await req('GET', `/api/appointments?doctorId=${otherDoctorId}`, { token: tokens.doctor1 })).status === 403);

// ---- records, stale edits, audit ----
const completed = await req('GET', '/api/appointments?status=COMPLETED&page=0&size=100', { token: tokens.reception });
check('staff lists completed visits', completed.status === 200 && completed.json.totalElements >= 12, `completed=${completed.json?.totalElements}`);
const visit = completed.json.content[0];
const treating = await login('doctor' + visit.doctorId);
const history = await req('GET', `/api/records/patients/${visit.patientId}`, { token: treating.accessToken });
check('the treating doctor reads that patient history', history.status === 200 && history.json.totalElements >= 1, `${history.json?.totalElements} records for ${visit.patientName}`);
const record = history.json.content[0];
const opened = await req('GET', `/api/records/${record.id}`, { token: treating.accessToken });
check('the treating doctor opens the note', opened.status === 200, `${opened.json?.doctorName} v${opened.json?.version}`);
const edited = await req('PUT', `/api/records/${record.id}`, { token: treating.accessToken, body: {
  expectedVersion: opened.json.version, vitals: opened.json.vitals, diagnosis: opened.json.diagnosis + ' (reviewed)',
  notes: opened.json.notes, prescription: opened.json.prescription, followUpDate: opened.json.followUpDate } });
check('a doctor edits a note using the version they read', edited.status === 200 && edited.json?.version === opened.json.version + 1,
  `v${opened.json?.version} -> v${edited.json?.version}`);
const stale = await req('PUT', `/api/records/${record.id}`, { token: treating.accessToken, body: {
  expectedVersion: opened.json.version, vitals: opened.json.vitals, diagnosis: 'written over a newer note',
  notes: opened.json.notes, prescription: opened.json.prescription, followUpDate: opened.json.followUpDate } });
check('a stale edit is refused with 409', stale.status === 409, stale.json?.message);
const missingVersion = await req('PUT', `/api/records/${record.id}`, { token: treating.accessToken, body: { diagnosis: 'no version sent' } });
check('an edit without expectedVersion is a validation error', missingVersion.status === 400, (missingVersion.json?.violations || []).map(v => v.field).join(','));
const stranger = await login('doctor' + (visit.doctorId === 1 ? 2 : 1));
const strangerRead = await req('GET', `/api/records/${record.id}`, { token: stranger.accessToken });
check('a doctor with no shared visit cannot read the note', strangerRead.status === 403, strangerRead.json?.message);
check('that doctor cannot edit it either', (await req('PUT', `/api/records/${record.id}`, { token: stranger.accessToken, body: {
  expectedVersion: edited.json.version, diagnosis: 'nope' } })).status === 403);
const adminRead = await req('GET', `/api/records/${record.id}`, { token: tokens.admin });
check('admin is refused clinical free text', adminRead.status === 403, adminRead.json?.message);
const asPatient = await req('GET', `/api/records/${record.id}`, { token: tokens.patient1 });
check('a patient reads only a note about themselves', asPatient.status === (record.patientId === own.json.id ? 200 : 403),
  `${asPatient.status} for patient1 on patient ${record.patientId}`);
const dupRecord = await req('POST', '/api/records', { token: treating.accessToken, body: {
  appointmentId: record.appointmentId, diagnosis: 'second note for one visit' } });
check('one visit has exactly one record', dupRecord.status === 409, dupRecord.json?.message);
const patientHistory = await req('GET', '/api/records/me/history', { token: tokens.patient1 });
check('a patient reads their own history', patientHistory.status === 200, `${patientHistory.json?.totalElements} entries`);
check('a patient cannot read someone elses history', (await req('GET', `/api/records/patients/${visit.patientId}`, { token: tokens.patient1 })).status === 403);
const audit = await req('GET', `/api/audit/records/${record.id}`, { token: tokens.admin });
const actions = [...new Set((audit.json?.content || []).map(l => l.action))];
check('audit trail records reads as well as writes', audit.status === 200 && actions.includes('READ') && actions.includes('WRITE'),
  `${audit.json?.totalElements} entries, actions=${actions.join(',')}`);
const actorRoles = [...new Set((audit.json?.content || []).map(l => `${l.actorRole}:${l.action}`))];
check('audit names the actor role, resource and ip', actorRoles.length >= 1 && (audit.json?.content || []).every(l => l.sourceIp && l.resourceType === 'MEDICAL_RECORD'),
  actorRoles.join(' | '));
check('only admin can query the audit trail', (await req('GET', `/api/audit/records/${record.id}`, { token: treating.accessToken })).status === 403);

// ---- billing ----
const invoices = await req('GET', '/api/invoices?page=0&size=50', { token: tokens.reception });
check('reception lists invoices', invoices.status === 200 && invoices.json.totalElements >= 12, `invoices=${invoices.json?.totalElements}`);
const anyInvoice = invoices.json.content[0];
check('invoice totals are computed server side', Number(anyInvoice.totalAmount) > 0 && anyInvoice.invoiceNumber?.startsWith('INV-'),
  `${anyInvoice.invoiceNumber} ${anyInvoice.totalAmount} ${anyInvoice.status}`);
const unpaidList = invoices.json.content.filter(i => i.status === 'UNPAID');
if (unpaidList.length >= 2) {
  const bill = unpaidList[0];
  const voidable = unpaidList[1];
  const catalogue = await req('GET', '/api/billable-items', { token: tokens.reception });
  const item = catalogue.json[0];
  const added = await req('POST', `/api/invoices/${bill.id}/items`, { token: tokens.reception, body: [{ code: item.code, quantity: 2 }] });
  const expected = Number(bill.totalAmount) + 2 * Number(item.unitPrice);
  check('adding a catalogue item re-prices from the server', added.status === 200 && Math.abs(Number(added.json.totalAmount) - expected) < 0.001,
    `${bill.totalAmount} + 2 x ${item.unitPrice} = ${added.json?.totalAmount} (expected ${expected})`);
  const cheap = await req('POST', `/api/invoices/${bill.id}/items`, { token: tokens.reception, body: [{ code: item.code, quantity: 1, unitPrice: 0.01 }] });
  check('a client-supplied price is ignored', cheap.status === 200 ? Number(cheap.json.totalAmount) > expected : cheap.status === 400,
    `${cheap.status} ${cheap.json?.totalAmount ?? cheap.json?.message}`);
  const unknownCode = await req('POST', `/api/invoices/${bill.id}/items`, { token: tokens.reception, body: [{ code: 'NOPE', quantity: 1 }] });
  check('an unknown catalogue code is refused', unknownCode.status >= 400 && unknownCode.status < 500, `${unknownCode.status} ${unknownCode.json?.message}`);
  const paid = await req('PUT', `/api/invoices/${bill.id}/pay?method=CARD`, { token: tokens.reception });
  check('marking an invoice paid', paid.status === 200 && paid.json?.status === 'PAID', `${paid.json?.status} at ${paid.json?.paidAt}`);
  check('paying twice is refused', (await req('PUT', `/api/invoices/${bill.id}/pay?method=CARD`, { token: tokens.reception })).status === 409);
  check('adding items to a settled invoice is refused', (await req('POST', `/api/invoices/${bill.id}/items`, { token: tokens.reception, body: [{ code: item.code, quantity: 1 }] })).status === 409);
  const paidVoid = await req('PUT', `/api/invoices/${bill.id}/void`, { token: tokens.admin });
  check('a paid invoice cannot be voided', paidVoid.status === 409, paidVoid.json?.message);
  const receptionVoid = await req('PUT', `/api/invoices/${voidable.id}/void`, { token: tokens.reception });
  check('only admin can void an invoice', receptionVoid.status === 403, `${receptionVoid.status} ${receptionVoid.json?.message}`);
  const voided = await req('PUT', `/api/invoices/${voidable.id}/void`, { token: tokens.admin });
  check('admin voids an unpaid invoice', voided.status === 200 && voided.json?.status === 'VOID', `${voided.json?.status}`);
  check('a voided invoice cannot be paid', (await req('PUT', `/api/invoices/${voidable.id}/pay?method=CASH`, { token: tokens.reception })).status === 409);
} else {
  check('two unpaid seeded invoices exist to exercise billing', false, `found ${unpaidList.length}`);
}
const byAppt = await req('GET', `/api/invoices/by-appointment/${visit.id}`, { token: tokens.reception });
check('a completed visit already has its invoice', byAppt.status === 200 && byAppt.json?.appointmentId === visit.id, `${byAppt.json?.invoiceNumber} ${byAppt.json?.totalAmount}`);
const pendingInvoice = await req('GET', `/api/invoices/by-appointment/${winner.id}`, { token: tokens.reception });
check('a visit that has not happened has no invoice', pendingInvoice.status === 404, pendingInvoice.json?.message);
const patientInvoices = await req('GET', '/api/invoices?page=0&size=100', { token: tokens.patient1 });
check('a patient only sees own bills', patientInvoices.status === 200 && patientInvoices.json.content.every(i => i.patientId === own.json.id),
  `${patientInvoices.json?.totalElements} rows`);

// ---- docs and health ----
const openapi = await req('GET', '/v3/api-docs');
const paths = Object.keys(openapi.json?.paths || {}).length;
check('OpenAPI documents every module', openapi.status === 200 && paths >= 20, `paths=${paths}`);
check('swagger ui is served without a token', (await req('GET', '/swagger-ui/index.html')).status === 200);
check('health endpoint is public', (await req('GET', '/actuator/health')).json?.status === 'UP');

// ---- refresh rotation ----
const fresh = await login('patient2');
const rotated = await req('POST', '/auth/refresh', { body: { refreshToken: fresh.refreshToken } });
check('refresh issues a new pair', rotated.status === 200 && rotated.json?.accessToken && rotated.json.refreshToken !== fresh.refreshToken, `${rotated.status}`);
check('the new access token works', (await req('GET', '/auth/me', { token: rotated.json?.accessToken })).status === 200);
const replay = await req('POST', '/auth/refresh', { body: { refreshToken: fresh.refreshToken } });
check('replaying a used refresh token is refused', replay.status === 401, `${replay.status} ${replay.json?.message}`);
const afterReplay = await req('POST', '/auth/refresh', { body: { refreshToken: rotated.json?.refreshToken } });
check('replay revokes the live sessions', afterReplay.status === 401, `${afterReplay.status} ${afterReplay.json?.message}`);
const secondReplay = await req('POST', '/auth/refresh', { body: { refreshToken: rotated.json?.refreshToken } });
check('the revoked session stays revoked', secondReplay.status === 401, `${secondReplay.status} ${secondReplay.json?.message}`);
const signedInAgain = await login('patient2');
check('the user can sign in again after a replay', !!signedInAgain.accessToken, signedInAgain.user?.email);

console.log(`\n${pass} passed, ${fail} failed`);
process.exit(fail === 0 ? 0 : 1);
