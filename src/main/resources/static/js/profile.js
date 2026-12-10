/**
 * Profile page: loads the signed-in user's details from Datastore and saves changes.
 */
import { api, setUpSignOut, showAlert } from './api.js';

const form = document.getElementById('profileForm');
const message = document.getElementById('message');

function show(text, good) {
    message.classList.toggle('good', good);
    showAlert(message, text);
}

function fill(profile) {
    for (const key of ['firstName', 'lastName', 'email', 'username']) {
        document.getElementById(key).value = profile[key];
    }
}

form.addEventListener('submit', async (event) => {
    event.preventDefault();
    try {
        fill(await api('/api/profile', { method: 'PUT', body: Object.fromEntries(new FormData(form)) }));
        show('Changes saved.', true);
    } catch (err) {
        show(err.message, false);
    }
});

setUpSignOut();
try {
    fill(await api('/api/profile'));
} catch (err) {
    show(err.message, false);
}
