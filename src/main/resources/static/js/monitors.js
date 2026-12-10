/**
 * Dashboard: device list, incidents, AI reports and the add/edit dialog.
 */
import { api, el, setUpSignOut, showAlert } from './api.js';

const REFRESH_MS = 30_000;
const STRIP_CHECKS = 60;
const STRIP_DAYS = 90;

const $ = (id) => document.getElementById(id);
const error = $('error');

let monitors = [];
let lastLoaded = '';
let lastStatuses = '';
let openId = null;      // device whose details are showing
let editing = null;     // device being edited, or null when adding

const TYPE_HELP = {
    HTTP: ['Loads the page and expects a normal response.', 'https://example.com'],
    TCP: ['Opens a port on a public server, such as SSH, DNS or a database.', 'server.example.com:22'],
    HEARTBEAT: ['For a PC, Raspberry Pi or home server the cloud cannot reach. The device checks in with a link you get after adding it.', '']
};
const STATUS_TEXT = { UP: 'Up', DOWN: 'Down', PENDING: 'Waiting for first check', PAUSED: 'Paused' };
const SAMPLES = [
    { name: 'Google', type: 'HTTP', target: 'https://www.google.com', intervalMinutes: 1 },
    { name: 'Wayne State website', type: 'HTTP', target: 'https://wayne.edu', intervalMinutes: 1 },
    { name: 'Cloudflare DNS', type: 'TCP', target: '1.1.1.1:53', intervalMinutes: 1 },
    { name: 'Broken server (demo)', type: 'HTTP', target: 'https://this-server-is-down.invalid', intervalMinutes: 1 }
];

// ---------------------------------------------------------------- formatting

const dateTime = (ms) => new Date(ms).toLocaleString([], { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' });

function duration(ms) {
    const minutes = Math.max(1, Math.round(ms / 60_000));
    if (minutes < 60) return `${minutes} min`;
    const hours = Math.floor(minutes / 60);
    if (hours < 24) return `${hours} hr ${minutes % 60} min`;
    return `${Math.floor(hours / 24)} d ${hours % 24} hr`;
}

/** Rounds down, so 99.999% never shows as a perfect 100%. */
function percent(value) {
    return value === 100 ? '100%' : `${(Math.floor(value * 100) / 100).toFixed(2)}%`;
}

const plural = (n, word) => `${n} ${word}${n === 1 ? '' : 's'}`;

// ---------------------------------------------------------------- loading

async function load() {
    try {
        const fresh = await api('/api/monitors');
        showAlert(error, null);
        const serialized = JSON.stringify(fresh);
        if (serialized === lastLoaded) return;
        lastLoaded = serialized;
        monitors = fresh;
        renderBand();
        renderDevices();
        const statuses = fresh.map((m) => m.id + m.status).join();
        if (statuses !== lastStatuses) {
            renderIncidents(await api('/api/incidents'));
            lastStatuses = statuses;
        }
    } catch (err) {
        showAlert(error, err.message);
    }
}

/** Runs a button's action, with the button disabled meanwhile, then reloads. */
async function act(button, action) {
    button.disabled = true;
    try {
        await action();
        await load();
    } catch (err) {
        showAlert(error, err.message);
    } finally {
        button.disabled = false;
    }
}

// ---------------------------------------------------------------- status band

function renderBand() {
    const down = monitors.filter((m) => m.status === 'DOWN');
    const up = monitors.filter((m) => m.status === 'UP');
    const band = $('band');
    band.className = 'band';
    if (monitors.length === 0) {
        $('bandTitle').textContent = 'Nothing to watch yet';
        $('bandText').textContent = 'Add a website, server or device and Watchpost will keep checking it for you.';
    } else if (down.length > 0) {
        band.classList.add('down');
        $('bandTitle').textContent = down.length === 1 ? `${down[0].name} is down` : `${down.length} devices are down`;
        const causes = down.length === 1 ? down[0].lastDetail : down.map((m) => m.name).join(', ');
        $('bandText').textContent = `${causes}. ${up.length} of ${plural(monitors.length, 'device')} up.`;
    } else if (up.length === 0) {
        $('bandTitle').textContent = 'Waiting for the first check';
        $('bandText').textContent = 'Results show up here within a minute or so.';
    } else {
        band.classList.add('up');
        $('bandTitle').textContent = up.length === monitors.length ? 'Everything is up' : `${plural(up.length, 'device')} up`;
        const waiting = monitors.length - up.length;
        $('bandText').textContent = waiting
            ? `Nothing is down. ${plural(waiting, 'device')} paused or waiting.`
            : `Watching ${plural(monitors.length, 'device')}.`;
    }
    document.title = down.length ? `(${down.length} down) Watchpost` : 'Watchpost';
}

// ---------------------------------------------------------------- devices

function renderDevices() {
    const box = $('devices');
    const focused = document.activeElement?.dataset?.focusKey;
    if (monitors.length === 0) {
        const samples = el('button', { type: 'button', text: 'Try it with sample devices' });
        samples.addEventListener('click', () => act(samples, addSamples));
        box.replaceChildren(el('div', { className: 'empty' },
            el('h2', { text: 'Add your first device' }),
            el('p', { text: 'Use the Add device button for something of your own, or load four public sites to see how it works. One of them is broken on purpose.' }),
            samples));
        return;
    }
    const list = el('div', { className: 'devices' });
    for (const monitor of monitors) {
        list.append(renderDevice(monitor));
    }
    box.replaceChildren(list);
    if (focused) {
        box.querySelector(`[data-focus-key="${focused}"]`)?.focus({ preventScroll: true });
    }
}

function renderDevice(m) {
    const isOpen = openId === m.id;
    const row = el('button', {
        type: 'button', className: 'device-row', 'aria-expanded': String(isOpen), 'data-focus-key': `row-${m.id}`
    },
        el('span', {},
            el('span', { className: 'device-name', text: m.name }),
            el('span', { className: `status ${m.status.toLowerCase()}` }, el('i'), el('span', { text: STATUS_TEXT[m.status] }))),
        checkStrip(m),
        figure(m.uptimePercent === null ? '–' : percent(m.uptimePercent), 'uptime'),
        figure(m.averageLatencyMs && m.type !== 'HEARTBEAT' ? `${m.averageLatencyMs} ms` : '–', 'response', 'latency'));
    row.addEventListener('click', () => {
        openId = isOpen ? null : m.id;
        renderDevices();
    });
    return el('div', { className: 'device' }, row, isOpen && renderDetail(m));
}

function figure(value, label, extraClass = '') {
    return el('span', { className: `figure ${extraClass}` }, el('b', { text: value }), el('span', { text: label }));
}

/** One bar per recent check, newest on the right. */
function checkStrip(m) {
    const failed = m.recent.filter((c) => !c.up).length;
    const strip = el('span', {
        className: 'strip', role: 'img',
        'aria-label': m.recent.length ? `Last ${plural(m.recent.length, 'check')}, ${failed} failed` : 'No checks yet'
    });
    for (let i = m.recent.length; i < STRIP_CHECKS; i++) strip.append(el('i'));
    for (const c of m.recent) {
        strip.append(el('i', {
            className: c.up ? 'up' : 'down',
            title: `${dateTime(c.at)}: ${c.up ? (c.ms ? `up, ${c.ms} ms` : 'up') : 'down'}`
        }));
    }
    return strip;
}

/** One bar per calendar day for the last 90 days, the way public status pages show it. */
function dayStrip(m) {
    const byDay = new Map(m.days.map((d) => [d.day, d]));
    const strip = el('div', { className: 'strip tall', role: 'img', 'aria-label': `Daily uptime, ${plural(m.days.length, 'day')} recorded` });
    for (let i = STRIP_DAYS - 1; i >= 0; i--) {
        const date = new Date();
        date.setDate(date.getDate() - i);
        const key = [date.getFullYear(), date.getMonth() + 1, date.getDate()].map((n) => String(n).padStart(2, '0')).join('-');
        const day = byDay.get(key);
        const ratio = day ? day.up / day.total : null;
        strip.append(el('i', {
            className: ratio === null ? '' : ratio === 1 ? 'up' : ratio >= 0.95 ? 'part' : 'down',
            title: day ? `${key}: ${percent(100 * ratio)} of ${plural(day.total, 'check')}` : `${key}: no data`
        }));
    }
    return el('div', {}, strip, el('div', { className: 'strip-scale' }, el('span', { text: '90 days ago' }), el('span', { text: 'Today' })));
}

function renderDetail(m) {
    const facts = el('dl', { className: 'facts' });
    const fact = (label, value) => value && facts.append(el('dt', { text: label }), el('dd', { text: value }));
    fact('Address', m.target);
    fact('Checked', { 1: 'Every minute', 60: 'Every hour' }[m.intervalMinutes] || `Every ${m.intervalMinutes} minutes`);
    fact('Last result', m.lastDetail && m.lastCheckedAt && `${m.lastDetail}, ${dateTime(m.lastCheckedAt)}`);
    fact('Status since', m.statusSince && dateTime(m.statusSince));

    const detail = el('div', { className: 'device-detail' }, facts);
    if (m.heartbeatPath) {
        detail.append(
            el('h3', { text: 'Make the device check in' }),
            el('p', { className: 'quiet', text: `On Linux or a Mac, run crontab -e on the device and add this line:` }),
            el('code', { className: 'block', text: `*/${Math.min(m.intervalMinutes, 59)} * * * * curl -fsS "${window.location.origin}${m.heartbeatPath}" > /dev/null` }));
    }
    detail.append(el('h3', { text: 'Daily uptime' }), dayStrip(m));

    const button = (text, key, onClick, className = '') => {
        const b = el('button', { type: 'button', text, className, 'data-focus-key': `${key}-${m.id}` });
        b.addEventListener('click', () => onClick(b));
        return b;
    };
    const actions = el('div', { className: 'actions' });
    if (m.status !== 'PAUSED') {
        actions.append(button('Check now', 'check', (b) => act(b, () => api(`/api/monitors/${m.id}/check`, { method: 'POST' }))));
    }
    actions.append(
        button('Edit', 'edit', () => openDialog(m)),
        button(m.status === 'PAUSED' ? 'Resume' : 'Pause', 'pause', (b) => act(b, () =>
            api(`/api/monitors/${m.id}/paused`, { method: 'PUT', body: { paused: m.status !== 'PAUSED' } }))),
        button('Delete', 'delete', (b) => {
            if (!b.classList.contains('armed')) {
                b.classList.add('armed');
                b.textContent = 'Delete device and its history?';
                return;
            }
            act(b, () => api(`/api/monitors/${m.id}`, { method: 'DELETE' }));
        }, 'danger'));
    detail.append(actions);
    return detail;
}

async function addSamples() {
    for (const sample of SAMPLES) {
        const created = await api('/api/monitors', { method: 'POST', body: sample });
        firstCheck(created);
    }
}

/** Checks a new device right away so the user is not left waiting for the timer. */
function firstCheck(monitor) {
    if (monitor.type !== 'HEARTBEAT') {
        api(`/api/monitors/${monitor.id}/check`, { method: 'POST' }).then(load).catch(() => {});
    }
}

// ---------------------------------------------------------------- add / edit dialog

const dialog = $('deviceDialog');
const form = $('deviceForm');

function updateTypeHelp() {
    const [hint, placeholder] = TYPE_HELP[form.elements.type.value];
    $('typeHint').textContent = hint;
    $('targetField').hidden = form.elements.type.value === 'HEARTBEAT';
    form.elements.target.placeholder = placeholder;
    form.elements.target.required = form.elements.type.value !== 'HEARTBEAT';
}

function openDialog(monitor) {
    editing = monitor;
    form.reset();
    showAlert($('dialogError'), null);
    $('dialogTitle').textContent = monitor ? 'Edit device' : 'Add device';
    $('dialogSave').textContent = monitor ? 'Save changes' : 'Add device';
    form.elements.type.disabled = Boolean(monitor);
    if (monitor) {
        form.elements.name.value = monitor.name;
        form.elements.type.value = monitor.type;
        form.elements.target.value = monitor.target;
        form.elements.intervalMinutes.value = String(monitor.intervalMinutes);
    }
    updateTypeHelp();
    dialog.showModal();
}

form.elements.type.addEventListener('change', updateTypeHelp);
$('addButton').addEventListener('click', () => openDialog(null));
$('dialogCancel').addEventListener('click', () => dialog.close());

form.addEventListener('submit', async (event) => {
    event.preventDefault();
    const body = {
        name: form.elements.name.value.trim(),
        type: form.elements.type.value,
        target: form.elements.target.value.trim(),
        intervalMinutes: Number(form.elements.intervalMinutes.value)
    };
    $('dialogSave').disabled = true;
    try {
        const saved = await api(editing ? `/api/monitors/${editing.id}` : '/api/monitors', { method: editing ? 'PUT' : 'POST', body });
        dialog.close();
        if (!editing) {
            openId = saved.type === 'HEARTBEAT' ? saved.id : openId;
            firstCheck(saved);
        }
        await load();
    } catch (err) {
        showAlert($('dialogError'), err.message);
    } finally {
        $('dialogSave').disabled = false;
    }
});

// ---------------------------------------------------------------- incidents

function renderIncidents(incidents) {
    const box = $('incidents');
    if (incidents.length === 0) {
        box.replaceChildren(el('p', { className: 'quiet', text: 'No outages recorded.' }));
        return;
    }
    const body = el('tbody');
    for (const i of incidents) {
        const ongoing = i.resolvedAt === null;
        body.append(el('tr', {},
            el('td', { text: i.monitorName }),
            el('td', { text: i.cause }),
            el('td', { text: dateTime(i.startedAt) }),
            el('td', { className: ongoing ? 'ongoing' : '', text: ongoing ? 'Still down' : duration(i.resolvedAt - i.startedAt) })));
    }
    const head = el('tr', {}, ...['Device', 'Cause', 'Started', 'Lasted'].map((text) => el('th', { scope: 'col', text })));
    box.replaceChildren(el('table', {}, el('thead', {}, head), body));
}

// ---------------------------------------------------------------- AI reports

function renderReport(report, open) {
    const body = el('div', { className: 'markdown-body' });
    body.innerHTML = report.html; // rendered and escaped by the server
    const details = el('details', { className: 'report' },
        el('summary', { text: report.title }, el('span', { text: dateTime(report.createdAt) })), body);
    details.open = open;
    return details;
}

$('reportForm').addEventListener('submit', async (event) => {
    event.preventDefault();
    const button = $('reportButton');
    button.disabled = true;
    button.textContent = 'Writing…';
    showAlert(error, null);
    try {
        const body = Object.fromEntries(new FormData(event.target));
        $('reports').prepend(renderReport(await api('/ai/report', { method: 'POST', body }), true));
    } catch (err) {
        showAlert(error, err.message);
        error.scrollIntoView({ block: 'center' });
    } finally {
        button.disabled = false;
        button.textContent = 'Write report';
    }
});

// ---------------------------------------------------------------- start

setUpSignOut();
await load();
setInterval(() => { if (!document.hidden) load(); }, REFRESH_MS);
document.addEventListener('visibilitychange', () => { if (!document.hidden) load(); });
try {
    $('reports').append(...(await api('/ai/reports')).map((report) => renderReport(report, false)));
} catch (err) {
    showAlert(error, err.message);
}
