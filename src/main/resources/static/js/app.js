/* ============================================================
   Mini Doodle — Frontend Application (Vanilla JS)
   Demonstrates: JWT Auth, Time Slots, Meetings, Availability,
   RabbitMQ Notifications, Pagination
   ============================================================ */

const API = '/api/v1';

// ---- Application State ----
const state = {
    token: localStorage.getItem('doodle_token'),
    userId: localStorage.getItem('doodle_userId'),
    userEmail: localStorage.getItem('doodle_userEmail'),
    userName: localStorage.getItem('doodle_userName'),
    currentView: 'slots',
    slotsPage: 0,
    meetingsPage: 0,
    notifCount: 0,
    notifPollTimer: null,
};

// ---- API Helper ----
async function api(method, path, body) {
    const opts = {
        method,
        headers: { 'Content-Type': 'application/json' },
    };
    if (state.token) {
        opts.headers['Authorization'] = 'Bearer ' + state.token;
    }
    if (body !== undefined) {
        opts.body = JSON.stringify(body);
    }
    const res = await fetch(API + path, opts);
    if (res.status === 204) return null;
    const data = await res.json().catch(() => null);
    if (!res.ok) {
        const msg = data?.message || data?.error || `HTTP ${res.status}`;
        throw new Error(msg);
    }
    return data;
}

// ============================================================
// AUTHENTICATION
// ============================================================

async function handleLogin(e) {
    e.preventDefault();
    clearError('login-error');
    const email = document.getElementById('login-email').value;
    const password = document.getElementById('login-password').value;
    try {
        const resp = await api('POST', '/auth/login', { email, password });
        saveAuth(resp);
        showApp();
        toast('Logged in successfully', 'success');
    } catch (err) {
        showError('login-error', err.message);
    }
    return false;
}

async function handleRegister(e) {
    e.preventDefault();
    clearError('register-error');
    const name = document.getElementById('reg-name').value;
    const email = document.getElementById('reg-email').value;
    const password = document.getElementById('reg-password').value;
    try {
        const resp = await api('POST', '/auth/register', { name, email, password });
        saveAuth(resp);
        showApp();
        toast('Account created! Welcome, ' + name, 'success');
    } catch (err) {
        showError('register-error', err.message);
    }
    return false;
}

function handleLogout() {
    localStorage.removeItem('doodle_token');
    localStorage.removeItem('doodle_userId');
    localStorage.removeItem('doodle_userEmail');
    localStorage.removeItem('doodle_userName');
    state.token = null;
    state.userId = null;
    if (state.notifPollTimer) clearInterval(state.notifPollTimer);
    showAuth();
    toast('Logged out', 'info');
}

function saveAuth(resp) {
    state.token = resp.token;
    state.userId = resp.userId;
    state.userEmail = resp.email;
    localStorage.setItem('doodle_token', resp.token);
    localStorage.setItem('doodle_userId', resp.userId);
    localStorage.setItem('doodle_userEmail', resp.email);
    // Fetch user name
    api('GET', '/users/' + resp.userId).then(u => {
        state.userName = u.name;
        localStorage.setItem('doodle_userName', u.name);
        document.getElementById('user-info').textContent = u.name + ' (' + u.email + ')';
    }).catch(() => {});
}

// ============================================================
// VIEW MANAGEMENT
// ============================================================

function showAuth() {
    document.getElementById('auth-view').classList.remove('hidden');
    document.getElementById('app-view').classList.add('hidden');
}

function showApp() {
    document.getElementById('auth-view').classList.add('hidden');
    document.getElementById('app-view').classList.remove('hidden');
    document.getElementById('user-info').textContent =
        (state.userName || '') + ' (' + (state.userEmail || '') + ')';

    // Set default dates
    setDefaultDates();

    // Load initial data
    switchView('slots');

    // Start polling notifications
    loadNotifications();
    if (state.notifPollTimer) clearInterval(state.notifPollTimer);
    state.notifPollTimer = setInterval(loadNotifications, 5000);
}

function switchView(viewName) {
    state.currentView = viewName;

    // Update nav
    document.querySelectorAll('.nav-item').forEach(el => {
        el.classList.toggle('active', el.dataset.view === viewName);
    });

    // Update views
    document.querySelectorAll('.view').forEach(el => el.classList.add('hidden'));
    const viewEl = document.getElementById('view-' + viewName);
    if (viewEl) viewEl.classList.remove('hidden');

    // Update title
    const titles = { slots: 'My Time Slots', meetings: 'Meetings', availability: 'Availability', notifications: 'Notifications' };
    document.getElementById('page-title').textContent = titles[viewName] || viewName;

    // Load data for view
    if (viewName === 'slots') loadSlots();
    if (viewName === 'meetings') { loadMeetings(); loadFreeSlots(); loadAllUsers(); }
    if (viewName === 'availability') loadAllUsersForAvailability();
    if (viewName === 'notifications') loadNotifications();
}

function setDefaultDates() {
    const now = new Date();
    const monthStart = new Date(now.getFullYear(), now.getMonth(), 1);
    const monthEnd = new Date(now.getFullYear(), now.getMonth() + 2, 0);

    const fmt = d => d.toISOString().split('T')[0];

    // Slot filters
    document.getElementById('slot-filter-from').value = fmt(monthStart);
    document.getElementById('slot-filter-to').value = fmt(monthEnd);

    // Meeting filters
    document.getElementById('meeting-filter-from').value = fmt(monthStart);
    document.getElementById('meeting-filter-to').value = fmt(monthEnd);

    // Slot creation defaults (tomorrow 9am-10am)
    const tomorrow = new Date(now);
    tomorrow.setDate(tomorrow.getDate() + 1);
    tomorrow.setHours(9, 0, 0, 0);
    const tomorrowEnd = new Date(tomorrow);
    tomorrowEnd.setHours(10, 0, 0, 0);
    document.getElementById('slot-start').value = toLocalDateTimeInput(tomorrow);
    document.getElementById('slot-end').value = toLocalDateTimeInput(tomorrowEnd);

    // Availability defaults
    document.getElementById('avail-from').value = toLocalDateTimeInput(monthStart);
    const avEnd = new Date(monthEnd);
    avEnd.setHours(23, 59, 0, 0);
    document.getElementById('avail-to').value = toLocalDateTimeInput(avEnd);
}

// ============================================================
// TIME SLOTS
// ============================================================

async function handleCreateSlot(e) {
    e.preventDefault();
    const startTime = document.getElementById('slot-start').value;
    const endTime = document.getElementById('slot-end').value;

    if (new Date(startTime) >= new Date(endTime)) {
        toast('Start time must be before end time', 'error');
        return false;
    }

    try {
        await api('POST', '/users/' + state.userId + '/slots', { startTime, endTime });
        toast('Time slot created', 'success');
        loadSlots();
    } catch (err) {
        toast(err.message, 'error');
    }
    return false;
}

async function loadSlots(page) {
    if (page !== undefined) state.slotsPage = page;
    const from = document.getElementById('slot-filter-from').value + 'T00:00:00';
    const to = document.getElementById('slot-filter-to').value + 'T23:59:59';
    const container = document.getElementById('slots-list');

    try {
        const data = await api('GET',
            `/users/${state.userId}/slots?from=${from}&to=${to}&page=${state.slotsPage}&size=10&sort=startTime,asc`);

        if (!data.content || data.content.length === 0) {
            container.innerHTML = '<p class="empty-state">No time slots found. Create one above!</p>';
        } else {
            container.innerHTML = data.content.map(slot => `
                <div class="slot-card">
                    <div class="slot-info">
                        <div>
                            <div class="slot-time">${formatTime(slot.startTime)} — ${formatTime(slot.endTime)}</div>
                            <div class="slot-date">${formatDate(slot.startTime)}</div>
                        </div>
                        <span class="status-badge ${slot.busy ? 'status-busy' : 'status-free'}">
                            ${slot.busy ? 'Busy' : 'Free'}
                        </span>
                    </div>
                    <button class="btn btn-danger btn-sm" onclick="deleteSlot('${slot.id}')" ${slot.busy ? 'disabled title="Cannot delete busy slot"' : ''}>
                        Delete
                    </button>
                </div>
            `).join('');
        }
        renderPagination('slots-pagination', data, loadSlots);
    } catch (err) {
        container.innerHTML = `<p class="empty-state" style="color:var(--danger)">Error: ${err.message}</p>`;
    }
}

async function deleteSlot(slotId) {
    if (!confirm('Delete this time slot?')) return;
    try {
        await api('DELETE', `/users/${state.userId}/slots/${slotId}`);
        toast('Slot deleted', 'success');
        loadSlots();
    } catch (err) {
        toast(err.message, 'error');
    }
}

// ============================================================
// MEETINGS
// ============================================================

async function loadFreeSlots() {
    const select = document.getElementById('meeting-slot');
    const from = document.getElementById('meeting-filter-from').value + 'T00:00:00';
    const to = document.getElementById('meeting-filter-to').value + 'T23:59:59';

    try {
        const data = await api('GET',
            `/users/${state.userId}/slots?from=${from}&to=${to}&busy=false&page=0&size=100&sort=startTime,asc`);

        select.innerHTML = '<option value="">-- Select a free slot --</option>';
        (data.content || []).forEach(slot => {
            const opt = document.createElement('option');
            opt.value = slot.id;
            opt.textContent = `${formatDate(slot.startTime)} ${formatTime(slot.startTime)} — ${formatTime(slot.endTime)}`;
            select.appendChild(opt);
        });
    } catch (err) {
        select.innerHTML = '<option value="">Error loading slots</option>';
    }
}

async function loadAllUsers() {
    const container = document.getElementById('participants-list');
    try {
        const data = await api('GET', '/users?page=0&size=100');
        const others = (data.content || []).filter(u => u.id !== state.userId);
        if (others.length === 0) {
            container.innerHTML = '<p class="muted">No other users. Register another account to add participants.</p>';
        } else {
            container.innerHTML = others.map(u => `
                <label>
                    <input type="checkbox" name="participant" value="${u.id}">
                    ${escapeHtml(u.name)} (${escapeHtml(u.email)})
                </label>
            `).join('');
        }
    } catch (err) {
        container.innerHTML = `<p class="muted" style="color:var(--danger)">Error: ${err.message}</p>`;
    }
}

async function handleBookMeeting(e) {
    e.preventDefault();
    const slotId = document.getElementById('meeting-slot').value;
    const title = document.getElementById('meeting-title').value;
    const description = document.getElementById('meeting-desc').value;

    const checked = document.querySelectorAll('input[name="participant"]:checked');
    const participantIds = Array.from(checked).map(cb => cb.value);

    if (!slotId) { toast('Please select a time slot', 'error'); return false; }
    if (participantIds.length === 0) { toast('Please select at least one participant', 'error'); return false; }

    try {
        await api('POST', '/meetings', {
            slotId,
            organizerId: state.userId,
            title,
            description: description || null,
            participantIds,
        });
        toast('Meeting booked! Notification sent via RabbitMQ.', 'success');
        document.getElementById('meeting-title').value = '';
        document.getElementById('meeting-desc').value = '';
        loadMeetings();
        loadFreeSlots();
        // Trigger notification refresh
        setTimeout(loadNotifications, 1000);
    } catch (err) {
        toast(err.message, 'error');
    }
    return false;
}

async function loadMeetings(page) {
    if (page !== undefined) state.meetingsPage = page;
    const from = document.getElementById('meeting-filter-from').value + 'T00:00:00';
    const to = document.getElementById('meeting-filter-to').value + 'T23:59:59';
    const container = document.getElementById('meetings-list');

    try {
        const data = await api('GET',
            `/users/${state.userId}/meetings?from=${from}&to=${to}&page=${state.meetingsPage}&size=10`);

        if (!data.content || data.content.length === 0) {
            container.innerHTML = '<p class="empty-state">No meetings found. Book one above!</p>';
        } else {
            container.innerHTML = data.content.map(m => `
                <div class="meeting-card">
                    <div class="meeting-header">
                        <span class="meeting-title">${escapeHtml(m.title)}</span>
                        <button class="btn btn-danger btn-sm" onclick="cancelMeeting('${m.id}')">Cancel</button>
                    </div>
                    ${m.description ? `<p class="muted" style="margin-bottom:0.5rem">${escapeHtml(m.description)}</p>` : ''}
                    <div class="meeting-meta">
                        <span>🕐 ${formatDate(m.timeSlot.startTime)} ${formatTime(m.timeSlot.startTime)} — ${formatTime(m.timeSlot.endTime)}</span>
                        <span>👤 ${escapeHtml(m.organizer.name)}</span>
                        <span>👥 ${m.participants.map(p => escapeHtml(p.name)).join(', ')}</span>
                    </div>
                </div>
            `).join('');
        }
        renderPagination('meetings-pagination', data, loadMeetings);
    } catch (err) {
        container.innerHTML = `<p class="empty-state" style="color:var(--danger)">Error: ${err.message}</p>`;
    }
}

async function cancelMeeting(meetingId) {
    if (!confirm('Cancel this meeting? The time slot will be freed.')) return;
    try {
        await api('DELETE', '/meetings/' + meetingId);
        toast('Meeting cancelled. Cancellation notification sent via RabbitMQ.', 'success');
        loadMeetings();
        loadFreeSlots();
        setTimeout(loadNotifications, 1000);
    } catch (err) {
        toast(err.message, 'error');
    }
}

// ============================================================
// AVAILABILITY
// ============================================================

async function loadAllUsersForAvailability() {
    const container = document.getElementById('avail-users');
    try {
        const data = await api('GET', '/users?page=0&size=100');
        const users = data.content || [];
        if (users.length === 0) {
            container.innerHTML = '<p class="muted">No users found.</p>';
        } else {
            container.innerHTML = users.map(u => `
                <label>
                    <input type="checkbox" name="avail-user" value="${u.id}"
                        ${u.id === state.userId ? 'checked' : ''}>
                    ${escapeHtml(u.name)}
                </label>
            `).join('');
        }
    } catch (err) {
        container.innerHTML = `<p class="muted" style="color:var(--danger)">Error: ${err.message}</p>`;
    }
}

async function handleCheckAvailability(e) {
    e.preventDefault();
    const checked = document.querySelectorAll('input[name="avail-user"]:checked');
    const userIds = Array.from(checked).map(cb => cb.value);
    const from = document.getElementById('avail-from').value;
    const to = document.getElementById('avail-to').value;
    const container = document.getElementById('availability-results');

    if (userIds.length === 0) { toast('Select at least one user', 'error'); return false; }

    container.innerHTML = '<p class="muted">Loading availability...</p>';

    try {
        const data = await api('GET',
            `/availability?userIds=${userIds.join(',')}&from=${from}&to=${to}`);

        if (!data.users || data.users.length === 0) {
            container.innerHTML = '<p class="empty-state">No availability data found.</p>';
        } else {
            container.innerHTML = data.users.map(u => `
                <div class="avail-user-card">
                    <div class="avail-user-name">👤 ${escapeHtml(u.userName)}</div>
                    <div class="avail-section-label">Free Slots (${u.freeSlots.length})</div>
                    <div class="avail-slots">
                        ${u.freeSlots.length === 0 ? '<span class="muted">None</span>' :
                            u.freeSlots.map(s => `<span class="avail-slot free">${formatDate(s.startTime)} ${formatTime(s.startTime)}–${formatTime(s.endTime)}</span>`).join('')}
                    </div>
                    <div class="avail-section-label" style="margin-top:0.75rem">Busy Slots (${u.busySlots.length})</div>
                    <div class="avail-slots">
                        ${u.busySlots.length === 0 ? '<span class="muted">None</span>' :
                            u.busySlots.map(s => `<span class="avail-slot busy">${formatDate(s.startTime)} ${formatTime(s.startTime)}–${formatTime(s.endTime)}</span>`).join('')}
                    </div>
                </div>
            `).join('');
            container.innerHTML += '<p class="muted" style="margin-top:0.5rem">⚡ This result is cached in Redis for 30 seconds.</p>';
        }
    } catch (err) {
        container.innerHTML = `<p class="empty-state" style="color:var(--danger)">Error: ${err.message}</p>`;
    }
    return false;
}

// ============================================================
// NOTIFICATIONS (RabbitMQ Events)
// ============================================================

async function loadNotifications() {
    try {
        const data = await api('GET', '/notifications');
        const container = document.getElementById('notifications-list');
        const badge = document.getElementById('notif-badge');

        if (!data || data.length === 0) {
            container.innerHTML = '<p class="empty-state">No notifications yet. Book or cancel a meeting to see RabbitMQ events appear here.</p>';
            badge.classList.add('hidden');
        } else {
            // Update badge
            if (data.length > state.notifCount && state.notifCount > 0) {
                badge.textContent = data.length - state.notifCount;
                badge.classList.remove('hidden');
            }
            state.notifCount = data.length;

            container.innerHTML = data.map(n => {
                const isCreated = n.eventType === 'MEETING_CREATED';
                return `
                    <div class="notif-card ${isCreated ? 'created' : 'cancelled'}">
                        <span class="notif-icon">${isCreated ? '✅' : '❌'}</span>
                        <div class="notif-body">
                            <div class="notif-message">${escapeHtml(n.message)}</div>
                            <div class="notif-details">
                                🕐 ${formatDate(n.startTime)} ${formatTime(n.startTime)} — ${formatTime(n.endTime)}
                                &nbsp;·&nbsp; 👥 ${n.participantNames.map(escapeHtml).join(', ')}
                            </div>
                        </div>
                        <span class="notif-time">${formatTimestamp(n.timestamp)}</span>
                    </div>
                `;
            }).join('');
        }
    } catch (err) {
        // Silently fail on notification polling errors
    }
}

// ============================================================
// UI HELPERS
// ============================================================

function renderPagination(containerId, pageData, loadFn) {
    const container = document.getElementById(containerId);
    if (!pageData || pageData.totalPages <= 1) {
        container.innerHTML = '';
        return;
    }
    const page = pageData.pageable?.pageNumber ?? pageData.number ?? 0;
    const total = pageData.totalPages;
    container.innerHTML = `
        <button ${page <= 0 ? 'disabled' : ''} onclick="${loadFn.name}(${page - 1})">← Prev</button>
        <span class="page-info">Page ${page + 1} of ${total} (${pageData.totalElements} items)</span>
        <button ${page >= total - 1 ? 'disabled' : ''} onclick="${loadFn.name}(${page + 1})">Next →</button>
    `;
}

function toast(message, type) {
    const container = document.getElementById('toast-container');
    const el = document.createElement('div');
    el.className = 'toast ' + (type || 'info');
    el.textContent = message;
    container.appendChild(el);
    setTimeout(() => {
        el.style.animation = 'fadeOut 0.3s ease';
        setTimeout(() => el.remove(), 300);
    }, 3500);
}

function showError(id, msg) {
    document.getElementById(id).textContent = msg;
}
function clearError(id) {
    document.getElementById(id).textContent = '';
}

function formatDate(dt) {
    if (!dt) return '';
    const d = new Date(dt);
    return d.toLocaleDateString('en-US', { weekday: 'short', month: 'short', day: 'numeric', year: 'numeric' });
}
function formatTime(dt) {
    if (!dt) return '';
    const d = new Date(dt);
    return d.toLocaleTimeString('en-US', { hour: '2-digit', minute: '2-digit', hour12: false });
}
function formatTimestamp(ts) {
    if (!ts) return '';
    const d = new Date(ts);
    return d.toLocaleString('en-US', { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false });
}
function toLocalDateTimeInput(d) {
    const pad = n => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${pad(d.getMonth()+1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}
function escapeHtml(str) {
    if (!str) return '';
    return str.replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
}

// ============================================================
// INITIALIZATION
// ============================================================

document.addEventListener('DOMContentLoaded', () => {
    // Auth tab switching
    document.querySelectorAll('.auth-tab').forEach(tab => {
        tab.addEventListener('click', () => {
            document.querySelectorAll('.auth-tab').forEach(t => t.classList.remove('active'));
            tab.classList.add('active');
            const target = tab.dataset.tab;
            document.getElementById('login-form').classList.toggle('hidden', target !== 'login');
            document.getElementById('register-form').classList.toggle('hidden', target !== 'register');
        });
    });

    // Sidebar navigation
    document.querySelectorAll('.nav-item').forEach(item => {
        item.addEventListener('click', () => {
            switchView(item.dataset.view);
            // Clear notification badge when viewing notifications
            if (item.dataset.view === 'notifications') {
                document.getElementById('notif-badge').classList.add('hidden');
            }
        });
    });

    // Start app
    if (state.token) {
        showApp();
    } else {
        showAuth();
    }
});

