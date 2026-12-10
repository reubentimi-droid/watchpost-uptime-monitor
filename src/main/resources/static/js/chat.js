/**
 * The assistant. Sends the whole conversation to /ai/chat each turn; the server adds live device data.
 */
import { api, el } from './api.js';

const form = document.getElementById('chatForm');
const input = document.getElementById('chatInput');
const send = document.getElementById('chatSend');
const log = document.getElementById('chatLog');
const suggestions = document.getElementById('suggestions');

/** [{ role: 'USER' | 'ASSISTANT', content: string }] */
let history = [];

/** USER text is shown as plain text. ASSISTANT content is HTML the server has already escaped. */
function addMessage(role, content) {
    const message = el('div', { className: `msg ${role.toLowerCase()}` });
    if (role === 'USER') {
        message.textContent = content;
    } else {
        const body = el('div', { className: 'markdown-body' });
        body.innerHTML = content;
        message.append(el('strong', { className: 'who', text: 'Watchpost' }), body);
    }
    log.append(message);
    log.scrollTop = log.scrollHeight;
    return message;
}

async function ask(text) {
    suggestions.hidden = true;
    const question = addMessage('USER', text);
    history.push({ role: 'USER', content: text });
    input.disabled = send.disabled = true;
    const waiting = el('p', { className: 'quiet', text: 'Looking at your devices…' });
    log.append(waiting);
    log.scrollTop = log.scrollHeight;

    try {
        const data = await api('/ai/chat', { method: 'POST', body: { messages: history } });
        history.push({ role: 'ASSISTANT', content: data.markdown });
        history = history.slice(-40); // the server accepts at most 50
        waiting.remove();
        addMessage('ASSISTANT', data.html || '<p>No answer came back. Try asking again.</p>');
        if (!data.markdown) {
            history.splice(-2); // blank messages are rejected by the server, so drop this turn
        }
    } catch (err) {
        // Drop the failed turn so the next attempt starts clean, and give the text back
        history.pop();
        question.remove();
        waiting.textContent = err.message;
        input.value = text;
    } finally {
        input.disabled = send.disabled = false;
        input.focus();
    }
}

form.addEventListener('submit', (event) => {
    event.preventDefault();
    const text = input.value.trim();
    if (text) {
        input.value = '';
        ask(text);
    }
});

suggestions.addEventListener('click', (event) => {
    if (event.target.matches('button')) {
        ask(event.target.textContent);
    }
});
