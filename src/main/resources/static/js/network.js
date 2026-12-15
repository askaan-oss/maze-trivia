/* ===================================================================
   Multiplayer Maze Trivia — WebSocket Network Module
   Quản lý kết nối WebSocket động, Heartbeat PING/PONG, dispatch gói tin
   =================================================================== */

class NetworkManager {
    constructor() {
        this.ws = null;
        this.myId = null;
        this.heartbeatInterval = null;
        this.listeners = new Map();
        this.lastMoveTime = 0;
        this.moveCooldown = 125; // ms (khớp sát với MOVE_COOLDOWN_MS = 120ms của Server, tránh bị drop gói)
        this.hiddenChests = new Set(); // Duy trì danh sách rương đã bị nhặt và đang chờ hồi
    }

    connect() {
        const protocol = window.location.protocol === 'https:' ? 'wss://' : 'ws://';
        const wsUrl = protocol + window.location.host + '/ws/game';
        console.log(`[Network] Đang mở kết nối tới ${wsUrl}...`);

        this.ws = new WebSocket(wsUrl);

        this.ws.onopen = () => {
            console.log('[Network] WebSocket đã kết nối.');
            this.startHeartbeat();
            this.emit('connected');
        };

        this.ws.onmessage = (event) => {
            try {
                const packet = JSON.parse(event.data);
                this.handlePacket(packet);
            } catch (e) {
                console.error('[Network] Lỗi parse JSON:', event.data, e);
            }
        };

        this.ws.onclose = (event) => {
            console.warn('[Network] WebSocket đã đóng:', event);
            this.stopHeartbeat();
            this.emit('disconnected', event);
            setTimeout(() => this.connect(), 2000); // Tự động kết nối lại
        };

        this.ws.onerror = (err) => {
            console.error('[Network] Lỗi kết nối WebSocket:', err);
        };
    }

    handlePacket(packet) {
        const type = packet.t;
        if (type === 'WELCOME') {
            this.myId = packet.id;
            console.log('[Network] Nhận WELCOME với Session ID:', this.myId);
        } else if (type === 'PONG') {
            // Heartbeat ACK
        } else if (type === 'GAME_START') {
            this.hiddenChests.clear();
        } else if (type === 'CHEST_TAKEN') {
            if (packet.chestId) {
                this.hiddenChests.add(packet.chestId);
            }
        } else if (type === 'CHEST_RESPAWN') {
            if (packet.chestId) {
                this.hiddenChests.delete(packet.chestId);
            }
        }
        this.emit(type, packet);
    }

    canMoveNow() {
        return (performance.now() - this.lastMoveTime) >= this.moveCooldown;
    }

    sendMove(dx, dy) {
        const now = performance.now();
        if (now - this.lastMoveTime < this.moveCooldown) {
            return false;
        }
        this.lastMoveTime = now;

        this.send({
            t: 'MOVE',
            dx: dx,
            dy: dy
        });
        return true;
    }

    send(data) {
        if (this.ws && this.ws.readyState === WebSocket.OPEN) {
            this.ws.send(JSON.stringify(data));
        }
    }

    startHeartbeat() {
        this.stopHeartbeat();
        this.heartbeatInterval = setInterval(() => {
            this.send({ t: 'PING' });
        }, 25000);
    }

    stopHeartbeat() {
        if (this.heartbeatInterval) {
            clearInterval(this.heartbeatInterval);
            this.heartbeatInterval = null;
        }
    }

    on(type, callback) {
        if (!this.listeners.has(type)) {
            this.listeners.set(type, []);
        }
        this.listeners.get(type).push(callback);
    }

    emit(type, data) {
        const callbacks = this.listeners.get(type);
        if (callbacks) {
            callbacks.forEach(cb => cb(data));
        }
    }
}

window.network = new NetworkManager();
