/**
 * Runs both the sign-in and create-account pages. The form's data-endpoint says which one it is.
 */
import { api, el, showAlert } from './api.js';

const form = document.getElementById('authForm');
const error = document.getElementById('error');
const button = form.querySelector('button[type="submit"]');

form.addEventListener('submit', async (event) => {
    event.preventDefault();
    showAlert(error, null);
    button.disabled = true;
    try {
        await api(form.dataset.endpoint, { method: 'POST', body: Object.fromEntries(new FormData(form)) });
        window.location.assign('/monitors.html');
    } catch (err) {
        showAlert(error, err.message);
        button.disabled = false;
    }
});

// Decorative heartbeat strip
const strip = document.getElementById('heroStrip');
for (let i = 0; i < 48; i++) {
    strip.append(el('i', { className: i === 31 || i === 32 ? 'down' : '' }));
}
