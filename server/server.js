/**
 * SyncTube WebSocket Server
 * Relay сервер — JSON sync only, no media traffic.
 */

const WebSocket = require('ws');
const http = require('http');
const url = require('url');

const PORT = process.env.PORT || 8080;
const HEARTBEAT_INTERVAL = 20_000; // перевіряємо живість кожні 20с
const HEARTBEAT_TIMEOUT  = 35_000; // вважаємо мертвим якщо немає pong/повідомлення за 35с

const server = http.createServer((req, res) => {
    res.writeHead(200);
    res.end('SyncTube Signaling OK');
});
const wss = new WebSocket.Server({ server });

// roomId -> Map<peerId, WebSocket>
const rooms = new Map();

wss.on('connection', (ws, req) => {
    const parsed = url.parse(req.url, true);
    const roomId = parsed.pathname?.split('/')[2];
    const peerId = parsed.query.peerId;
    const isCreator = parsed.query.creator === '1'; // творець кімнати

    if (!roomId || !peerId) {
        ws.close(1008, 'Missing roomId or peerId');
        return;
    }

    console.log(`[+] ${peerId} → room ${roomId}`);

    // Перевірка існування кімнати тільки при явному join (не create)
    // Кімната вважається існуючою якщо в ній є хоча б один активний учасник
    const roomExists = rooms.has(roomId) && rooms.get(roomId).size > 0;
    if (!isCreator && !roomExists) {
        send(ws, { type: 'room_not_found', roomId });
        setTimeout(() => { try { ws.close(1008, 'Room not found'); } catch(_){} }, 100);
        return;
    }

    if (!rooms.has(roomId)) rooms.set(roomId, new Map());
    const room = rooms.get(roomId);

    // Якщо peerId вже в кімнаті (reconnect) — закриваємо старе з'єднання
    if (room.has(peerId)) {
        const oldWs = room.get(peerId);
        try { oldWs.terminate(); } catch (_) {}
        room.delete(peerId);
    }

    const existingPeers = [...room.keys()];
    room.set(peerId, ws);

    // Heartbeat state
    ws.isAlive = true;
    ws.lastSeen = Date.now();

    // Новому учаснику — список існуючих
    send(ws, { type: 'room_joined', peers: existingPeers });

    // Існуючим — що хтось приєднався
    broadcastRoom(room, peerId, { type: 'peer_joined', peerId });

    ws.on('message', (data) => {
        ws.isAlive = true;
        ws.lastSeen = Date.now();

        try {
            const msg = JSON.parse(data.toString());

            // Ігноруємо ping від клієнта
            if (msg.type === 'ping') {
                send(ws, { type: 'pong' });
                return;
            }

            if (msg.type === 'broadcast') {
                room.forEach((peerWs, pid) => {
                    if (pid !== peerId) {
                        send(peerWs, { type: 'message', from: peerId, payload: msg.payload });
                    }
                });
            } else if (msg.type === 'message' && msg.to) {
                const targetWs = room.get(msg.to);
                if (targetWs) send(targetWs, { type: 'message', from: peerId, payload: msg.payload });
            }
        } catch (e) {
            console.error(`Parse error from ${peerId}:`, e.message);
        }
    });

    ws.on('pong', () => {
        ws.isAlive = true;
        ws.lastSeen = Date.now();
    });

    ws.on('close', () => {
        removePeer(room, roomId, peerId);
    });

    ws.on('error', (err) => {
        console.error(`Error [${peerId}]:`, err.message);
        removePeer(room, roomId, peerId);
    });
});

function removePeer(room, roomId, peerId) {
    if (!room.has(peerId)) return; // вже видалено
    console.log(`[-] ${peerId} left room ${roomId}`);
    room.delete(peerId);
    broadcastRoom(room, peerId, { type: 'peer_left', peerId });
    if (room.size === 0) {
        rooms.delete(roomId);
        console.log(`   Room ${roomId} deleted (empty)`);
    }
}

// Перевіряємо живість з'єднань — видаляємо мертві
const heartbeatTimer = setInterval(() => {
    const now = Date.now();
    rooms.forEach((room, roomId) => {
        room.forEach((ws, peerId) => {
            if (now - ws.lastSeen > HEARTBEAT_TIMEOUT) {
                console.log(`[timeout] ${peerId} in ${roomId} — no activity, terminating`);
                ws.terminate();
                removePeer(room, roomId, peerId);
                return;
            }
            // Надсилаємо WebSocket-рівневий ping
            if (ws.readyState === WebSocket.OPEN) {
                ws.ping();
            }
        });
    });
}, HEARTBEAT_INTERVAL);

heartbeatTimer.unref(); // не блокуємо exit процесу

function send(ws, obj) {
    if (ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify(obj));
}

function broadcastRoom(room, excludeId, obj) {
    room.forEach((ws, pid) => { if (pid !== excludeId) send(ws, obj); });
}

server.listen(PORT, () => {
    console.log(`SyncTube server running on :${PORT}`);
});
