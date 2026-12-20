/* ===================================================================
   Multiplayer Maze Trivia — Main Controller
   Điều hướng 4 View: #view-join -> #view-waiting -> #view-game -> #view-podium
   Phong cách "Cartographer's Ink" — Tuyệt đối không dùng Emoji
   =================================================================== */

document.addEventListener('DOMContentLoaded', () => {
    // 4 Views
    const viewJoin = document.getElementById('view-join');
    const viewWaiting = document.getElementById('view-waiting');
    const viewGame = document.getElementById('view-game');
    const viewPodium = document.getElementById('view-podium');

    const disconnectBanner = document.getElementById('disconnect-banner');
    const joinError = document.getElementById('join-error');

    // Waiting Room Elements
    const waitingRoomCode = document.getElementById('waitingRoomCode');
    const waitingCount = document.getElementById('waitingCount');
    const waitingList = document.getElementById('waitingList');

    // Canvas & HUD Elements
    const canvas = document.getElementById('gameCanvas');
    const minimapCanvas = document.getElementById('minimapCanvas');
    const renderer = new GameRenderer(canvas, minimapCanvas);
    renderer.hiddenChests = network.hiddenChests;

    const livesEl = document.getElementById('hudLives');
    const guardsEl = document.getElementById('hudGuards');
    const coordsEl = document.getElementById('hudCoords');
    const timerEl = document.getElementById('hudTimer');
    const podiumTimer = document.getElementById('podium-timer');

    const hudShieldItem = document.getElementById('hudShieldItem');
    const hudTorchItem = document.getElementById('hudTorchItem');
    const torchTimerEl = document.getElementById('torchTimer');
    const btnToggleNames = document.getElementById('btnToggleNames');

    // Trạng thái cục bộ
    let myStatus = 'WAITING';
    let currentRoomCode = '';
    let currentMssv = '';
    let currentName = '';
    let currentMinGuards = 9;
    let currentMaxLives = 5;
    let mySpawnX = 1;
    let mySpawnY = 1;
    let cachedWinners = [];
    let hasJoinedRoom = false;

    // Tự động điền mã phòng từ tham số URL ?room= nếu có
    const urlParams = new URLSearchParams(window.location.search);
    const urlRoom = urlParams.get('room');
    if (urlRoom) {
        const joinRoomInput = document.getElementById('joinRoomCode');
        if (joinRoomInput) {
            joinRoomInput.value = urlRoom.trim().toUpperCase();
        }
    }

    // Cache DOM HUD để tránh ghi lại DOM 15 lần/giây khi giá trị không đổi
    let lastTimeStr = '';
    let lastCoordsStr = '';
    let lastGuardsStr = '';
    let lastLivesRendered = -1;
    let lastShieldRendered = null;

    function updateShieldHud(hasShield) {
        if (!hudShieldItem) return;
        const val = Boolean(hasShield);
        if (lastShieldRendered === val) return;
        lastShieldRendered = val;
        hudShieldItem.style.display = val ? 'inline-flex' : 'none';
    }

    function renderLives(lives) {
        if (!livesEl || lastLivesRendered === lives) return;
        lastLivesRendered = lives;
        const heartSvgLive = '<svg class="icon icon-heart-live" viewBox="0 0 24 24"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg>';
        const heartSvgLost = '<svg class="icon icon-heart-lost" viewBox="0 0 24 24"><path d="M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"/></svg>';
        if (currentMaxLives > 10) {
            livesEl.innerHTML = `${heartSvgLive}<span style="font-family:var(--font-mono);font-weight:800;margin-left:4px;">${lives}/${currentMaxLives}</span>`;
            return;
        }
        let heartsHtml = '';
        for (let i = 0; i < lives; i++) heartsHtml += heartSvgLive;
        for (let i = lives; i < currentMaxLives; i++) heartsHtml += heartSvgLost;
        livesEl.innerHTML = heartsHtml;
    }

    // Cập nhật bộ đếm ngược Đuốc Soi Sáng
    setInterval(() => {
        if (!hudTorchItem || !torchTimerEl) return;
        const now = Date.now();
        if (renderer.visionBoostEndMs && renderer.visionBoostEndMs > now) {
            hudTorchItem.style.display = 'inline-flex';
            const remSec = Math.ceil((renderer.visionBoostEndMs - now) / 1000);
            torchTimerEl.textContent = `${remSec}s`;
        } else {
            hudTorchItem.style.display = 'none';
        }
    }, 250);

    // Nút Bật/Tắt tên người chơi khác trên Canvas
    if (btnToggleNames) {
        btnToggleNames.addEventListener('click', () => {
            renderer.showOtherNames = !renderer.showOtherNames;
            if (renderer.showOtherNames) {
                btnToggleNames.textContent = 'Tên: Bật';
                btnToggleNames.classList.add('active');
            } else {
                btnToggleNames.textContent = 'Tên: Ẩn';
                btnToggleNames.classList.remove('active');
            }
        });
    }

    function switchView(activeView) {
        [viewJoin, viewWaiting, viewGame, viewPodium].forEach(v => {
            if (v) {
                v.classList.remove('active');
                v.style.display = 'none';
            }
        });
        if (activeView) {
            activeView.classList.add('active');
            activeView.style.display = 'flex';
        }
    }

    // 1. Xử lý Form Vào Phòng (#view-join) — Chống bấm đúp (double-click) & kiểm tra WebSocket
    const btnJoinRoom = document.getElementById('btnJoinRoom');
    let joinPendingTimer = null;

    function resetJoinButton() {
        if (joinPendingTimer) {
            clearTimeout(joinPendingTimer);
            joinPendingTimer = null;
        }
        if (btnJoinRoom) btnJoinRoom.disabled = false;
    }

    btnJoinRoom.addEventListener('click', () => {
        if (btnJoinRoom.disabled) return;

        const roomCode = document.getElementById('joinRoomCode').value.trim().toUpperCase();
        const mssv = document.getElementById('joinMssv').value.trim();
        const name = document.getElementById('joinName').value.trim();

        if (!roomCode || !mssv || !name) {
            showJoinError('Vui lòng điền đầy đủ Mã phòng, MSSV và Họ tên!');
            return;
        }

        if (!network.ws || network.ws.readyState !== WebSocket.OPEN) {
            showJoinError('Đang kết nối máy chủ, vui lòng thử lại sau 1 giây...');
            return;
        }

        joinError.style.display = 'none';
        currentRoomCode = roomCode;
        currentMssv = mssv;
        currentName = name;

        btnJoinRoom.disabled = true;
        joinPendingTimer = setTimeout(() => {
            resetJoinButton();
        }, 5000);

        // Gửi gói JOIN qua WebSocket
        network.send({
            t: 'JOIN',
            roomCode: roomCode,
            mssv: mssv,
            name: name
        });
    });

    function showJoinError(msg) {
        if (!joinError) return;
        joinError.textContent = msg;
        joinError.style.display = 'block';
    }

    // 2. Lắng nghe các sự kiện WebSocket
    network.on('connected', () => {
        if (disconnectBanner) disconnectBanner.style.display = 'none';
        // Tự động nối lại phiên chơi khi mạng hồi phục mà không cần nhập lại thông tin
        if (hasJoinedRoom && currentRoomCode && currentMssv && myStatus !== 'TIMED_OUT') {
            network.send({
                t: 'JOIN',
                roomCode: currentRoomCode,
                mssv: currentMssv,
                name: currentName
            });
        }
    });

    network.on('disconnected', () => {
        if (disconnectBanner) disconnectBanner.style.display = 'block';
        resetJoinButton();
    });

    // Nhận phản hồi JOIN_OK
    network.on('JOIN_OK', (data) => {
        resetJoinButton();
        hasJoinedRoom = true;
        myStatus = 'WAITING';
        waitingRoomCode.textContent = data.roomCode;
        if (data.minGuards) {
            currentMinGuards = data.minGuards;
        }
        if (data.maxLives) {
            currentMaxLives = data.maxLives;
        }
        mySpawnX = data.spawnX || 1;
        mySpawnY = data.spawnY || 1;
        const rulesGuards = document.getElementById('rulesMinGuards');
        if (rulesGuards) {
            rulesGuards.textContent = currentMinGuards;
        }
        const rulesLives = document.getElementById('rulesMaxLives');
        if (rulesLives) {
            rulesLives.textContent = currentMaxLives;
        }
        switchView(viewWaiting);
    });

    // Nhận thông báo lỗi JOIN_ERR
    network.on('JOIN_ERR', (data) => {
        resetJoinButton();
        showJoinError(data.msg || 'Không thể vào phòng!');
        switchView(viewJoin);
    });

    // Nhận cập nhật phòng chờ LOBBY_UPDATE
    network.on('LOBBY_UPDATE', (data) => {
        if (waitingCount) waitingCount.textContent = data.count || 0;
        if (waitingList && data.players) {
            waitingList.innerHTML = '';
            data.players.forEach(p => {
                const item = document.createElement('div');
                item.className = 'waiting-item';

                const mssvSpan = document.createElement('span');
                mssvSpan.className = 'waiting-item-mssv';
                mssvSpan.textContent = p.mssv; // Dùng textContent chống XSS

                const nameSpan = document.createElement('span');
                nameSpan.textContent = p.name; // Dùng textContent chống XSS

                item.appendChild(mssvSpan);
                item.appendChild(nameSpan);
                waitingList.appendChild(item);
            });
        }
    });

    // Admin bấm Start (hoặc kết nối lại giữa trận) -> GAME_START
    network.on('GAME_START', (data) => {
        resetJoinButton();
        hasJoinedRoom = true;
        const isReconnect = Boolean(data.reconnected);
        const preserveExplored = isReconnect && renderer.grid !== null;

        myStatus = data.status || 'MOVING';
        cachedWinners = [];
        if (data.minGuards) {
            currentMinGuards = data.minGuards;
        }
        if (data.maxLives) {
            currentMaxLives = data.maxLives;
        }
        if (data.spawnX !== undefined) mySpawnX = data.spawnX;
        if (data.spawnY !== undefined) mySpawnY = data.spawnY;

        lastTimeStr = '';
        lastCoordsStr = '';
        lastGuardsStr = '';
        lastLivesRendered = -1;
        lastShieldRendered = null;

        const restoredShield = Boolean(data.hasShield);
        renderer.myHasShield = restoredShield;
        updateShieldHud(restoredShield);
        if (!isReconnect && hudTorchItem) hudTorchItem.style.display = 'none';

        switchView(viewGame);
        renderer.setMap(
            data.w,
            data.h,
            data.grid,
            currentMinGuards,
            mySpawnX,
            mySpawnY,
            data.clearedGuards || null,
            data.hiddenChests || null,
            preserveExplored
        );

        const clearedCount = Array.isArray(data.clearedGuards) ? data.clearedGuards.length : 0;
        if (guardsEl) {
            const valSpan = guardsEl.querySelector('.guard-val') || guardsEl;
            lastGuardsStr = `${clearedCount}/${currentMinGuards}`;
            valSpan.textContent = lastGuardsStr;
        }
        if (data.lives !== undefined) {
            renderLives(data.lives);
        } else {
            renderLives(currentMaxLives);
        }
        if (isReconnect) {
            window.ui.showToast('Đã kết nối lại trận đấu! Tiến độ của bạn được giữ nguyên.', 'success');
        }
    });

    // Lắng nghe Rương Cổ Vật bị nhặt và hồi lại
    network.on('CHEST_TAKEN', (data) => {
        if (data.chestId && renderer.hiddenChests) {
            renderer.hiddenChests.add(data.chestId);
            renderer.minimapDirty = true;
        }
    });

    network.on('CHEST_RESPAWN', (data) => {
        if (data.chestId && renderer.hiddenChests) {
            renderer.hiddenChests.delete(data.chestId);
            renderer.minimapDirty = true;
        }
    });

    // Lắng nghe nhặt được Vật phẩm từ Rương Cổ Vật
    network.on('ITEM_PICKED', (data) => {
        if (data.msg) {
            window.ui.showToast(data.msg, 'success');
        }
        if (data.item === 'TORCH_FLARE') {
            const durationSec = data.durationSec || 15;
            renderer.visionBoostEndMs = Date.now() + durationSec * 1000;
        }
        if (data.hasShield !== undefined) {
            renderer.myHasShield = Boolean(data.hasShield);
            updateShieldHud(renderer.myHasShield);
        }
        if (data.cleared !== undefined && guardsEl) {
            const valSpan = guardsEl.querySelector('.guard-val') || guardsEl;
            valSpan.textContent = `${data.cleared}/${currentMinGuards}`;
        }
        if (data.lives !== undefined && livesEl) {
            renderLives(data.lives);
        }
    });

    // Hết giờ hoặc Admin kết thúc -> MAZE_COLLAPSED
    network.on('MAZE_COLLAPSED', (data) => {
        hasJoinedRoom = false;
        myStatus = 'TIMED_OUT';
        cachedWinners = data.winners || [];
        const isSpectator = !cachedWinners.some(w => w.mssv === currentMssv || w.name === currentName);
        switchView(viewPodium);
        window.ui.showPodium(cachedWinners, 0, isSpectator);
        window.ui.showToast('Mê cung đã sụp đổ! Trận đấu đã kết thúc.', 'error');
    });

    // Lắng nghe gói tin TRIVIA (Mở Modal câu hỏi)
    network.on('TRIVIA', (data) => {
        myStatus = 'IN_TRIVIA';
        window.ui.showTrivia(data);
    });

    // Lắng nghe gói tin RES (Kết quả trả lời)
    network.on('RES', (data) => {
        window.ui.hideTrivia();

        if (data.status) {
            myStatus = data.status;
        }

        // Đồng bộ cứng tọa độ từ Server khi có kết quả Trivia (nhất là lúc bị đá văng)
        if (data.x !== undefined && data.y !== undefined) {
            renderer.forceReconcile(data.x, data.y);
        }

        // Khi có Ấn Hộ Mệnh đỡ đòn: không trừ mạng, không đá văng, hiện toast viền xanh ngọc
        if (data.shieldUsed) {
            renderer.myHasShield = false;
            updateShieldHud(false);
            window.ui.showToast('Ấn Hộ Mệnh đã đỡ đòn! Bạn không mất mạng và không bị đá văng.', 'shield');
            return;
        }

        if (data.ok) {
            window.ui.showToast('Chính xác! Người giữ chìa khóa đã mở lối cho bạn.', 'success');
            renderer.addClearedGuard(data.guardId);
        } else {
            if (data.status === 'ELIMINATED') {
                myStatus = 'ELIMINATED';
                window.ui.showToast('Sai rồi! Bạn đã hết mạng và bị loại.', 'error');
                switchView(viewPodium);
                window.ui.showPodium(cachedWinners, undefined, true);
            } else {
                window.ui.showToast(`Sai rồi! Bạn bị trừ 1 mạng và văng lùi lại. (Còn ${data.lives} mạng)`, 'error');
            }
        }
    });

    // Lắng nghe gói tin NOTICE (Cảnh báo chưa đủ Người giữ chìa khóa)
    network.on('NOTICE', (data) => {
        window.ui.showToast(data.msg || 'Cảnh báo!', 'error');
    });

    // Lắng nghe gói tin PODIUM_UPDATE (Cập nhật Bục nhận giải trực tiếp theo thời gian thực)
    network.on('PODIUM_UPDATE', (data) => {
        cachedWinners = data.winners || [];

        // Kiểm tra xem mình đã có trong danh sách escaped (winners) hay chưa
        const iAmInWinners = cachedWinners.some(w => w.mssv === currentMssv || w.name === currentName);
        if (iAmInWinners) {
            myStatus = 'ESCAPED';
        }

        // Server chỉ gửi PODIUM_UPDATE cho người đã ESCAPED, ELIMINATED hoặc Admin
        if (myStatus === 'ESCAPED' || myStatus === 'ELIMINATED' || myStatus === 'TIMED_OUT' || iAmInWinners) {
            const isSpectator = !iAmInWinners;
            switchView(viewPodium);
            window.ui.showPodium(cachedWinners, data.remMs, isSpectator);
        }
    });

    // Lắng nghe gói tin SNAP (Đồng bộ vị trí 15Hz)
    network.on('SNAP', (data) => {
        renderer.updateSnapshot(data, network.myId);

        // Cập nhật đồng hồ đếm ngược đồng thời trên cả HUD game và Bục giải (chỉ ghi DOM khi giây thay đổi)
        if (data.remMs !== undefined) {
            const totalSec = Math.floor(data.remMs / 1000);
            const m = Math.floor(totalSec / 60);
            const s = totalSec % 60;
            const timeStr = `${String(m).padStart(2, '0')}:${String(s).padStart(2, '0')}`;
            if (timeStr !== lastTimeStr) {
                lastTimeStr = timeStr;
                if (timerEl) timerEl.textContent = timeStr;
                if (podiumTimer) podiumTimer.textContent = timeStr;
            }
        }

        if (data.p) {
            for (const p of data.p) {
                const [id, name, x, y, lives, status, cleared, hasShield] = p;
                if (id === network.myId) {
                    myStatus = status;

                    if (hasShield !== undefined) {
                        renderer.myHasShield = Boolean(hasShield);
                        updateShieldHud(renderer.myHasShield);
                    }

                    const cStr = `(${renderer.playerX}, ${renderer.playerY})`;
                    if (coordsEl && cStr !== lastCoordsStr) {
                        lastCoordsStr = cStr;
                        coordsEl.textContent = cStr;
                    }
                    const gStr = `${cleared}/${currentMinGuards}`;
                    if (guardsEl && gStr !== lastGuardsStr) {
                        lastGuardsStr = gStr;
                        const valSpan = guardsEl.querySelector('.guard-val') || guardsEl;
                        valSpan.textContent = gStr;
                    }
                    if (livesEl) {
                        renderLives(lives);
                    }

                    // Khi người chơi chạm đích chuyển sang ESCAPED: chỉ chuyển view 1 lần, KHÔNG xóa bảng vinh danh
                    if (status === 'ESCAPED' && viewPodium && !viewPodium.classList.contains('active')) {
                        switchView(viewPodium);
                        window.ui.showPodium(cachedWinners, data.remMs, false);
                    }
                    break;
                }
            }
        }
    });

    // Kết nối WebSocket tự động
    network.connect();

    // =================================================================
    // 3. HỆ THỐNG ĐIỀU KHIỂN ZERO-LATENCY (CLIENT PREDICTION + INPUT BUFFER + HOLD LOOP)
    // =================================================================
    const heldDirs = []; // Stack phím đang giữ (phím bấm sau ưu tiên trước)
    let bufferedDir = null; // Lưu đệm 1 bước nếu bấm sát cuối cooldown

    function attemptMove(dx, dy) {
        if (myStatus !== 'MOVING') return false;
        if (window.ui && window.ui.isModalOpen) return false;
        if (!network.canMoveNow()) return false;

        // Dự đoán bước đi trên Client trước -> chặn đâm tường ngay lập tức
        const pred = renderer.predictMove(dx, dy);
        if (pred === 'WALL') return false;

        // Gửi gói MOVE lên Server (đã đồng bộ cooldown 125ms)
        network.sendMove(dx, dy);

        // Cập nhật tọa độ HUD ngay lập tức không đợi SNAP
        if (pred === 'PREDICTED' && coordsEl) {
            const cStr = `(${renderer.playerX}, ${renderer.playerY})`;
            if (cStr !== lastCoordsStr) {
                lastCoordsStr = cStr;
                coordsEl.textContent = cStr;
            }
        }
        return true;
    }

    function keyToDir(key) {
        switch (key) {
            case 'ArrowUp':
            case 'w':
            case 'W':
                return { id: 'U', dx: 0, dy: -1 };
            case 'ArrowDown':
            case 's':
            case 'S':
                return { id: 'D', dx: 0, dy: 1 };
            case 'ArrowLeft':
            case 'a':
            case 'A':
                return { id: 'L', dx: -1, dy: 0 };
            case 'ArrowRight':
            case 'd':
            case 'D':
                return { id: 'R', dx: 1, dy: 0 };
            default:
                return null;
        }
    }

    window.addEventListener('keydown', (e) => {
        const dir = keyToDir(e.key);
        if (!dir) return;
        if (myStatus !== 'MOVING') return;
        if (window.ui && window.ui.isModalOpen) return;

        e.preventDefault();
        if (e.repeat) return; // Tự xử lý giữ phím trong vòng lặp mượt, bỏ qua delay 500ms của hệ điều hành!

        // Đưa hướng mới lên đỉnh stack heldDirs
        const idx = heldDirs.findIndex(d => d.id === dir.id);
        if (idx !== -1) heldDirs.splice(idx, 1);
        heldDirs.push(dir);

        // Thực thi ngay lập tức; nếu đang trong cooldown thì lưu vào Input Buffer
        if (!attemptMove(dir.dx, dir.dy)) {
            bufferedDir = { dx: dir.dx, dy: dir.dy, time: performance.now() };
        } else {
            bufferedDir = null;
        }
    });

    window.addEventListener('keyup', (e) => {
        const dir = keyToDir(e.key);
        if (!dir) return;
        const idx = heldDirs.findIndex(d => d.id === dir.id);
        if (idx !== -1) heldDirs.splice(idx, 1);
    });

    window.addEventListener('blur', () => {
        heldDirs.length = 0;
        bufferedDir = null;
    });

    // Vòng lặp bơm input liên tục (60-144Hz): loại bỏ hoàn toàn độ trễ lặp phím của OS
    function inputPumpLoop() {
        if (myStatus === 'MOVING' && !(window.ui && window.ui.isModalOpen)) {
            if (network.canMoveNow()) {
                if (bufferedDir && (performance.now() - bufferedDir.time) <= 130) {
                    const b = bufferedDir;
                    bufferedDir = null;
                    attemptMove(b.dx, b.dy);
                } else if (heldDirs.length > 0) {
                    const active = heldDirs[heldDirs.length - 1];
                    attemptMove(active.dx, active.dy);
                }
            }
        } else if (heldDirs.length > 0 || bufferedDir !== null) {
            heldDirs.length = 0;
            bufferedDir = null;
        }
        requestAnimationFrame(inputPumpLoop);
    }
    requestAnimationFrame(inputPumpLoop);

    // 4. Bắt sự kiện Virtual D-Pad Mobile - Nhấn giữ mượt khớp cooldown 125ms
    function setupDpadButton(id, dx, dy) {
        const btn = document.getElementById(id);
        if (!btn) return;

        const dirObj = { id: 'DPAD_' + id, dx, dy };

        function release() {
            const idx = heldDirs.findIndex(d => d.id === dirObj.id);
            if (idx !== -1) heldDirs.splice(idx, 1);
        }

        btn.addEventListener('pointerdown', (e) => {
            e.preventDefault();
            release();
            heldDirs.push(dirObj);
            if (!attemptMove(dx, dy)) {
                bufferedDir = { dx, dy, time: performance.now() };
            } else {
                bufferedDir = null;
            }
        });

        btn.addEventListener('pointerup', release);
        btn.addEventListener('pointerleave', release);
        btn.addEventListener('pointercancel', release);
    }

    setupDpadButton('dpad-up', 0, -1);
    setupDpadButton('dpad-down', 0, 1);
    setupDpadButton('dpad-left', -1, 0);
    setupDpadButton('dpad-right', 1, 0);

    // 5. Ẩn/Hiện Minimap
    const toggleMinimapBtn = document.getElementById('minimap-toggle');
    const minimapWrapper = document.getElementById('minimap-wrapper');
    if (toggleMinimapBtn && minimapWrapper) {
        toggleMinimapBtn.addEventListener('click', (e) => {
            e.stopPropagation();
            if (minimapWrapper.style.display === 'none') {
                minimapWrapper.style.display = 'block';
                toggleMinimapBtn.textContent = 'Ẩn';
            } else {
                minimapWrapper.style.display = 'none';
                toggleMinimapBtn.textContent = 'Hiện';
            }
        });
    }
});
