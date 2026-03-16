# SyncTube 🎬

**Android-додаток для спільного перегляду YouTube через P2P (WebRTC)**

---

## Архітектура

```
┌─────────────────────────────────────────────────────────────────┐
│                        SyncTube Android                          │
│                                                                  │
│  ┌──────────┐   ┌──────────────┐   ┌──────────────────────────┐ │
│  │ ExoPlayer│   │ WebRtcManager│   │    InnertubeService       │ │
│  │ (Media3) │   │  (DataChannel│   │  (YouTube streams без     │ │
│  │          │   │   P2P sync)  │   │   офіційного API)         │ │
│  └────┬─────┘   └──────┬───────┘   └──────────────────────────┘ │
│       │                │                                         │
│  ┌────▼─────┐   ┌──────▼───────┐   ┌──────────────────────────┐ │
│  │AdBlock   │   │ Signaling    │   │   SponsorBlockService     │ │
│  │Interceptor│   │ Client (WS) │   │  (пропуск спонсорів)      │ │
│  └──────────┘   └──────┬───────┘   └──────────────────────────┘ │
└───────────────────────┼─────────────────────────────────────────┘
                         │ тільки SDP/ICE handshake
                    ┌────▼────┐
                    │Signaling│  ← мінімальний Node.js relay
                    │ Server  │    ~50 рядків
                    └────┬────┘
                         │ медіатрафік НЕ проходить
              P2P DataChannel (WebRTC)
         ┌───────────────┴───────────────┐
    Peer A                           Peer B
  (VideoState JSON)           (VideoState JSON)
```

## Технічний стек

| Компонент | Технологія |
|-----------|-----------|
| Мова | Kotlin |
| UI | Jetpack Compose |
| Архітектура | MVVM + Clean Architecture |
| DI | Hilt |
| P2P синхронізація | WebRTC DataChannel |
| Відеоплеєр | ExoPlayer (Media3) |
| YouTube streams | Innertube API (неофіційний) |
| AdBlock | OkHttp Interceptor |
| SponsorBlock | sponsor.ajay.app API |
| Навігація | Navigation Compose |

---

## Структура проекту

```
app/src/main/java/com/synctube/
├── core/
│   ├── di/             AppModule.kt       — Hilt DI
│   ├── network/        WebRtcManager.kt   — P2P з'єднання
│   │                   SignalingClient.kt — WebSocket signaling
│   │                   AdBlockInterceptor.kt
│   └── player/         PlayerController.kt — ExoPlayer + SponsorBlock
│
├── data/
│   └── remote/
│       ├── innertube/  InnertubeService.kt — YouTube потоки
│       └── sponsorblock/ SponsorBlockService.kt
│
├── domain/
│   └── model/          Models.kt — всі data класи
│
└── presentation/
    ├── home/           HomeScreen.kt — екран створення/приєднання
    └── room/           RoomScreen.kt + RoomViewModel.kt

server/
└── server.js           — Node.js signaling relay (50 рядків)
```

---

## Як це працює

### 1. AdBlock
Рекламні запити блокуються на рівні OkHttp Interceptor — до того як вони досягнуть мережі.  
Innertube API з `clientName: "ANDROID"` повертає прямі URL стрімів без рекламних вставок.

### 2. SponsorBlock
При завантаженні відео робиться запит до `sponsor.ajay.app/api/skipSegments/{videoId}`.  
ExoPlayer перевіряє позицію кожні 500мс і автоматично перемотує через спонсорські сегменти.

### 3. P2P синхронізація
```
Крок 1: Обидва пристрої підключаються до Signaling Server
Крок 2: Обмін SDP offer/answer через WebSocket (через сервер)
Крок 3: Обмін ICE кандидатами (через сервер)
Крок 4: Встановлення прямого P2P з'єднання (WebRTC)
Крок 5: Signaling Server більше не потрібен
Крок 6: Стан плеєра (JSON) передається через DataChannel
```

**Корекція затримки:**
```kotlin
// Вимірюємо RTT через ping/pong
val rtt = System.currentTimeMillis() - ping.sentAtMs
averageLatencyMs = (averageLatencyMs + rtt) / 2

// Корегуємо позицію при синхронізації
val correctedPosition = state.positionMs + averageLatencyMs / 2
```

**Запобігання "echo" (зациклення):**
```kotlin
private var isApplyingRemoteState = false

fun applyRemoteState(state: VideoState) {
    isApplyingRemoteState = true
    // ... застосовуємо стан від піра
    isApplyingRemoteState = false
}

// Локальні зміни ігноруються під час застосування remote стану
fun onLocalPlayerEvent() {
    if (isApplyingRemoteState) return
    broadcastState()
}
```

---

## Налаштування

### 1. Signaling Server

```bash
cd server
npm install ws
node server.js
# Або на Railway: railway up
```

Оновіть URL у `app/build.gradle.kts`:
```kotlin
buildConfigField("String", "SIGNALING_SERVER_URL", "\"wss://your-server.com\"")
```

### 2. Android проект

```bash
# Відкрити в Android Studio Hedgehog+
# Sync Gradle
# Run on device (API 26+)
```

---

## Функції MVP

- [x] P2P синхронізація play/pause/seek
- [x] AdBlock (OkHttp Interceptor + Innertube)
- [x] SponsorBlock з маркерами на прогрес-барі
- [x] Пошук відео через Innertube
- [x] Чат у кімнаті
- [x] Плейлист
- [x] Корекція мережевої затримки
- [x] Fullscreen режим
- [x] Швидкість відтворення (0.25x – 2x)
- [x] Код кімнати (6 символів)

## Наступні кроки

- [ ] Якість відео (вибір 360p/720p/1080p)
- [ ] Субтитри
- [ ] Реакції синхронізовані з таймкодом
- [ ] Аватари учасників
- [ ] Deep link для запрошення (synctube://room/XXXXXX)
- [ ] TURN-сервер для складних NAT

---

## Важливі зауваження

> **Innertube API** — неофіційний. YouTube може змінити його структуру.  
> При зміні формату відповіді потрібно оновити парсинг у `InnertubeService.kt`.

> **Signaling Server** потрібен тільки для встановлення з'єднання (~1-2кб трафіку).  
> Медіа та стан плеєра передаються напряму P2P.

> **TURN сервер** потрібен якщо один з користувачів за симетричним NAT (корпоративна мережа).  
> Можна додати безкоштовний TURN через open-relay.metered.ca.
