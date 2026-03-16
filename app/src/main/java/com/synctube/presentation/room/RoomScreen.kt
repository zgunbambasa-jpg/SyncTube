package com.synctube.presentation.room

import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.launch
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.synctube.core.network.WebRtcManager
import com.synctube.domain.model.SponsorSegment
import com.synctube.domain.model.VideoInfo

@Composable
fun RoomScreen(
    roomId: String? = null,
    navController: NavController = rememberNavController(),
    viewModel: RoomViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val peerCount by viewModel.peerCount.collectAsState(initial = 0)
    val peers by viewModel.peers.collectAsState(initial = emptySet())
    var isFullscreen by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    // Приєднуємось до кімнати при першому запуску (roomId з навігації)
    LaunchedEffect(roomId) {
        if (roomId == null) return@LaunchedEffect
        when (connectionState) {
            WebRtcManager.ConnectionState.DISCONNECTED -> {
                // Звичайне приєднання (не creator)
                viewModel.joinRoom(roomId)
            }
            WebRtcManager.ConnectionState.CONNECTED,
            WebRtcManager.ConnectionState.CONNECTING -> {
                // Creator вже підключений з іншого ViewModel — просто синхронізуємо roomId
                viewModel.syncRoomId(roomId)
            }
            else -> {}
        }
    }

    // Якщо кімната не знайдена — повертаємось назад з повідомленням
    LaunchedEffect(connectionState) {
        if (connectionState == WebRtcManager.ConnectionState.ROOM_NOT_FOUND) {
            android.widget.Toast.makeText(
                context, "Кімната з таким кодом не існує", android.widget.Toast.LENGTH_LONG
            ).show()
            viewModel.leaveRoom()
            navController.popBackStack()
        }
    }

    Box(modifier = Modifier
        .fillMaxSize()
        .background(Color(0xFF0F0F0F))
        .consumeWindowInsets(WindowInsets.systemBars)
    ) {
        if (isFullscreen) {
            FullscreenPlayer(viewModel = viewModel, onExitFullscreen = { isFullscreen = false })
        } else {
            Column(modifier = Modifier.fillMaxSize().imePadding()) {
                // Верхній бар: назад + кімната + підключені користувачі
                RoomTopBar(
                    roomId = uiState.roomId ?: roomId,
                    peers = peers,
                    localPeerId = viewModel.localPeerId,
                    connectionState = connectionState,
                    onNavigateBack = { navController.popBackStack() },
                    onShare = {
                        val roomCode = uiState.roomId ?: roomId ?: return@RoomTopBar
                        val shareText = "Приєднуйся до перегляду у SyncTube!\nКод кімнати: $roomCode"
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, shareText)
                            putExtra(android.content.Intent.EXTRA_SUBJECT, "SyncTube — кімната $roomCode")
                        }
                        context.startActivity(
                            android.content.Intent.createChooser(intent, "Поділитися кімнатою")
                        )
                    }
                )
                PlayerSection(
                    viewModel = viewModel,
                    onFullscreen = { isFullscreen = true },
                    hideControls = uiState.showSearch,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                )
                BottomTabs(
                    viewModel = viewModel,
                    uiState = uiState,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        uiState.error?.let { error ->
            Snackbar(
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                action = { TextButton(onClick = viewModel::dismissError) { Text("OK") } }
            ) { Text(error) }
        }

        AnimatedVisibility(
            visible = playerState.lastSkippedSegment != null,
            enter = slideInVertically() + fadeIn(),
            exit = slideOutVertically() + fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        ) {
            playerState.lastSkippedSegment?.let { segment ->
                SponsorSkipToast(categoryLabel = segment.category.label)
            }
        }
    }
}

// ─── Player ───────────────────────────────────────────────────────────────────

@Composable
fun PlayerSection(
    viewModel: RoomViewModel,
    onFullscreen: () -> Unit,
    hideControls: Boolean = false,
    modifier: Modifier = Modifier
) {
    val webState by viewModel.webPlayerState.collectAsState()
    val uiState by viewModel.uiState.collectAsState()

    // Автоприховування контролів через 3 секунди
    var controlsVisible by remember { mutableStateOf(true) }
    LaunchedEffect(controlsVisible, webState.isPlaying) {
        if (controlsVisible && webState.isPlaying) {
            delay(3000)
            controlsVisible = false
        }
    }
    // Ховаємо контролі під час пошуку і скидаємо при закритті
    LaunchedEffect(hideControls) {
        if (hideControls) controlsVisible = false
    }
    val showControls = controlsVisible && !hideControls

    Box(
        modifier = modifier
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures { controlsVisible = !controlsVisible }
            }
    ) {
        if (webState.videoId.isNotEmpty()) {
            YouTubeWebPlayer(
                videoId = webState.videoId,
                isPlaying = webState.isPlaying,
                seekToMs = webState.seekToMs,
                seekVersion = webState.seekVersion,
                onPlayerReady = viewModel::onWebPlayerReady,
                onPositionChanged = viewModel::onWebPlayerPositionChanged,
                onPlayingChanged = viewModel::onWebPlayerStateChanged,
                onDurationChanged = viewModel::onWebPlayerDurationChanged,
                onQualitiesAvailable = viewModel::onWebPlayerQualitiesAvailable,
                onQualityChanged = viewModel::onWebPlayerQualityChanged,
                onVideoTapped = { controlsVisible = true },
                onTitleChanged = viewModel::onWebPlayerTitleChanged,
                currentQuality = webState.currentQuality,
                playbackSpeed = webState.playbackSpeed,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            // Плейсхолдер з вбудованим пошуком
            PlayerSearchPlaceholder(
                searchResults = uiState.searchResults,
                isSearching = uiState.isSearching,
                onSearch = viewModel::search,
                onVideoSelected = { viewModel.loadVideo(it.id) }
            )
        }

        if (uiState.isLoadingVideo) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center), color = Color.Red)
        }

        // Контролі з плавним fade
        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(500)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            PlayerControls(
                isPlaying = webState.isPlaying,
                currentPosition = webState.positionMs,
                duration = webState.durationMs,
                playbackSpeed = webState.playbackSpeed,
                sponsorSegments = emptyList(),
                availableQualities = webState.availableQualities,
                currentQuality = webState.currentQuality,
                onPlayPause = { viewModel.webPlayPause(); controlsVisible = true },
                onSeek = { viewModel.webSeekTo(it); controlsVisible = true },
                onSpeedChange = { viewModel.webSetSpeed(it) },
                onQualityChange = { viewModel.webSetQuality(it) },
                onFullscreen = onFullscreen,
            )
        }
    }
}

// ─── Player Search Placeholder ────────────────────────────────────────────────

@Composable
fun PlayerSearchPlaceholder(
    searchResults: List<VideoInfo>,
    isSearching: Boolean,
    onSearch: (String) -> Unit,
    onVideoSelected: (VideoInfo) -> Unit
) {
    var query by remember { mutableStateOf("") }

    fun doSearch() {
        val ytRegex = Regex("""(?:v=|youtu\.be/|embed/|shorts/)([a-zA-Z0-9_-]{11})""")
        val videoId = ytRegex.find(query)?.groupValues?.get(1)
        if (videoId != null) { onVideoSelected(VideoInfo(videoId, videoId, "", "https://i.ytimg.com/vi/$videoId/hqdefault.jpg", 0L)); query = "" }
        else if (query.isNotBlank()) onSearch(query)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F0F))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Заголовок
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.PlayCircle, null, tint = Color(0x66FFFFFF), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("Оберіть відео для перегляду", color = Color(0x88FFFFFF), fontSize = 13.sp)
        }

        // Поле пошуку
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Назва або YouTube URL...", color = Color.Gray, fontSize = 13.sp) },
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Red,
                    unfocusedBorderColor = Color(0xFF333333),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Color.Red
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Clear, null, tint = Color.Gray, modifier = Modifier.size(18.dp))
                    }
                }
            )
            Spacer(Modifier.width(6.dp))
            IconButton(
                onClick = { doSearch() },
                modifier = Modifier
                    .background(if (query.isNotBlank()) Color.Red else Color(0xFF2A2A2A), RoundedCornerShape(8.dp))
                    .size(44.dp)
            ) {
                Icon(Icons.Default.Search, "Пошук", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }

        Spacer(Modifier.height(8.dp))

        // Результати або стан пошуку — hasSearched запобігає "не знайдено" під час введення
        when {
            isSearching -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.Red, strokeWidth = 2.dp)
                    Text("Шукаємо...", color = Color.Gray, fontSize = 13.sp)
                }
            }
            searchResults.isNotEmpty() -> LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(searchResults) { video ->
                    VideoListItem(video = video, onClick = { onVideoSelected(video) })
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HintChip("Введіть назву відео")
                HintChip("Або вставте YouTube URL")
            }
        }
    }
}

@Composable
fun PlayerControls(
    isPlaying: Boolean,
    currentPosition: Long,
    duration: Long,
    playbackSpeed: Float,
    sponsorSegments: List<SponsorSegment>,
    availableQualities: List<String> = emptyList(),
    currentQuality: String = "auto",
    onPlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onQualityChange: (String) -> Unit = {},
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showQualityMenu by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(colors = listOf(Color.Transparent, Color(0xCC000000)))
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        SponsorAwareSeekBar(
            currentPosition = currentPosition,
            duration = duration,
            sponsorSegments = sponsorSegments,
            onSeek = onSeek
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { onSeek((currentPosition - 10_000L).coerceAtLeast(0L)) }) {
                Icon(Icons.Default.Replay10, "−10s", tint = Color.White)
            }
            IconButton(onClick = onPlayPause) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Пауза" else "Відтворити",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = { onSeek((currentPosition + 10_000L).coerceAtMost(duration)) }) {
                Icon(Icons.Default.Forward10, "+10s", tint = Color.White)
            }
            Text(
                text = "${currentPosition.formatTime()} / ${duration.formatTime()}",
                color = Color.White,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f)
            )
            Box {
                TextButton(onClick = { showSpeedMenu = true }) {
                    Text("${playbackSpeed}x", color = Color.White, fontSize = 12.sp)
                }
                DropdownMenu(expanded = showSpeedMenu, onDismissRequest = { showSpeedMenu = false }) {
                    listOf(0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f).forEach { speed ->
                        DropdownMenuItem(
                            text = { Text("${speed}x") },
                            onClick = { onSpeedChange(speed); showSpeedMenu = false }
                        )
                    }
                }
            }
            // Якість відео — показуємо тільки якщо є доступні рівні
            if (availableQualities.isNotEmpty()) {
                Box {
                    TextButton(onClick = { showQualityMenu = true }) {
                        val label = when (currentQuality) {
                            "hd2160" -> "4K"
                            "hd1440" -> "1440p"
                            "hd1080" -> "1080p"
                            "hd720"  -> "720p"
                            "large"  -> "480p"
                            "medium" -> "360p"
                            "small"  -> "240p"
                            "tiny"   -> "144p"
                            else     -> "Авто"
                        }
                        Text(label, color = Color.White, fontSize = 12.sp)
                    }
                    DropdownMenu(expanded = showQualityMenu, onDismissRequest = { showQualityMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Авто") },
                            onClick = { onQualityChange("auto"); showQualityMenu = false }
                        )
                        availableQualities.forEach { q ->
                            val label = when (q) {
                                "hd2160" -> "4K (2160p)"
                                "hd1440" -> "1440p"
                                "hd1080" -> "1080p HD"
                                "hd720"  -> "720p HD"
                                "large"  -> "480p"
                                "medium" -> "360p"
                                "small"  -> "240p"
                                "tiny"   -> "144p"
                                else     -> q
                            }
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = { onQualityChange(q); showQualityMenu = false }
                            )
                        }
                    }
                }
            }
            IconButton(onClick = onFullscreen) {
                Icon(Icons.Default.Fullscreen, "Повний екран", tint = Color.White)
            }
        }
    }
}

@Composable
fun SponsorAwareSeekBar(
    currentPosition: Long,
    duration: Long,
    sponsorSegments: List<SponsorSegment>,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    if (duration <= 0L) return

    var isDragging by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableStateOf(0L) }
    val displayPositionMs = if (isDragging) dragPositionMs else currentPosition

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(duration) {
                // Tap → одразу seek
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width).coerceIn(0f, 1f)
                    onSeek((fraction * duration).toLong())
                }
            }
            .pointerInput(duration) {
                // Drag → перетягування
                detectDragGestures(
                    onDragStart = { offset: Offset ->
                        isDragging = true
                        dragPositionMs = ((offset.x / size.width).coerceIn(0f, 1f) * duration).toLong()
                    },
                    onDrag = { change: androidx.compose.ui.input.pointer.PointerInputChange, _: Offset ->
                        change.consume()
                        val fraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        dragPositionMs = (fraction * duration).toLong()
                    },
                    onDragEnd = {
                        onSeek(dragPositionMs)
                        isDragging = false
                    },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        // Track background
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isDragging) 6.dp else 4.dp)
                .align(Alignment.Center)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.White.copy(alpha = 0.25f))
        )
        // Progress fill
        val progressFraction = (displayPositionMs.toFloat() / duration).coerceIn(0f, 1f)
        Box(
            modifier = Modifier
                .fillMaxWidth(progressFraction)
                .height(if (isDragging) 6.dp else 4.dp)
                .align(Alignment.CenterStart)
                .clip(RoundedCornerShape(3.dp))
                .background(Color.Red)
        )
        // SponsorBlock markers
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isDragging) 6.dp else 4.dp)
                .align(Alignment.Center)
        ) {
            sponsorSegments.forEach { segment ->
                val startX = (segment.startMs.toFloat() / duration) * size.width
                val endX = (segment.endMs.toFloat() / duration) * size.width
                drawRect(
                    color = Color(segment.category.color),
                    topLeft = Offset(startX, 0f),
                    size = Size(endX - startX, size.height)
                )
            }
        }
        // Thumb circle via fillMaxWidth spacer trick
        val thumbFraction2 = (displayPositionMs.toFloat() / duration).coerceIn(0f, 1f)
        val thumbSize = if (isDragging) 20.dp else 12.dp
        Row(modifier = Modifier.fillMaxWidth().align(Alignment.Center)) {
            if (thumbFraction2 > 0f) Spacer(Modifier.weight(thumbFraction2))
            Box(Modifier.size(thumbSize).clip(CircleShape).background(Color.White))
            if (thumbFraction2 < 1f) Spacer(Modifier.weight(1f - thumbFraction2))
        }
    }
}

// ─── Room Info Bar ────────────────────────────────────────────────────────────

// ─── Bottom Tabs (Чат + Плейлист) ────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BottomTabs(
    viewModel: RoomViewModel,
    uiState: RoomUiState,
    modifier: Modifier = Modifier
) {
    // 0 = Чат, 1 = Плейлист
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()
    val tabs = listOf("Чат", "Плейлист")

    Column(modifier = modifier.background(Color(0xFF121212))) {
        // Таб-рядок + кнопка пошуку
        Row(
            modifier = Modifier.fillMaxWidth().background(Color(0xFF1A1A1A)),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TabRow(
                selectedTabIndex = pagerState.currentPage,
                modifier = Modifier.weight(1f),
                containerColor = Color(0xFF1A1A1A),
                contentColor = Color.White,
                indicator = { tabPositions ->
                    if (pagerState.currentPage < tabPositions.size) {
                        Box(
                            Modifier
                                .tabIndicatorOffset(tabPositions[pagerState.currentPage])
                                .height(2.dp)
                                .background(Color.Red)
                        )
                    }
                }
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(index)
                            }
                        },
                        text = { Text(title, fontSize = 13.sp) }
                    )
                }
            }
            // Пошук відео
            if (uiState.showSearch) {
                IconButton(onClick = { viewModel.setShowSearch(false) }) {
                    Icon(Icons.Default.Close, "Закрити", tint = Color.White)
                }
            } else {
                IconButton(onClick = { viewModel.setShowSearch(true) }) {
                    Icon(Icons.Default.Search, "Пошук", tint = Color.White)
                }
            }
        }

        // Пошук відео розкривається над вмістом
        if (uiState.showSearch) {
            SearchPanel(
                searchResults = uiState.searchResults,
                isSearching = uiState.isSearching,
                onSearch = viewModel::search,
                onVideoSelected = { video ->
                    viewModel.loadVideo(video.id)
                    viewModel.setShowSearch(false)
                },
                onDismiss = { viewModel.setShowSearch(false) },
                modifier = Modifier.weight(1f)
            )
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f)
            ) { page ->
                when (page) {
                    0 -> ChatPanel(
                        messages = uiState.chatMessages,
                        onSendMessage = viewModel::sendChatMessage
                    )
                    1 -> PlaylistPanel(
                        playlist = uiState.playlist,
                        currentVideoId = uiState.currentVideo?.id,
                        onVideoSelected = { viewModel.loadVideo(it.id) }
                    )
                }
            }
        }
    }
}

@Composable
fun RoomInfoBar(
    roomId: String?,
    peerCount: Int,
    connectionState: WebRtcManager.ConnectionState,
    onShowSearch: () -> Unit,
    onShowChat: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF1A1A1A))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (roomId != null) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Кімната", color = Color.Gray, fontSize = 10.sp)
                Text(text = roomId, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 2.sp)
            }
        } else {
            Text("Не підключено", color = Color.Gray, modifier = Modifier.weight(1f))
        }
        IconButton(onClick = onShowSearch) { Icon(Icons.Default.Search, "Пошук", tint = Color.White) }
        IconButton(onClick = onShowChat) { Icon(Icons.Default.Chat, "Чат", tint = Color.White) }
    }
}

// ─── Top Bar ──────────────────────────────────────────────────────────────────

@Composable
fun RoomTopBar(
    roomId: String?,
    peers: Set<String>,
    localPeerId: String,
    connectionState: WebRtcManager.ConnectionState,
    onNavigateBack: () -> Unit,
    onShare: () -> Unit = {}
) {
    var showPeers by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0F0F0F))
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Кнопка назад
        IconButton(onClick = onNavigateBack) {
            Icon(Icons.Default.ArrowBack, "Назад", tint = Color.White)
        }

        // Код кімнати
        Column(modifier = Modifier.weight(1f)) {
            Text("Кімната", color = Color.Gray, fontSize = 10.sp)
            Text(
                text = roomId ?: "—",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                letterSpacing = 2.sp
            )
        }

        // Кнопка поділитися
        IconButton(onClick = onShare) {
            Icon(Icons.Default.Share, "Поділитися", tint = Color.White, modifier = Modifier.size(20.dp))
        }

        // Індикатор з'єднання + список користувачів
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF1E1E1E))
                    .clickable { showPeers = !showPeers }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(modifier = Modifier.size(8.dp).background(
                    color = when (connectionState) {
                        WebRtcManager.ConnectionState.CONNECTED    -> Color(0xFF4CAF50)
                        WebRtcManager.ConnectionState.CONNECTING   -> Color(0xFFFFC107)
                        else                                       -> Color(0xFF9E9E9E)
                    },
                    shape = CircleShape
                ))
                Icon(Icons.Default.People, null, tint = Color.White, modifier = Modifier.size(16.dp))
                // +1 враховуємо себе
                Text("${peers.size + 1}", color = Color.White, fontSize = 13.sp)
            }

            // Dropdown зі списком підключених
            DropdownMenu(
                expanded = showPeers,
                onDismissRequest = { showPeers = false }
            ) {
                // Сам користувач
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Person, null, tint = Color(0xFF4CAF50), modifier = Modifier.size(16.dp))
                            Text("$localPeerId (ви)", fontSize = 13.sp)
                        }
                    },
                    onClick = {}
                )
                if (peers.isEmpty()) {
                    DropdownMenuItem(
                        text = { Text("Ніхто ще не підключився", color = Color.Gray, fontSize = 12.sp) },
                        onClick = {}
                    )
                } else {
                    peers.forEach { peerId ->
                        DropdownMenuItem(
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(Icons.Default.Person, null, tint = Color.White, modifier = Modifier.size(16.dp))
                                    Text(peerId, fontSize = 13.sp)
                                }
                            },
                            onClick = {}
                        )
                    }
                }
            }
        }
    }
}

// ─── Search ───────────────────────────────────────────────────────────────────

@Composable
fun SearchPanel(
    searchResults: List<VideoInfo>,
    isSearching: Boolean,
    onSearch: (String) -> Unit,
    onVideoSelected: (VideoInfo) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    // Автофокус при відкритті
    LaunchedEffect(Unit) {
        delay(100)
        focusRequester.requestFocus()
    }

    // Витягуємо videoId з YouTube URL
    fun extractVideoId(input: String): String? {
        val patterns = listOf(
            Regex("""(?:v=|youtu\.be/|embed/|shorts/)([a-zA-Z0-9_-]{11})"""),
        )
        patterns.forEach { p -> p.find(input)?.groupValues?.get(1)?.let { return it } }
        return null
    }

    fun doSearch() {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return
        // Якщо введено YouTube URL — одразу завантажуємо відео
        val videoId = extractVideoId(trimmed)
        if (videoId != null) {
            onVideoSelected(VideoInfo(
                id = videoId, title = videoId, channelName = "",
                thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg", durationMs = 0L
            ))
        } else {
            onSearch(trimmed)
        }
    }

    Column(modifier = modifier.fillMaxSize().background(Color(0xFF121212)).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Назва або YouTube URL...", color = Color.Gray) },
                modifier = Modifier.weight(1f).focusRequester(focusRequester),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Red, unfocusedBorderColor = Color.Gray,
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                    cursorColor = Color.Red
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                singleLine = true,
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Clear, "Очистити", tint = Color.Gray)
                        }
                    }
                }
            )
            Spacer(Modifier.width(8.dp))
            // Кнопка пошуку
            IconButton(
                onClick = { doSearch() },
                modifier = Modifier
                    .background(if (query.isNotBlank()) Color.Red else Color.Gray.copy(0.3f), RoundedCornerShape(8.dp))
                    .size(48.dp)
            ) {
                Icon(Icons.Default.Search, "Пошук", tint = Color.White)
            }
            Spacer(Modifier.width(4.dp))
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Закрити", tint = Color.White) }
        }

        Spacer(Modifier.height(12.dp))

        when {
            isSearching -> {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.Red)
                        Spacer(Modifier.height(8.dp))
                        Text("Шукаємо...", color = Color.Gray, fontSize = 13.sp)
                    }
                }
            }
            searchResults.isEmpty() && query.isNotEmpty() -> {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Нічого не знайдено. Спробуйте вставити YouTube URL напряму.",
                        color = Color.Gray,
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
            searchResults.isEmpty() -> {
                // Підказки
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Порада:", color = Color.Gray, fontSize = 12.sp)
                    HintChip("Введіть назву відео")
                    HintChip("Або вставте YouTube URL:")
                    Text(
                        "youtube.com/watch?v=...\nyoutu.be/...",
                        color = Color(0xFF666666),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }
            }
            else -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(searchResults) { video ->
                        VideoListItem(video = video, onClick = { onVideoSelected(video) })
                    }
                }
            }
        }
    }
}

@Composable
fun HintChip(text: String) {
    Surface(
        color = Color.White.copy(alpha = 0.07f),
        shape = RoundedCornerShape(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text, color = Color.Gray, fontSize = 13.sp, modifier = Modifier.padding(10.dp))
    }
}

@Composable
fun VideoListItem(video: VideoInfo, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AsyncImage(
            model = video.thumbnailUrl,
            contentDescription = video.title,
            modifier = Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(4.dp)),
            contentScale = ContentScale.Crop
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = video.title, color = Color.White, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(text = video.channelName, color = Color.Gray, fontSize = 12.sp)
            Text(text = video.durationMs.formatTime(), color = Color.Gray, fontSize = 12.sp)
        }
    }
}

// ─── Chat ─────────────────────────────────────────────────────────────────────

@Composable
fun ChatPanel(
    messages: List<com.synctube.domain.model.ChatMessage>,
    onSendMessage: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    Column(modifier = Modifier
        .fillMaxSize()
        .background(Color(0xFF121212))
        .imePadding()   // підіймає чат над клавіатурою
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(messages) { msg ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(msg.senderName, color = Color.Red, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(msg.text, color = Color.White, fontSize = 14.sp)
                }
            }
        }
        Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Написати...", color = Color.Gray) },
                modifier = Modifier.weight(1f),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Red, unfocusedBorderColor = Color.Gray,
                    focusedTextColor = Color.White, unfocusedTextColor = Color.White
                ),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (input.isNotBlank()) { onSendMessage(input); input = "" }
                })
            )
            IconButton(onClick = { if (input.isNotBlank()) { onSendMessage(input); input = "" } }) {
                Icon(Icons.Default.Send, "Надіслати", tint = Color.Red)
            }
        }
    }
}

// ─── Playlist ─────────────────────────────────────────────────────────────────

@Composable
fun PlaylistPanel(
    playlist: List<VideoInfo>,
    currentVideoId: String?,
    onVideoSelected: (VideoInfo) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(Color(0xFF121212)),
        contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items(playlist) { video ->
            VideoListItem(video = video, onClick = { if (video.id != currentVideoId) onVideoSelected(video) })
        }
    }
}

// ─── Fullscreen ───────────────────────────────────────────────────────────────

@Composable
fun FullscreenPlayer(viewModel: RoomViewModel, onExitFullscreen: () -> Unit) {
    val webState by viewModel.webPlayerState.collectAsState()
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (webState.videoId.isNotEmpty()) {
            YouTubeWebPlayer(
                videoId = webState.videoId,
                isPlaying = webState.isPlaying,
                seekToMs = webState.seekToMs,
                seekVersion = webState.seekVersion,
                onPlayerReady = viewModel::onWebPlayerReady,
                onPositionChanged = viewModel::onWebPlayerPositionChanged,
                onPlayingChanged = viewModel::onWebPlayerStateChanged,
                onDurationChanged = viewModel::onWebPlayerDurationChanged,
                onQualitiesAvailable = viewModel::onWebPlayerQualitiesAvailable,
                onQualityChanged = viewModel::onWebPlayerQualityChanged,
                onVideoTapped = {},
                onTitleChanged = viewModel::onWebPlayerTitleChanged,
                currentQuality = webState.currentQuality,
                playbackSpeed = webState.playbackSpeed,
                modifier = Modifier.fillMaxSize()
            )
        }
        PlayerControls(
            isPlaying = webState.isPlaying,
            currentPosition = webState.positionMs,
            duration = webState.durationMs,
            playbackSpeed = webState.playbackSpeed,
            sponsorSegments = emptyList(),
            availableQualities = webState.availableQualities,
            currentQuality = webState.currentQuality,
            onPlayPause = { viewModel.webPlayPause() },
            onSeek = { viewModel.webSeekTo(it) },
            onSpeedChange = { viewModel.webSetSpeed(it) },
            onQualityChange = { viewModel.webSetQuality(it) },
            onFullscreen = onExitFullscreen,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

// ─── SponsorBlock toast ───────────────────────────────────────────────────────

@Composable
fun SponsorSkipToast(categoryLabel: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = Color(0xCC000000), modifier = Modifier.padding(4.dp)) {
        Text(
            text = "⏭ $categoryLabel пропущено",
            color = Color.White,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            fontSize = 13.sp
        )
    }
}

// ─── Formatter ────────────────────────────────────────────────────────────────

fun Long.formatTime(): String {
    val totalSeconds = this / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}
