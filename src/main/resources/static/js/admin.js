/* ===================================================================
   Multiplayer Maze Trivia — Admin Control & God-View Live Monitor
   Phong cách "Cartographer's Ink" — Tuyệt đối không dùng Emoji
   =================================================================== */

let activeRoomCode = null;
let adminWs = null;
let adminHeartbeat = null;
let verifiedAdminPin = '';

const SESSION_PIN_KEY = 'maze_admin_pin';

const adminLockScreen = document.getElementById('adminLockScreen');
const adminMainContainer = document.getElementById('adminMainContainer');
const lockPinInput = document.getElementById('lockPinInput');
const btnUnlockAdmin = document.getElementById('btnUnlockAdmin');
const lockError = document.getElementById('lockError');
const btnLockAdmin = document.getElementById('btnLockAdmin');

const roomControlCard = document.getElementById('roomControlCard');
const displayRoomCode = document.getElementById('displayRoomCode');
const roomStatusBadge = document.getElementById('roomStatusBadge');
const adminTimer = document.getElementById('adminTimer');
const monitorTimer = document.getElementById('monitorTimer');
const btnStartGame = document.getElementById('btnStartGame');
const btnEndGame = document.getElementById('btnEndGame');
const lobbyCard = document.getElementById('lobbyCard');
const lobbyCount = document.getElementById('lobbyCount');
const lobbyList = document.getElementById('lobbyList');
const liveMonitorCard = document.getElementById('liveMonitorCard');
const liveRosterBody = document.getElementById('liveRosterBody');
const adminPodiumCard = document.getElementById('adminPodiumCard');
const adminPodiumList = document.getElementById('adminPodiumList');

const statMoving = document.getElementById('statMoving');
const statTrivia = document.getElementById('statTrivia');
const statEscaped = document.getElementById('statEscaped');
const statEliminated = document.getElementById('statEliminated');

const adminMapCanvas = document.getElementById('adminMapCanvas');
const adminMapCtx = adminMapCanvas ? adminMapCanvas.getContext('2d', { alpha: false }) : null;
const btnAdminToggleNames = document.getElementById('btnAdminToggleNames');
const adminToggleNamesLabel = document.getElementById('adminToggleNamesLabel');
const btnAdminFullscreen = document.getElementById('btnAdminFullscreen');

// Trạng thái God-View Monitor
const godView = {
    w: 35,
    h: 35,
    grid: null,
    minGuards: 9,
    staticCanvas: null,
    hiddenChests: new Set(),
    players: [],
    renderPos: new Map(), // id -> { x, y }
    showNames: true,
    selectedPlayerId: null,
    lastFrameTime: performance.now(),
    lastRosterRender: 0,
    lastTimeStr: ''
};

function showToast(msg) {
    const toast = document.getElementById('toast');
    if (!toast) return;
    toast.textContent = msg;
    toast.style.display = 'block';
    setTimeout(() => { toast.style.display = 'none'; }, 3000);
}

function updateTimers(remMs) {
    if (remMs === undefined) return;
    const sec = Math.max(0, Math.floor(remMs / 1000));
    const m = Math.floor(sec / 60);
    const s = sec % 60;
    const str = `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
    if (str !== godView.lastTimeStr) {
        godView.lastTimeStr = str;
        if (adminTimer) adminTimer.textContent = str;
        if (monitorTimer) monitorTimer.textContent = str;
    }
}

// Nút bật/tắt tên trên bản đồ God-View
if (btnAdminToggleNames) {
    btnAdminToggleNames.addEventListener('click', () => {
        godView.showNames = !godView.showNames;
        if (adminToggleNamesLabel) {
            adminToggleNamesLabel.textContent = godView.showNames ? 'Tên: Bật' : 'Tên: Ẩn';
        }
    });
}

// Nút phóng to toàn màn hình (tiện chiếu lên máy chiếu lớp học)
if (btnAdminFullscreen && liveMonitorCard) {
    btnAdminFullscreen.addEventListener('click', () => {
        if (!document.fullscreenElement) {
            liveMonitorCard.requestFullscreen().catch(() => {});
        } else {
            document.exitFullscreen().catch(() => {});
        }
    });
}

// ===================================================================
// 0. XÁC THỰC MÃ PIN ADMIN & MÀN HÌNH KHÓA
// ===================================================================
function showLockError(msg) {
    if (!lockError) return;
    lockError.textContent = msg;
    lockError.style.display = 'block';
}

function lockAdminPanel() {
    verifiedAdminPin = '';
    try { sessionStorage.removeItem(SESSION_PIN_KEY); } catch (e) {}
    if (adminHeartbeat) {
        clearInterval(adminHeartbeat);
        adminHeartbeat = null;
    }
    if (adminWs) {
        adminWs.close();
        adminWs = null;
    }
    if (adminMainContainer) adminMainContainer.style.display = 'none';
    if (adminLockScreen) adminLockScreen.style.display = 'flex';
    if (lockPinInput) {
        lockPinInput.value = '';
        lockPinInput.focus();
    }
}

async function verifyAndUnlock(pin, silent = false) {
    const trimmed = (pin || '').trim();
    if (!trimmed) {
        if (!silent) showLockError('Vui lòng nhập mã PIN Admin!');
        return false;
    }

    if (btnUnlockAdmin && !silent) btnUnlockAdmin.disabled = true;
    if (lockError) lockError.style.display = 'none';

    try {
        const res = await fetch('/api/admin/verify', {
            method: 'POST',
            headers: { 'X-Admin-Pin': trimmed }
        });

        if (res.ok) {
            verifiedAdminPin = trimmed;
            try { sessionStorage.setItem(SESSION_PIN_KEY, trimmed); } catch (e) {}
            if (adminLockScreen) adminLockScreen.style.display = 'none';
            if (adminMainContainer) adminMainContainer.style.display = 'flex';
            if (lockPinInput) lockPinInput.value = '';
            return true;
        } else {
            try { sessionStorage.removeItem(SESSION_PIN_KEY); } catch (e) {}
            if (!silent) {
                showLockError('Sai mã PIN Admin! Vui lòng kiểm tra lại.');
                if (lockPinInput) lockPinInput.focus();
            }
            return false;
        }
    } catch (e) {
        if (!silent) showLockError('Không thể kết nối máy chủ: ' + e.message);
        return false;
    } finally {
        if (btnUnlockAdmin) btnUnlockAdmin.disabled = false;
    }
}

if (btnUnlockAdmin) {
    btnUnlockAdmin.addEventListener('click', () => {
        verifyAndUnlock(lockPinInput ? lockPinInput.value : '');
    });
}

if (lockPinInput) {
    lockPinInput.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
            e.preventDefault();
            verifyAndUnlock(lockPinInput.value);
        }
    });
}

if (btnLockAdmin) {
    btnLockAdmin.addEventListener('click', () => {
        lockAdminPanel();
        showToast('Đã khóa bảng điều hành Admin.');
    });
}

// Tự kiểm tra phiên trong sessionStorage của tab hiện tại (tab ẩn danh mới luôn rỗng -> bị khóa)
(async () => {
    let saved = '';
    try { saved = sessionStorage.getItem(SESSION_PIN_KEY) || ''; } catch (e) {}
    if (saved) {
        await verifyAndUnlock(saved, true);
    } else if (lockPinInput) {
        lockPinInput.focus();
    }
})();

// 1. Tạo phòng mới qua REST API
document.getElementById('btnCreateRoom').addEventListener('click', async () => {
    const pin = verifiedAdminPin;
    const durationSec = parseInt(document.getElementById('inputDuration').value, 10) || 420;
    const minGuards = parseInt(document.getElementById('inputMinGuards').value, 10) || 9;
    const totalGuards = parseInt(document.getElementById('inputTotalGuards').value, 10) || 18;
    const mapSize = parseInt(document.getElementById('selectMapSize').value, 10) || 35;
    const maxLives = parseInt(document.getElementById('inputMaxLives')?.value, 10) || 5;

    try {
        const res = await fetch('/api/admin/rooms', {
            method: 'POST',
            headers: {
                'Content-Type': 'application/json',
                'X-Admin-Pin': pin
            },
            body: JSON.stringify({ durationSec, minGuards, totalGuards, mapSize, maxLives })
        });

        if (!res.ok) {
            const err = await res.json();
            showToast('Lỗi: ' + (err.error || 'Sai mã PIN Admin'));
            return;
        }

        const data = await res.json();
        activeRoomCode = data.roomCode;
        displayRoomCode.textContent = activeRoomCode;
        roomStatusBadge.textContent = 'WAITING (ĐANG CHỜ)';
        roomStatusBadge.style.color = 'var(--accent-cobalt)';
        godView.lastTimeStr = '';
        updateTimers(durationSec * 1000);

        // Reset trạng thái theo dõi cũ
        godView.grid = null;
        godView.staticCanvas = null;
        godView.players = [];
        godView.renderPos.clear();
        godView.hiddenChests.clear();
        godView.selectedPlayerId = null;

        btnStartGame.disabled = false;
        btnEndGame.disabled = true;

        roomControlCard.style.display = 'flex';
        lobbyCard.style.display = 'flex';
        liveMonitorCard.style.display = 'none';
        adminPodiumCard.style.display = 'none';

        showToast(`Đã tạo phòng ${activeRoomCode} thành công!`);

        // Kết nối WebSocket và gửi ADMIN_SUB
        connectAdminWs(activeRoomCode, pin);

    } catch (e) {
        showToast('Lỗi kết nối máy chủ: ' + e.message);
    }
});

// 2. Sao chép mã phòng
document.getElementById('btnCopyCode').addEventListener('click', () => {
    if (!activeRoomCode) return;
    navigator.clipboard.writeText(activeRoomCode).then(() => {
        showToast('Đã sao chép mã phòng: ' + activeRoomCode);
    });
});

// 3. Bắt đầu trận đấu
btnStartGame.addEventListener('click', async () => {
    if (!activeRoomCode) return;
    const pin = verifiedAdminPin;

    try {
        const res = await fetch(`/api/admin/rooms/${activeRoomCode}/start`, {
            method: 'POST',
            headers: { 'X-Admin-Pin': pin }
        });

        if (res.ok) {
            roomStatusBadge.textContent = 'PLAYING (ĐANG ĐẤU)';
            roomStatusBadge.style.color = 'var(--accent-sage)';
            btnStartGame.disabled = true;
            btnEndGame.disabled = false;
            lobbyCard.style.display = 'none';
            liveMonitorCard.style.display = 'flex';
            adminPodiumCard.style.display = 'flex';
            showToast('Trận đấu đã bắt đầu! Màn hình theo dõi trực tiếp đã mở.');
        } else {
            const err = await res.json();
            showToast('Lỗi: ' + (err.error || 'Không thể bắt đầu'));
        }
    } catch (e) {
        showToast('Lỗi kết nối: ' + e.message);
    }
});

// 4. Kết thúc sớm
btnEndGame.addEventListener('click', async () => {
    if (!activeRoomCode) return;
    if (!confirm('Bạn có chắc muốn kết thúc sớm trận đấu? Toàn bộ sinh viên chưa thoát sẽ bị tính là Hết giờ.')) return;

    const pin = verifiedAdminPin;
    try {
        const res = await fetch(`/api/admin/rooms/${activeRoomCode}/end`, {
            method: 'POST',
            headers: { 'X-Admin-Pin': pin }
        });

        if (res.ok) {
            roomStatusBadge.textContent = 'FINISHED (ĐÃ KẾT THÚC)';
            roomStatusBadge.style.color = 'var(--accent-crimson)';
            btnEndGame.disabled = true;
            showToast('Trận đấu đã kết thúc.');
        }
    } catch (e) {
        showToast('Lỗi kết nối: ' + e.message);
    }
});

// 5. Xuất file CSV Điểm danh
document.getElementById('btnExportCsv').addEventListener('click', () => {
    if (!activeRoomCode) return;
    const pin = verifiedAdminPin;
    const chkSimple = document.getElementById('chkSimpleCsv');
    const simpleParam = (chkSimple && chkSimple.checked) ? '&simple=true' : '';
    window.location.href = `/api/attendance/export?roomCode=${activeRoomCode}&pin=${encodeURIComponent(pin)}${simpleParam}`;
});

// 6. WebSocket Admin Subscription
function connectAdminWs(roomCode, pin) {
    if (adminHeartbeat) {
        clearInterval(adminHeartbeat);
        adminHeartbeat = null;
    }
    if (adminWs) {
        adminWs.close();
    }

    const protocol = window.location.protocol === 'https:' ? 'wss://' : 'ws://';
    const wsUrl = protocol + window.location.host + '/ws/game';
    adminWs = new WebSocket(wsUrl);

    adminWs.onopen = () => {
        adminWs.send(JSON.stringify({
            t: 'ADMIN_SUB',
            roomCode: roomCode,
            pin: pin
        }));
        adminHeartbeat = setInterval(() => {
            if (adminWs && adminWs.readyState === WebSocket.OPEN) {
                adminWs.send(JSON.stringify({ t: 'PING' }));
            }
        }, 25000);
    };

    adminWs.onclose = () => {
        if (adminHeartbeat) {
            clearInterval(adminHeartbeat);
            adminHeartbeat = null;
        }
    };

    adminWs.onmessage = (event) => {
        try {
            const data = JSON.parse(event.data);
            if (data.t === 'LOBBY_UPDATE') {
                lobbyCount.textContent = data.count || 0;
                renderLobbyList(data.players || []);
            } else if (data.t === 'GAME_START') {
                godView.w = data.w;
                godView.h = data.h;
                godView.grid = data.grid;
                godView.minGuards = data.minGuards || 9;
                godView.hiddenChests.clear();
                godView.renderPos.clear();
                buildAdminStaticMap();
                liveMonitorCard.style.display = 'flex';
                adminPodiumCard.style.display = 'flex';
            } else if (data.t === 'CHEST_TAKEN') {
                if (data.chestId) godView.hiddenChests.add(data.chestId);
            } else if (data.t === 'CHEST_RESPAWN') {
                if (data.chestId) godView.hiddenChests.delete(data.chestId);
            } else if (data.t === 'SNAP') {
                handleAdminSnap(data);
            } else if (data.t === 'PODIUM_UPDATE' || data.t === 'MAZE_COLLAPSED') {
                adminPodiumCard.style.display = 'flex';
                renderAdminPodium(data.winners || [], data.remMs);
                if (data.t === 'MAZE_COLLAPSED') {
                    roomStatusBadge.textContent = 'FINISHED (ĐÃ SỤP ĐỔ)';
                    roomStatusBadge.style.color = 'var(--accent-crimson)';
                    btnEndGame.disabled = true;
                    updateTimers(0);
                }
            }
        } catch (e) {
            console.error('Lỗi nhận WS Admin:', e);
        }
    };
}

function handleAdminSnap(data) {
    updateTimers(data.remMs);
    const list = data.p || [];
    godView.players = list;

    const activeIds = new Set();
    let cMoving = 0, cTrivia = 0, cEscaped = 0, cElim = 0;

    for (let i = 0; i < list.length; i++) {
        const [id, name, x, y, lives, status] = list[i];
        activeIds.add(id);
        if (!godView.renderPos.has(id)) {
            godView.renderPos.set(id, { x, y });
        }
        if (status === 'MOVING') cMoving++;
        else if (status === 'IN_TRIVIA') cTrivia++;
        else if (status === 'ESCAPED') cEscaped++;
        else if (status === 'ELIMINATED') cElim++;
    }

    for (const id of godView.renderPos.keys()) {
        if (!activeIds.has(id)) godView.renderPos.delete(id);
    }

    if (statMoving) statMoving.textContent = cMoving;
    if (statTrivia) statTrivia.textContent = cTrivia;
    if (statEscaped) statEscaped.textContent = cEscaped;
    if (statEliminated) statEliminated.textContent = cElim;

    // Cập nhật bảng tiến độ tối đa ~3 lần/giây để giữ giao diện mượt khi 50 CCU
    const now = performance.now();
    if (now - godView.lastRosterRender >= 350) {
        godView.lastRosterRender = now;
        renderLiveRoster(list);
    }
}

function renderLiveRoster(players) {
    if (!liveRosterBody) return;
    if (!players || players.length === 0) {
        liveRosterBody.innerHTML = '<tr><td colspan="4" style="text-align:center; color:var(--ink-secondary);">Chưa có sinh viên trong phòng.</td></tr>';
        return;
    }

    const statusOrder = { ESCAPED: 0, IN_TRIVIA: 1, MOVING: 2, TIMED_OUT: 3, ELIMINATED: 4 };
    const sorted = [...players].sort((a, b) => {
        const sa = statusOrder[a[5]] ?? 5;
        const sb = statusOrder[b[5]] ?? 5;
        if (sa !== sb) return sa - sb;
        if (b[6] !== a[6]) return b[6] - a[6]; // clearedCount DESC
        return b[4] - a[4]; // lives DESC
    });

    const frag = document.createDocumentFragment();
    for (let i = 0; i < sorted.length; i++) {
        const [id, name, x, y, lives, status, cleared, hasShield] = sorted[i];
        const tr = document.createElement('tr');
        tr.className = 'roster-row' + (godView.selectedPlayerId === id ? ' selected' : '');
        tr.addEventListener('click', () => {
            godView.selectedPlayerId = (godView.selectedPlayerId === id) ? null : id;
            renderLiveRoster(godView.players);
        });

        const tdName = document.createElement('td');
        tdName.textContent = name + (hasShield ? ' [Khiên]' : '');
        tdName.style.fontWeight = '600';

        const tdKeys = document.createElement('td');
        tdKeys.style.textAlign = 'center';
        tdKeys.style.fontFamily = 'var(--font-mono)';
        tdKeys.style.fontWeight = '700';
        tdKeys.textContent = `${cleared}/${godView.minGuards}`;

        const tdLives = document.createElement('td');
        tdLives.style.textAlign = 'center';
        tdLives.style.fontFamily = 'var(--font-mono)';
        tdLives.style.color = lives <= 1 ? 'var(--accent-crimson)' : 'var(--ink-primary)';
        tdLives.textContent = lives;

        const tdStatus = document.createElement('td');
        const badge = document.createElement('span');
        badge.className = 'roster-badge ' + getStatusBadgeClass(status);
        badge.textContent = getStatusLabel(status);
        tdStatus.appendChild(badge);

        tr.appendChild(tdName);
        tr.appendChild(tdKeys);
        tr.appendChild(tdLives);
        tr.appendChild(tdStatus);
        frag.appendChild(tr);
    }

    liveRosterBody.innerHTML = '';
    liveRosterBody.appendChild(frag);
}

function getStatusBadgeClass(status) {
    switch (status) {
        case 'MOVING': return 'badge-moving';
        case 'IN_TRIVIA': return 'badge-trivia';
        case 'ESCAPED': return 'badge-escaped';
        case 'ELIMINATED': return 'badge-eliminated';
        default: return 'badge-timeout';
    }
}

function getStatusLabel(status) {
    switch (status) {
        case 'MOVING': return 'Đang đi';
        case 'IN_TRIVIA': return 'Giải đố';
        case 'ESCAPED': return 'Đã thoát';
        case 'ELIMINATED': return 'Bị loại';
        case 'TIMED_OUT': return 'Hết giờ';
        default: return status;
    }
}

// ===================================================================
// GOD-VIEW CANVAS RENDERER (OFFSCREEN STATIC CACHE + 60 FPS INTERPOLATION)
// ===================================================================
function buildAdminStaticMap() {
    if (!godView.grid || !adminMapCanvas) return;
    const cw = adminMapCanvas.width;
    const ch = adminMapCanvas.height;
    const cellW = cw / godView.w;
    const cellH = ch / godView.h;

    const off = document.createElement('canvas');
    off.width = cw;
    off.height = ch;
    const ctx = off.getContext('2d', { alpha: false });

    // Nền giấy ngà
    ctx.fillStyle = '#F4EFE6';
    ctx.fillRect(0, 0, cw, ch);

    // Lưới tọa độ mảnh
    ctx.strokeStyle = '#E5DCCB';
    ctx.lineWidth = 0.6;
    ctx.beginPath();
    for (let x = 0; x <= godView.w; x++) {
        const px = Math.round(x * cellW) + 0.5;
        ctx.moveTo(px, 0);
        ctx.lineTo(px, ch);
    }
    for (let y = 0; y <= godView.h; y++) {
        const py = Math.round(y * cellH) + 0.5;
        ctx.moveTo(0, py);
        ctx.lineTo(cw, py);
    }
    ctx.stroke();

    // Tường mực sepia 2.5D thu gọn sắc nét
    for (let y = 0; y < godView.h; y++) {
        const row = godView.grid[y];
        for (let x = 0; x < godView.w; x++) {
            if (row[x] !== 1) continue;
            const rx = x * cellW;
            const ry = y * cellH;

            ctx.fillStyle = '#3D3530';
            ctx.fillRect(rx, ry, cellW + 0.3, cellH + 0.3);

            // Viền đứng dưới tạo khối 2.5D
            ctx.fillStyle = '#231E1B';
            ctx.fillRect(rx, ry + cellH * 0.75, cellW + 0.3, cellH * 0.25 + 0.3);
        }
    }

    godView.staticCanvas = off;
}

function renderGodViewLoop(now) {
    requestAnimationFrame(renderGodViewLoop);

    if (!adminMapCtx || !godView.grid || !godView.staticCanvas || liveMonitorCard.style.display === 'none') {
        godView.lastFrameTime = now;
        return;
    }

    const dt = Math.min(0.05, Math.max(0.001, (now - godView.lastFrameTime) / 1000));
    godView.lastFrameTime = now;

    const ctx = adminMapCtx;
    const cw = adminMapCanvas.width;
    const ch = adminMapCanvas.height;
    const cellW = cw / godView.w;
    const cellH = ch / godView.h;
    const cellMin = Math.min(cellW, cellH);

    // 1. Blit bản đồ tĩnh trong 1 lệnh duy nhất
    ctx.drawImage(godView.staticCanvas, 0, 0);

    // 2. Vẽ các chốt câu hỏi (2), Cổng Đích (3) và Rương Cổ Vật (4)
    const compassAngle = (now / 2000) % (Math.PI * 2);
    for (let y = 0; y < godView.h; y++) {
        const row = godView.grid[y];
        for (let x = 0; x < godView.w; x++) {
            const tile = row[x];
            if (tile < 2) continue;
            const cx = x * cellW + cellW / 2;
            const cy = y * cellH + cellH / 2;

            if (tile === 2) {
                // Con dấu sáp đỏ son
                ctx.beginPath();
                ctx.arc(cx, cy, cellMin * 0.33, 0, Math.PI * 2);
                ctx.fillStyle = '#B91C1C';
                ctx.fill();
                ctx.strokeStyle = '#FAF7F0';
                ctx.lineWidth = 1;
                ctx.stroke();
            } else if (tile === 3) {
                // Hoa la bàn vàng đồng tại tâm mê cung
                ctx.save();
                ctx.translate(cx, cy);
                ctx.rotate(compassAngle);
                ctx.strokeStyle = '#B47B2B';
                ctx.lineWidth = 1.5;
                ctx.beginPath();
                ctx.arc(0, 0, cellMin * 0.44, 0, Math.PI * 2);
                ctx.stroke();
                for (let i = 0; i < 4; i++) {
                    ctx.save();
                    ctx.rotate(i * Math.PI / 2);
                    ctx.beginPath();
                    ctx.moveTo(0, 0);
                    ctx.lineTo(0, -cellMin * 0.46);
                    ctx.lineTo(-cellMin * 0.14, 0);
                    ctx.closePath();
                    ctx.fillStyle = '#B47B2B';
                    ctx.fill();
                    ctx.beginPath();
                    ctx.moveTo(0, 0);
                    ctx.lineTo(0, -cellMin * 0.46);
                    ctx.lineTo(cellMin * 0.14, 0);
                    ctx.closePath();
                    ctx.fillStyle = '#E5C07B';
                    ctx.fill();
                    ctx.restore();
                }
                ctx.restore();
            } else if (tile === 4) {
                if (!godView.hiddenChests.has(x + '_' + y)) {
                    const s = cellMin * 0.52;
                    ctx.fillStyle = '#92400E';
                    ctx.fillRect(cx - s / 2, cy - s / 2, s, s);
                    ctx.strokeStyle = '#F59E0B';
                    ctx.lineWidth = 1.2;
                    ctx.strokeRect(cx - s / 2, cy - s / 2, s, s);
                }
            }
        }
    }

    // 3. Vẽ toàn bộ sinh viên (nội suy mượt 60 FPS)
    const lerp = 1 - Math.exp(-18 * dt);
    const pulse = 0.5 + 0.5 * Math.sin(now / 180);

    for (let i = 0; i < godView.players.length; i++) {
        const [id, name, px, py, lives, status, cleared, hasShield] = godView.players[i];
        let pos = godView.renderPos.get(id);
        if (!pos) {
            pos = { x: px, y: py };
            godView.renderPos.set(id, pos);
        } else {
            pos.x += (px - pos.x) * lerp;
            pos.y += (py - pos.y) * lerp;
        }

        const rx = pos.x * cellW + cellW / 2;
        const ry = pos.y * cellH + cellH / 2;
        const radius = Math.max(4, cellMin * 0.36);

        // Vòng spotlight nếu Admin đang chọn soi sinh viên này
        if (godView.selectedPlayerId === id) {
            ctx.beginPath();
            ctx.arc(rx, ry, radius + 5 + pulse * 4, 0, Math.PI * 2);
            ctx.strokeStyle = '#B91C1C';
            ctx.lineWidth = 2.5;
            ctx.stroke();
        }

        // Vòng nhấp nháy khi đang giải đố
        if (status === 'IN_TRIVIA') {
            ctx.beginPath();
            ctx.arc(rx, ry, radius + 2 + pulse * 3, 0, Math.PI * 2);
            ctx.strokeStyle = 'rgba(217, 119, 6, 0.75)';
            ctx.lineWidth = 2;
            ctx.stroke();
        }

        // Vòng Ấn Hộ Mệnh
        if (hasShield && status !== 'ELIMINATED') {
            ctx.beginPath();
            ctx.arc(rx, ry, radius + 2.5, 0, Math.PI * 2);
            ctx.strokeStyle = '#0D9488';
            ctx.lineWidth = 2;
            ctx.stroke();
        }

        // Quân cờ sinh viên
        ctx.beginPath();
        ctx.arc(rx, ry, radius, 0, Math.PI * 2);
        if (status === 'ESCAPED') ctx.fillStyle = '#2D6A4F';
        else if (status === 'IN_TRIVIA') ctx.fillStyle = '#D97706';
        else if (status === 'ELIMINATED') ctx.fillStyle = '#64748B';
        else ctx.fillStyle = '#1D4ED8';
        ctx.fill();

        ctx.strokeStyle = '#FAF7F0';
        ctx.lineWidth = 1.5;
        ctx.stroke();

        // Hiển thị tên nếu bật (hoặc đang được chọn soi)
        if (godView.showNames || godView.selectedPlayerId === id) {
            const label = name || 'SV';
            ctx.font = 'bold 10px "Be Vietnam Pro", sans-serif';
            const tw = ctx.measureText(label).width;
            const bx = rx - tw / 2 - 4;
            const by = ry - radius - 15;
            ctx.fillStyle = godView.selectedPlayerId === id ? '#B91C1C' : 'rgba(250, 247, 240, 0.92)';
            ctx.fillRect(bx, by, tw + 8, 13);
            ctx.fillStyle = godView.selectedPlayerId === id ? '#FAF7F0' : '#2B2623';
            ctx.textAlign = 'center';
            ctx.textBaseline = 'middle';
            ctx.fillText(label, rx, by + 6.5);
        }
    }
}
requestAnimationFrame(renderGodViewLoop);

function renderLobbyList(players) {
    lobbyList.innerHTML = '';
    players.forEach((p, index) => {
        const tr = document.createElement('tr');
        const tdIdx = document.createElement('td');
        tdIdx.textContent = index + 1;
        const tdMssv = document.createElement('td');
        tdMssv.textContent = p.mssv;
        const tdName = document.createElement('td');
        tdName.textContent = p.name;
        tr.appendChild(tdIdx);
        tr.appendChild(tdMssv);
        tr.appendChild(tdName);
        lobbyList.appendChild(tr);
    });
}

function renderAdminPodium(winners, remMs) {
    updateTimers(remMs);

    adminPodiumList.innerHTML = '';
    if (winners.length === 0) {
        const tr = document.createElement('tr');
        const td = document.createElement('td');
        td.colSpan = 5;
        td.style.textAlign = 'center';
        td.style.color = 'var(--ink-secondary)';
        td.textContent = 'Chưa có sinh viên nào thoát thành công.';
        tr.appendChild(td);
        adminPodiumList.appendChild(tr);
        return;
    }

    winners.forEach((w) => {
        const tr = document.createElement('tr');

        // Hạng
        const tdRank = document.createElement('td');
        const badgeClass = w.rank <= 3 ? `rank-${w.rank}-badge` : '';
        tdRank.innerHTML = `<span class="rank-badge ${badgeClass}">${w.rank}</span>`;

        // Họ và Tên
        const tdName = document.createElement('td');
        tdName.textContent = w.name;

        // MSSV
        const tdMssv = document.createElement('td');
        tdMssv.className = 'podium-mssv';
        tdMssv.textContent = w.mssv;

        // Thời gian
        const tdTime = document.createElement('td');
        tdTime.className = 'podium-time';
        tdTime.textContent = (w.timeMs / 1000).toFixed(1) + 's';

        // Mạng (SVG Heart)
        const tdLives = document.createElement('td');
        tdLives.innerHTML = `<span class="podium-lives">${w.lives} <svg class="icon icon-heart-live" viewBox="0 0 24 24"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg></span>`;

        tr.appendChild(tdRank);
        tr.appendChild(tdName);
        tr.appendChild(tdMssv);
        tr.appendChild(tdTime);
        tr.appendChild(tdLives);
        adminPodiumList.appendChild(tr);
    });
}
