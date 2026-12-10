/**
 * Shared helpers: calling the backend, showing errors, signing out.
 */

/**
 * Calls the backend and returns the parsed JSON. Throws an Error with a readable message on failure.
 * If the session has ended, sends the browser to the login page.
 */
export async function api(path, { method = 'GET', body } = {}) {
    let response;
    try {
        response = await fetch(path, {
            method,
            headers: body === undefined ? {} : { 'Content-Type': 'application/json' },
            body: body === undefined ? undefined : JSON.stringify(body)
        });
    } catch {
        throw new Error('Could not reach the server. Check your connection and try again.');
    }
    if (response.status === 401 && !path.startsWith('/api/auth/')) {
        window.location.assign('/login.html');
        return new Promise(() => {}); // the page is navigating away
    }
    if (!response.ok) {
        throw new Error(await errorMessage(response));
    }
    return response.status === 204 ? null : response.json();
}

async function errorMessage(response) {
    try {
        const problem = await response.json();
        return problem.detail || problem.title || `Request failed (${response.status}).`;
    } catch {
        return `Request failed (${response.status}).`;
    }
}

/** Shows a message in an alert box, or hides the box when message is null. */
export function showAlert(element, message) {
    element.textContent = message || '';
    element.hidden = !message;
}

/** Creates an element. Text is always set with textContent, so nothing a user typed can run as HTML. */
export function el(tag, { className, text, ...attributes } = {}, ...children) {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined) node.textContent = text;
    for (const [key, value] of Object.entries(attributes)) {
        node.setAttribute(key, value);
    }
    node.append(...children.filter(Boolean));
    return node;
}

/** Wires the Sign out button in the top bar. */
export function setUpSignOut() {
    document.getElementById('signOut').addEventListener('click', async () => {
        try {
            await api('/api/auth/logout', { method: 'POST' });
        } finally {
            window.location.assign('/login.html');
        }
    });
}
