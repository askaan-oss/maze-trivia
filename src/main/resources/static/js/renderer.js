/* ===================================================================
   Multiplayer Maze Trivia — 2D Canvas & Minimap Renderer (High-FPS Optimized)
   Phong cách "Cartographer's Ink (Bản đồ Thám hiểm & Mực Nét)"
   - Offscreen Static Map Caching: Pre-render toàn bộ nền + tường 2.5D 1 lần duy nhất
   - Viewport Culling: Chỉ vẽ các ô động & sương mù trong khung hình nhìn thấy
   - Client-Side Prediction & Frame-Rate-Independent Interpolation (60-144 FPS)
   - Throttled Minimap Radar + Squared-Distance Fog of War (không dùng Math.hypot)
   =================================================================== */

class GameRenderer {
    constructor(canvas, minimapCanvas) {
        this.canvas = canvas;
        this.ctx = canvas.getContext('2d', { alpha: false });
        this.minimapCanvas = minimapCanvas;
        this.minimapCtx = minimapCanvas ? minimapCanvas.getContext('2d') : null;

        this.tileSize = 32;
        this.mapW = 35;
        this.mapH = 35;
        this.grid = null;
        this.minGuards = 9;

        // Offscreen canvas cache cho lớp bản đồ tĩnh (nền đường đi + lưới + tường 2.5D)
        this.staticMapCanvas = null;

        // Vị trí logic & vị trí nội suy mượt (renderX, renderY) của người chơi cục bộ
        this.playerX = 1;
        this.playerY = 1;
        this.renderX = 1;
        this.renderY = 1;
        this.targetCamX = 1 * this.tileSize + this.tileSize / 2;
        this.targetCamY = 1 * this.tileSize + this.tileSize / 2;
        this.camX = this.targetCamX;
        this.camY = this.targetCamY;

        // Client-Side Prediction & Server Reconciliation
        this.prevPredictedX = 1;
        this.prevPredictedY = 1;
        this.lastPredictTime = 0;

        // Nội suy mượt cho những người chơi khác
        this.otherRenderPos = new Map();

        this.players = [];
        this.myId = null;
        this.myClearedGuards = new Set();
        this.myHasShield = false;

        // Giai đoạn 7: Quản lý sương mù tầm nhìn, Rương & Ấn Hộ Mệnh
        this.explored = null;
        this.visionBoostEndMs = 0;
        this.showOtherNames = false; // Mặc định ẩn tên người chơi khác để tránh chồng chữ khi 50 CCU
        this.hiddenChests = (window.network && window.network.hiddenChests) ? window.network.hiddenChests : new Set();

        // Dirty flags tối ưu CPU/GPU
        this.lastExploredX = -999;
        this.lastExploredY = -999;
        this.lastExploredRadius = -1;
        this.lastMinimapRender = 0;
        this.minimapDirty = true;

        // Lịch sử 2 bước đi gần nhất để vẽ 2 cặp dấu chân mờ
        this.footprintTrail = [];
        this.lastRecordedStepX = null;
        this.lastRecordedStepY = null;

        // Delta time cho nội suy độc lập tần số quét màn hình
        this.lastFrameTime = performance.now();

        this.resize();
        window.addEventListener('resize', () => this.resize());

        this.startRenderLoop();
    }

    resize() {
        this.canvas.width = window.innerWidth;
        this.canvas.height = window.innerHeight;
    }

    setMap(w, h, grid, minGuards = 9, spawnX = 1, spawnY = 1, restoredClearedGuards = null, restoredHiddenChests = null, preserveExplored = false) {
        const canPreserveExplored = preserveExplored && this.explored && this.explored.length === h && this.explored[0] && this.explored[0].length === w;

        this.mapW = w;
        this.mapH = h;
        this.grid = grid;
        this.minGuards = minGuards || 9;

        // Gán ngay vị trí spawn và định vị camera tránh lộ góc (1, 1)
        this.playerX = spawnX;
        this.playerY = spawnY;
        this.renderX = spawnX;
        this.renderY = spawnY;
        this.prevPredictedX = spawnX;
        this.prevPredictedY = spawnY;
        this.lastPredictTime = 0;

        this.camX = this.targetCamX = spawnX * this.tileSize + this.tileSize / 2;
        this.camY = this.targetCamY = spawnY * this.tileSize + this.tileSize / 2;

        // Reset hoặc khôi phục dữ liệu trận đấu
        this.myClearedGuards.clear();
        if (Array.isArray(restoredClearedGuards)) {
            restoredClearedGuards.forEach(gid => this.myClearedGuards.add(gid));
        }
        this.otherRenderPos.clear();
        this.footprintTrail = [];
        this.lastRecordedStepX = spawnX;
        this.lastRecordedStepY = spawnY;

        if (!canPreserveExplored) {
            this.explored = Array.from({ length: this.mapH }, () => new Uint8Array(this.mapW));
        }
        this.visionBoostEndMs = 0;
        this.lastExploredX = -999;
        this.lastExploredY = -999;
        this.lastExploredRadius = -1;
        this.minimapDirty = true;

        if (this.hiddenChests) {
            this.hiddenChests.clear();
            if (Array.isArray(restoredHiddenChests)) {
                restoredHiddenChests.forEach(cid => this.hiddenChests.add(cid));
            }
        }

        // Pre-render toàn bộ lớp tường & nền đường đi 1 lần duy nhất ra Offscreen Canvas
        this.buildStaticMap();
    }

    /**
     * Pre-render toàn bộ nền đường đi, lưới tọa độ và tường 2.5D mực sepia vào Offscreen Canvas.
     * Loại bỏ hàng nghìn lệnh clip()/stroke()/fillRect() mỗi frame -> Tăng FPS gấp nhiều lần!
     */
    buildStaticMap() {
        if (!this.grid) return;
        const ts = this.tileSize;
        const off = document.createElement('canvas');
        off.width = this.mapW * ts;
        off.height = this.mapH * ts;
        const octx = off.getContext('2d', { alpha: false });

        // 1. Nền đường đi toàn bản đồ
        octx.fillStyle = '#F4EFE6';
        octx.fillRect(0, 0, off.width, off.height);

        // 2. Đường lưới tọa độ mảnh (vẽ gộp 1 path duy nhất thay vì hàng nghìn strokeRect)
        octx.strokeStyle = '#DFD6C5';
        octx.lineWidth = 1;
        octx.beginPath();
        for (let x = 0; x <= this.mapW; x++) {
            const px = x * ts + 0.5;
            octx.moveTo(px, 0);
            octx.lineTo(px, off.height);
        }
        for (let y = 0; y <= this.mapH; y++) {
            const py = y * ts + 0.5;
            octx.moveTo(0, py);
            octx.lineTo(off.width, py);
        }
        octx.stroke();

        // 3. Vẽ tường giả 2.5D mực nâu sepia & bóng đổ
        for (let y = 0; y < this.mapH; y++) {
            const row = this.grid[y];
            for (let x = 0; x < this.mapW; x++) {
                if (row[x] !== 1) continue;
                const rx = x * ts;
                const ry = y * ts;

                // Bóng đổ nhẹ lên ô đường đi ngay bên dưới
                if (y + 1 < this.mapH && this.grid[y + 1][x] !== 1) {
                    octx.fillStyle = 'rgba(43, 38, 35, 0.22)';
                    octx.fillRect(rx, ry + ts, ts, 4);
                }

                // Mặt đỉnh tường (24px trên cùng)
                octx.fillStyle = '#3D3530';
                octx.fillRect(rx, ry, ts, 24);

                // Vân gạch chéo mảnh #4E443E trên mặt đỉnh
                octx.save();
                octx.beginPath();
                octx.rect(rx, ry, ts, 24);
                octx.clip();
                octx.strokeStyle = '#4E443E';
                octx.lineWidth = 1;
                octx.beginPath();
                for (let d = -24; d < ts + 24; d += 6) {
                    octx.moveTo(rx + d, ry);
                    octx.lineTo(rx + d + 24, ry + 24);
                }
                octx.stroke();
                octx.restore();

                // Mặt đứng tường bevel (8px dưới cùng)
                octx.fillStyle = '#231E1B';
                octx.fillRect(rx, ry + 24, ts, 8);

                // Viền mực nâu sepia sắc nét
                octx.strokeStyle = '#2B2623';
                octx.lineWidth = 1;
                octx.strokeRect(rx, ry, ts, ts);
            }
        }

        this.staticMapCanvas = off;
    }

    addClearedGuard(guardId) {
        if (guardId) {
            this.myClearedGuards.add(guardId);
            this.minimapDirty = true;
        }
    }

    /**
     * Client-Side Prediction: Phản hồi ngay lập tức (0ms) khi người chơi bấm phím/D-Pad
     * Trả về: 'WALL' (chặn, không gửi server), 'SERVER_ONLY' (gửi server, chờ modal/notice), 'PREDICTED' (di chuyển ngay)
     */
    predictMove(dx, dy) {
        if (!this.grid) return 'WALL';
        const tx = this.playerX + dx;
        const ty = this.playerY + dy;

        if (tx < 0 || tx >= this.mapW || ty < 0 || ty >= this.mapH) return 'WALL';

        const tile = this.grid[ty][tx];
        if (tile === 1) return 'WALL';

        // Nếu là lính canh chưa giải -> gửi server mở Modal, không bước đè lên
        if (tile === 2 && !this.myClearedGuards.has(tx + '_' + ty)) {
            return 'SERVER_ONLY';
        }

        // Nếu là cổng Đích nhưng chưa đủ chìa -> gửi server báo NOTICE, không bước đè lên
        if (tile === 3 && this.myClearedGuards.size < this.minGuards) {
            return 'SERVER_ONLY';
        }

        // Ghi lại dấu chân
        if (this.lastRecordedStepX !== null && (this.lastRecordedStepX !== tx || this.lastRecordedStepY !== ty)) {
            this.footprintTrail.unshift({ x: this.playerX, y: this.playerY });
            if (this.footprintTrail.length > 2) {
                this.footprintTrail.pop();
            }
            this.lastRecordedStepX = tx;
            this.lastRecordedStepY = ty;
        }

        this.prevPredictedX = this.playerX;
        this.prevPredictedY = this.playerY;
        this.playerX = tx;
        this.playerY = ty;
        this.targetCamX = tx * this.tileSize + this.tileSize / 2;
        this.targetCamY = ty * this.tileSize + this.tileSize / 2;
        this.lastPredictTime = performance.now();
        this.minimapDirty = true;

        return 'PREDICTED';
    }

    /**
     * Đồng bộ cứng lại tọa độ từ Server (khi trả lời sai bị đá văng, hoặc khi vào Trivia)
     */
    forceReconcile(x, y) {
        this.playerX = x;
        this.playerY = y;
        this.prevPredictedX = x;
        this.prevPredictedY = y;
        this.lastPredictTime = 0;
        this.targetCamX = x * this.tileSize + this.tileSize / 2;
        this.targetCamY = y * this.tileSize + this.tileSize / 2;
        this.lastRecordedStepX = x;
        this.lastRecordedStepY = y;
        this.minimapDirty = true;
    }

    updateSnapshot(snap, myId) {
        this.myId = myId;
        if (!snap || !snap.p) return;
        this.players = snap.p;
        this.minimapDirty = true;

        const now = performance.now();
        const activeIds = new Set();

        for (let i = 0; i < this.players.length; i++) {
            const p = this.players[i];
            const [id, name, x, y, lives, status, cleared, hasShield] = p;
            activeIds.add(id);

            if (id === myId) {
                if (hasShield !== undefined) {
                    this.myHasShield = Boolean(hasShield);
                }

                // Server Reconciliation: tránh giật lùi khi gói SNAP đến chậm 1 nhịp so với Prediction
                const inPredictWindow = (now - this.lastPredictTime) < 250;
                const matchedPrediction = (x === this.playerX && y === this.playerY);
                const isStalePrevPos = (x === this.prevPredictedX && y === this.prevPredictedY);

                if (matchedPrediction) {
                    // Server đã xác nhận đúng tọa độ dự đoán
                    this.prevPredictedX = x;
                    this.prevPredictedY = y;
                } else if (status === 'MOVING' && inPredictWindow && isStalePrevPos) {
                    // Gói SNAP cũ hơn bước đi vừa dự đoán -> bỏ qua không kéo lùi
                } else {
                    // Đồng bộ lại theo Server (đá văng, hết mạng, hoặc hết cửa sổ dự đoán)
                    if (this.lastRecordedStepX === null) {
                        this.lastRecordedStepX = x;
                        this.lastRecordedStepY = y;
                    } else if (this.lastRecordedStepX !== x || this.lastRecordedStepY !== y) {
                        this.footprintTrail.unshift({ x: this.lastRecordedStepX, y: this.lastRecordedStepY });
                        if (this.footprintTrail.length > 2) {
                            this.footprintTrail.pop();
                        }
                        this.lastRecordedStepX = x;
                        this.lastRecordedStepY = y;
                    }

                    this.playerX = x;
                    this.playerY = y;
                    this.prevPredictedX = x;
                    this.prevPredictedY = y;
                    this.targetCamX = x * this.tileSize + this.tileSize / 2;
                    this.targetCamY = y * this.tileSize + this.tileSize / 2;
                }
            } else {
                // Khởi tạo vị trí nội suy cho người chơi khác
                if (!this.otherRenderPos.has(id)) {
                    this.otherRenderPos.set(id, { x, y });
                }
            }
        }

        // Dọn dẹp bộ nhớ cho người chơi đã thoát
        for (const id of this.otherRenderPos.keys()) {
            if (!activeIds.has(id)) {
                this.otherRenderPos.delete(id);
            }
        }
    }

    updateExplored(visionRadius) {
        if (!this.explored || this.explored.length !== this.mapH) return;
        if (this.lastExploredX === this.playerX &&
            this.lastExploredY === this.playerY &&
            this.lastExploredRadius === visionRadius) {
            return;
        }

        this.lastExploredX = this.playerX;
        this.lastExploredY = this.playerY;
        this.lastExploredRadius = visionRadius;

        const rCeil = Math.ceil(visionRadius);
        const rSq = visionRadius * visionRadius;
        const minY = Math.max(0, this.playerY - rCeil);
        const maxY = Math.min(this.mapH - 1, this.playerY + rCeil);
        const minX = Math.max(0, this.playerX - rCeil);
        const maxX = Math.min(this.mapW - 1, this.playerX + rCeil);

        for (let y = minY; y <= maxY; y++) {
            const dy = y - this.playerY;
            const dySq = dy * dy;
            const row = this.explored[y];
            for (let x = minX; x <= maxX; x++) {
                if (row[x]) continue;
                const dx = x - this.playerX;
                if (dx * dx + dySq <= rSq) {
                    row[x] = 1;
                    this.minimapDirty = true;
                }
            }
        }
    }

    startRenderLoop() {
        const loop = (now) => {
            this.render(now);
            requestAnimationFrame(loop);
        };
        requestAnimationFrame(loop);
    }

    render(now = performance.now()) {
        // Không tiêu tốn GPU/CPU khi đang ở màn hình Join / Phòng chờ / Bục giải
        if (!this.grid || this.canvas.offsetParent === null) {
            this.lastFrameTime = now;
            return;
        }

        const dt = Math.min(0.05, Math.max(0.001, (now - this.lastFrameTime) / 1000));
        this.lastFrameTime = now;

        const ctx = this.ctx;
        const w = this.canvas.width;
        const h = this.canvas.height;
        const ts = this.tileSize;

        // Nội suy mượt độc lập FPS (60Hz / 120Hz / 144Hz đều mượt như nhau)
        const playerLerp = 1 - Math.exp(-26 * dt);
        const camLerp = 1 - Math.exp(-16 * dt);

        this.renderX += (this.playerX - this.renderX) * playerLerp;
        this.renderY += (this.playerY - this.renderY) * playerLerp;
        if (Math.abs(this.playerX - this.renderX) < 0.002) this.renderX = this.playerX;
        if (Math.abs(this.playerY - this.renderY) < 0.002) this.renderY = this.playerY;

        this.camX += (this.targetCamX - this.camX) * camLerp;
        this.camY += (this.targetCamY - this.camY) * camLerp;

        const offsetX = Math.floor(w / 2 - this.camX);
        const offsetY = Math.floor(h / 2 - this.camY);

        // Tính phạm vi ô nhìn thấy trên màn hình (Viewport Culling)
        const startX = Math.max(0, Math.floor(-offsetX / ts) - 1);
        const endX = Math.min(this.mapW - 1, Math.ceil((w - offsetX) / ts) + 1);
        const startY = Math.max(0, Math.floor(-offsetY / ts) - 1);
        const endY = Math.min(this.mapH - 1, Math.ceil((h - offsetY) / ts) + 1);

        // Cập nhật bán kính tầm nhìn & vùng đã khám phá (chỉ chạy khi đổi ô / đổi bán kính)
        const isBoosted = Date.now() < this.visionBoostEndMs;
        const visionRadius = isBoosted ? 8.0 : 4.5;
        const visionRadiusSq = visionRadius * visionRadius;
        this.updateExplored(visionRadius);

        // Nền tối xung quanh ngoài rìa bản đồ
        ctx.fillStyle = '#231E1B';
        ctx.fillRect(0, 0, w, h);

        ctx.save();
        ctx.translate(offsetX, offsetY);

        // =================================================================
        // 1. VẼ LỚP BẢN ĐỒ TĨNH (NỀN + LƯỚI + TƯỜNG 2.5D) BẰNG 1 LỆNH DRAWIMAGE
        // =================================================================
        if (this.staticMapCanvas) {
            const sx = startX * ts;
            const sy = startY * ts;
            const sw = (endX - startX + 1) * ts;
            const sh = (endY - startY + 1) * ts;
            if (sw > 0 && sh > 0) {
                ctx.drawImage(this.staticMapCanvas, sx, sy, sw, sh, sx, sy, sw, sh);
            }
        }

        // =================================================================
        // 2. VẼ 2 CẶP DẤU CHÂN MỜ PHÍA SAU NHÂN VẬT KHI DI CHUYỂN
        // =================================================================
        for (let i = 0; i < this.footprintTrail.length; i++) {
            const step = this.footprintTrail[i];
            const sx = step.x * ts + ts / 2;
            const sy = step.y * ts + ts / 2;
            const alpha = (i === 0) ? 0.32 : 0.15;
            ctx.fillStyle = `rgba(29, 78, 216, ${alpha})`;

            ctx.beginPath();
            ctx.ellipse(sx - 3.5, sy + 1, 2, 3.5, 0.15, 0, Math.PI * 2);
            ctx.fill();

            ctx.beginPath();
            ctx.ellipse(sx + 3.5, sy - 1, 2, 3.5, -0.15, 0, Math.PI * 2);
            ctx.fill();
        }

        // =================================================================
        // 3. VẼ LÍNH CANH, CỔNG ĐÍCH & RƯƠNG (CHỈ TRONG VIEWPORT CULLING)
        // =================================================================
        const compassAngle = (now / 2000) % (Math.PI * 2);

        for (let y = startY; y <= endY; y++) {
            const expRow = this.explored[y];
            const gridRow = this.grid[y];
            for (let x = startX; x <= endX; x++) {
                if (!expRow[x]) continue;
                const tile = gridRow[x];
                if (tile < 2) continue;

                const cx = x * ts + ts / 2;
                const cy = y * ts + ts / 2;

                if (tile === 2) { // Lính Canh Cá Nhân
                    const guardId = x + '_' + y;
                    if (this.myClearedGuards.has(guardId)) {
                        ctx.beginPath();
                        ctx.arc(cx, cy, ts * 0.36, 0, Math.PI * 2);
                        ctx.fillStyle = 'rgba(45, 106, 79, 0.16)';
                        ctx.fill();

                        ctx.save();
                        ctx.setLineDash([3, 3]);
                        ctx.strokeStyle = '#2D6A4F';
                        ctx.lineWidth = 2;
                        ctx.beginPath();
                        ctx.arc(cx, cy, ts * 0.36, 0, Math.PI * 2);
                        ctx.stroke();
                        ctx.restore();

                        ctx.beginPath();
                        ctx.moveTo(cx - 5, cy);
                        ctx.lineTo(cx - 1, cy + 4);
                        ctx.lineTo(cx + 6, cy - 4);
                        ctx.strokeStyle = '#2D6A4F';
                        ctx.lineWidth = 2.5;
                        ctx.lineCap = 'round';
                        ctx.lineJoin = 'round';
                        ctx.stroke();
                    } else {
                        ctx.beginPath();
                        ctx.arc(cx, cy, ts * 0.38, 0, Math.PI * 2);
                        ctx.fillStyle = '#B91C1C';
                        ctx.fill();
                        ctx.strokeStyle = '#FAF7F0';
                        ctx.lineWidth = 1.5;
                        ctx.stroke();

                        ctx.beginPath();
                        ctx.arc(cx, cy, ts * 0.30, 0, Math.PI * 2);
                        ctx.strokeStyle = 'rgba(250, 247, 240, 0.75)';
                        ctx.lineWidth = 1;
                        ctx.stroke();

                        ctx.fillStyle = '#FAF7F0';
                        ctx.font = 'bold 15px "Merriweather", Georgia, serif';
                        ctx.textAlign = 'center';
                        ctx.textBaseline = 'middle';
                        ctx.fillText('?', cx, cy + 0.5);
                    }
                } else if (tile === 3) { // Cổng Đích Trung tâm
                    const isUnlocked = (this.myClearedGuards.size >= this.minGuards);

                    if (!isUnlocked) {
                        ctx.save();
                        ctx.setLineDash([4, 4]);
                        ctx.strokeStyle = '#6E655F';
                        ctx.lineWidth = 2;
                        ctx.beginPath();
                        ctx.arc(cx, cy, ts * 0.40, 0, Math.PI * 2);
                        ctx.stroke();
                        ctx.restore();

                        ctx.strokeStyle = '#6E655F';
                        ctx.lineWidth = 2;
                        ctx.beginPath();
                        ctx.arc(cx, cy - 3, 5, Math.PI, 0);
                        ctx.stroke();

                        ctx.fillStyle = '#6E655F';
                        ctx.fillRect(cx - 7, cy - 2, 14, 11);

                        ctx.fillStyle = '#FAF7F0';
                        ctx.beginPath();
                        ctx.arc(cx, cy + 2, 1.8, 0, Math.PI * 2);
                        ctx.fill();
                        ctx.fillRect(cx - 1, cy + 2, 2, 4);
                    } else {
                        ctx.save();
                        ctx.translate(cx, cy);
                        ctx.rotate(compassAngle);

                        ctx.strokeStyle = '#B47B2B';
                        ctx.lineWidth = 1.5;
                        ctx.beginPath();
                        ctx.arc(0, 0, ts * 0.42, 0, Math.PI * 2);
                        ctx.stroke();

                        ctx.strokeStyle = 'rgba(180, 123, 43, 0.4)';
                        ctx.lineWidth = 1;
                        ctx.beginPath();
                        ctx.arc(0, 0, ts * 0.35, 0, Math.PI * 2);
                        ctx.stroke();

                        for (let i = 0; i < 4; i++) {
                            ctx.save();
                            ctx.rotate(i * Math.PI / 2);

                            ctx.beginPath();
                            ctx.moveTo(0, 0);
                            ctx.lineTo(0, -ts * 0.44);
                            ctx.lineTo(-ts * 0.12, 0);
                            ctx.closePath();
                            ctx.fillStyle = '#B47B2B';
                            ctx.fill();

                            ctx.beginPath();
                            ctx.moveTo(0, 0);
                            ctx.lineTo(0, -ts * 0.44);
                            ctx.lineTo(ts * 0.12, 0);
                            ctx.closePath();
                            ctx.fillStyle = '#E5C07B';
                            ctx.fill();

                            ctx.restore();
                        }

                        ctx.beginPath();
                        ctx.arc(0, 0, 3.5, 0, Math.PI * 2);
                        ctx.fillStyle = '#2B2623';
                        ctx.fill();
                        ctx.strokeStyle = '#FAF7F0';
                        ctx.lineWidth = 1;
                        ctx.stroke();

                        ctx.restore();
                    }
                } else if (tile === 4) { // Rương Cổ Vật
                    const chestId = x + '_' + y;
                    if (!this.hiddenChests || !this.hiddenChests.has(chestId)) {
                        this.drawChest(ctx, cx, cy, ts);
                    }
                }
            }
        }

        // =================================================================
        // 4. VẼ NHÂN VẬT NGƯỜI CHƠI (NỘI SUY MƯỢT, KHÔNG DÙNG SHADOWBLUR)
        // =================================================================
        const otherLerp = 1 - Math.exp(-18 * dt);

        for (let i = 0; i < this.players.length; i++) {
            const p = this.players[i];
            const [id, name, px, py, lives, status, cleared, hasShield] = p;
            const isMe = (id === this.myId);

            let drawX = px;
            let drawY = py;

            if (isMe) {
                drawX = this.renderX;
                drawY = this.renderY;
            } else {
                const dx = px - this.playerX;
                const dy = py - this.playerY;
                if (dx * dx + dy * dy > visionRadiusSq) {
                    continue;
                }
                const pos = this.otherRenderPos.get(id);
                if (pos) {
                    pos.x += (px - pos.x) * otherLerp;
                    pos.y += (py - pos.y) * otherLerp;
                    drawX = pos.x;
                    drawY = pos.y;
                }
            }

            const rx = drawX * ts + ts / 2;
            const ry = drawY * ts + ts / 2;
            const isEliminated = (status === 'ELIMINATED' || lives <= 0);
            const playerHasShield = isMe ? this.myHasShield : Boolean(hasShield);

            // Vòng hào quang xanh ngọc (không dùng shadowBlur nặng GPU)
            if (playerHasShield && !isEliminated) {
                ctx.beginPath();
                ctx.arc(rx, ry, ts * 0.56, 0, Math.PI * 2);
                ctx.strokeStyle = 'rgba(13, 148, 136, 0.28)';
                ctx.lineWidth = 5;
                ctx.stroke();

                ctx.beginPath();
                ctx.arc(rx, ry, ts * 0.50, 0, Math.PI * 2);
                ctx.strokeStyle = '#0D9488';
                ctx.lineWidth = 2;
                ctx.stroke();
            }

            if (isEliminated) {
                ctx.beginPath();
                ctx.arc(rx, ry, ts * 0.36, 0, Math.PI * 2);
                ctx.fillStyle = 'rgba(100, 116, 139, 0.85)';
                ctx.fill();
                ctx.lineWidth = 1.5;
                ctx.strokeStyle = '#64748B';
                ctx.stroke();

                ctx.beginPath();
                ctx.moveTo(rx - 4, ry - 4);
                ctx.lineTo(rx + 4, ry + 4);
                ctx.moveTo(rx + 4, ry - 4);
                ctx.lineTo(rx - 4, ry + 4);
                ctx.strokeStyle = '#FAF7F0';
                ctx.lineWidth = 2;
                ctx.lineCap = 'round';
                ctx.stroke();

                if (isMe || this.showOtherNames) {
                    ctx.fillStyle = '#6E655F';
                    ctx.font = 'bold 10px "Be Vietnam Pro", sans-serif';
                    ctx.textAlign = 'center';
                    ctx.textBaseline = 'alphabetic';
                    ctx.fillText((name || 'Player') + ' (Đã loại)', rx, ry - ts * 0.45);
                }
            } else {
                ctx.beginPath();
                ctx.arc(rx, ry, ts * 0.38, 0, Math.PI * 2);

                if (isMe) {
                    ctx.fillStyle = '#1D4ED8';
                    ctx.fill();
                    ctx.lineWidth = 2.5;
                    ctx.strokeStyle = '#FAF7F0';
                    ctx.stroke();

                    ctx.beginPath();
                    ctx.arc(rx, ry, ts * 0.26, 0, Math.PI * 2);
                    ctx.strokeStyle = 'rgba(250, 247, 240, 0.55)';
                    ctx.lineWidth = 1;
                    ctx.stroke();
                } else {
                    ctx.fillStyle = '#6B21A8';
                    ctx.fill();
                    ctx.lineWidth = 2;
                    ctx.strokeStyle = '#FAF7F0';
                    ctx.stroke();
                }

                if (isMe || this.showOtherNames) {
                    const displayName = name || 'Player';
                    ctx.font = 'bold 10px "Be Vietnam Pro", sans-serif';
                    const textWidth = ctx.measureText(displayName).width;
                    const tagW = textWidth + 10;
                    const tagH = 15;
                    const tagX = rx - tagW / 2;
                    const tagY = ry - ts * 0.5 - tagH;

                    ctx.fillStyle = 'rgba(250, 247, 240, 0.95)';
                    ctx.fillRect(tagX, tagY, tagW, tagH);
                    ctx.strokeStyle = isMe ? '#1D4ED8' : '#6B21A8';
                    ctx.lineWidth = 1;
                    ctx.strokeRect(tagX, tagY, tagW, tagH);

                    ctx.fillStyle = '#2B2623';
                    ctx.textAlign = 'center';
                    ctx.textBaseline = 'middle';
                    ctx.fillText(displayName, rx, tagY + tagH / 2);
                }
            }
        }

        // =================================================================
        // 5. PHỦ SƯƠNG MÙ 3 LỚP (VIEWPORT CULLING + SQUARED DISTANCE)
        // =================================================================
        if (this.explored && this.explored.length === this.mapH) {
            // Vẽ gộp 2 pass (đặc & mờ) để tránh đổi fillStyle liên tục mỗi ô
            ctx.fillStyle = '#231E1B';
            for (let y = startY; y <= endY; y++) {
                const expRow = this.explored[y];
                const ry = y * ts;
                for (let x = startX; x <= endX; x++) {
                    if (!expRow[x]) {
                        ctx.fillRect(x * ts, ry, ts, ts);
                    }
                }
            }

            ctx.fillStyle = 'rgba(43, 38, 35, 0.45)';
            for (let y = startY; y <= endY; y++) {
                const expRow = this.explored[y];
                const dy = y - this.renderY;
                const dySq = dy * dy;
                const ry = y * ts;
                for (let x = startX; x <= endX; x++) {
                    if (!expRow[x]) continue;
                    const dx = x - this.renderX;
                    if (dx * dx + dySq > visionRadiusSq) {
                        ctx.fillRect(x * ts, ry, ts, ts);
                    }
                }
            }

            // Vùng sáng trực tiếp viền mềm bám mượt theo renderX, renderY
            const pcx = this.renderX * ts + ts / 2;
            const pcy = this.renderY * ts + ts / 2;
            const rInner = Math.max(0, (visionRadius - 1.8) * ts);
            const rOuter = visionRadius * ts;

            const grad = ctx.createRadialGradient(pcx, pcy, rInner, pcx, pcy, rOuter);
            grad.addColorStop(0, 'rgba(43, 38, 35, 0)');
            grad.addColorStop(1, 'rgba(43, 38, 35, 0.45)');

            ctx.fillStyle = grad;
            ctx.beginPath();
            ctx.arc(pcx, pcy, rOuter, 0, Math.PI * 2);
            ctx.fill();
        }

        ctx.restore();

        // 6. Vẽ Minimap Radar (Throttle ~15Hz hoặc khi có thay đổi để tiết kiệm CPU)
        if (this.minimapDirty && (now - this.lastMinimapRender >= 66)) {
            this.renderMinimap(visionRadius, visionRadiusSq);
            this.lastMinimapRender = now;
            this.minimapDirty = false;
        }
    }

    drawChest(ctx, cx, cy, ts) {
        ctx.save();
        ctx.translate(cx, cy);

        const w = ts * 0.62;
        const h = ts * 0.48;
        const x = -w / 2;
        const y = -h / 2 + ts * 0.04;

        ctx.fillStyle = '#78350F';
        ctx.fillRect(x, y + h * 0.35, w, h * 0.65);
        ctx.strokeStyle = '#B47B2B';
        ctx.lineWidth = 1.8;
        ctx.strokeRect(x, y + h * 0.35, w, h * 0.65);

        ctx.beginPath();
        ctx.moveTo(x, y + h * 0.35);
        ctx.quadraticCurveTo(0, y - h * 0.15, x + w, y + h * 0.35);
        ctx.closePath();
        ctx.fillStyle = '#92400E';
        ctx.fill();
        ctx.strokeStyle = '#B47B2B';
        ctx.lineWidth = 1.8;
        ctx.stroke();

        const strapW = w * 0.12;
        ctx.fillStyle = '#B47B2B';
        ctx.fillRect(x + w * 0.22, y + h * 0.15, strapW, h * 0.85);
        ctx.fillRect(x + w * 0.66, y + h * 0.15, strapW, h * 0.85);

        const lockW = w * 0.18;
        const lockH = h * 0.26;
        const lockX = -lockW / 2;
        const lockY = y + h * 0.32;
        ctx.fillStyle = '#F59E0B';
        ctx.fillRect(lockX, lockY, lockW, lockH);
        ctx.strokeStyle = '#2B2623';
        ctx.lineWidth = 1;
        ctx.strokeRect(lockX, lockY, lockW, lockH);

        ctx.beginPath();
        ctx.arc(0, lockY + lockH * 0.42, 1.8, 0, Math.PI * 2);
        ctx.fillStyle = '#2B2623';
        ctx.fill();
        ctx.beginPath();
        ctx.moveTo(0, lockY + lockH * 0.42);
        ctx.lineTo(0, lockY + lockH * 0.75);
        ctx.strokeStyle = '#2B2623';
        ctx.lineWidth = 1.2;
        ctx.stroke();

        ctx.restore();
    }

    renderMinimap(visionRadius, visionRadiusSq) {
        if (!this.minimapCtx || !this.grid) return;
        if (this.minimapCanvas.offsetParent === null) return;

        const mCtx = this.minimapCtx;
        const mw = this.minimapCanvas.width;
        const mh = this.minimapCanvas.height;

        // Nền sương mù đặc làm gốc (đỡ phải vẽ từng ô chưa khám phá!)
        mCtx.fillStyle = '#231E1B';
        mCtx.fillRect(0, 0, mw, mh);

        const scaleX = mw / this.mapW;
        const scaleY = mh / this.mapH;
        const cellW = scaleX + 0.4;
        const cellH = scaleY + 0.4;

        // 1. Chỉ vẽ các ô ĐÃ KHÁM PHÁ
        for (let y = 0; y < this.mapH; y++) {
            const expRow = this.explored[y];
            const gridRow = this.grid[y];
            const my = y * scaleY;
            const dy = y - this.playerY;
            const dySq = dy * dy;

            for (let x = 0; x < this.mapW; x++) {
                if (!expRow[x]) continue;

                const tile = gridRow[x];
                const mx = x * scaleX;

                if (tile === 1) {
                    mCtx.fillStyle = '#2B2623';
                } else if (tile === 2) {
                    mCtx.fillStyle = this.myClearedGuards.has(x + '_' + y) ? '#2D6A4F' : '#B91C1C';
                } else if (tile === 3) {
                    mCtx.fillStyle = '#B47B2B';
                } else if (tile === 4 && !(this.hiddenChests && this.hiddenChests.has(x + '_' + y))) {
                    mCtx.fillStyle = '#B47B2B';
                } else {
                    mCtx.fillStyle = '#FAF7F0';
                }
                mCtx.fillRect(mx, my, cellW, cellH);

                // Phủ lớp mực mờ cho ô đã khám phá nhưng ngoài vùng sáng
                const dx = x - this.playerX;
                if (dx * dx + dySq > visionRadiusSq) {
                    mCtx.fillStyle = 'rgba(43, 38, 35, 0.45)';
                    mCtx.fillRect(mx, my, cellW, cellH);
                }
            }
        }

        // 2. Vẽ các chấm người chơi trong tầm nhìn
        for (let i = 0; i < this.players.length; i++) {
            const p = this.players[i];
            const [id, name, px, py, lives, status, cleared, hasShield] = p;
            const isMe = (id === this.myId);
            const drawX = isMe ? this.playerX : px;
            const drawY = isMe ? this.playerY : py;

            if (!isMe) {
                const dx = px - this.playerX;
                const dy = py - this.playerY;
                if (dx * dx + dy * dy > visionRadiusSq) continue;
            }

            const isEliminated = (status === 'ELIMINATED' || lives <= 0);
            const playerHasShield = isMe ? this.myHasShield : Boolean(hasShield);
            const pmx = drawX * scaleX + scaleX / 2;
            const pmy = drawY * scaleY + scaleY / 2;

            if (playerHasShield && !isEliminated) {
                mCtx.beginPath();
                mCtx.arc(pmx, pmy, isMe ? 5.5 : 4.5, 0, Math.PI * 2);
                mCtx.strokeStyle = '#0D9488';
                mCtx.lineWidth = 1.5;
                mCtx.stroke();
            }

            mCtx.beginPath();
            mCtx.arc(pmx, pmy, isMe ? 3.5 : 2.5, 0, Math.PI * 2);

            if (isEliminated) {
                mCtx.fillStyle = '#94A3B8';
                mCtx.fill();
            } else if (isMe) {
                mCtx.fillStyle = '#1D4ED8';
                mCtx.fill();
                mCtx.strokeStyle = '#FAF7F0';
                mCtx.lineWidth = 1;
                mCtx.stroke();
            } else {
                mCtx.fillStyle = '#6B21A8';
                mCtx.fill();
            }
        }

        // 3. Viền mềm vùng sáng trực tiếp trên Minimap
        const localPx = this.playerX * scaleX + scaleX / 2;
        const localPy = this.playerY * scaleY + scaleY / 2;
        const rInnerM = Math.max(0, (visionRadius - 1.8) * scaleX);
        const rOuterM = visionRadius * scaleX;

        const gradM = mCtx.createRadialGradient(localPx, localPy, rInnerM, localPx, localPy, rOuterM);
        gradM.addColorStop(0, 'rgba(43, 38, 35, 0)');
        gradM.addColorStop(1, 'rgba(43, 38, 35, 0.45)');

        mCtx.fillStyle = gradM;
        mCtx.beginPath();
        mCtx.arc(localPx, localPy, rOuterM, 0, Math.PI * 2);
        mCtx.fill();

        // 4. Viền đôi mực nâu #2B2623 quanh Radar
        mCtx.strokeStyle = '#2B2623';
        mCtx.lineWidth = 2;
        mCtx.strokeRect(0, 0, mw, mh);
        mCtx.strokeStyle = '#D6CCB8';
        mCtx.lineWidth = 1;
        mCtx.strokeRect(3, 3, mw - 6, mh - 6);
    }
}

window.GameRenderer = GameRenderer;
