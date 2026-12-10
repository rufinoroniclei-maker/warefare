package com.blackwave.music

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.util.Locale

private val Black = Color(0xFF050407)
private val Panel = Color(0xCC15121B)
private val Purple = Color(0xFFE8E8EC)
private val Muted = Color(0xFF9A93A5)

private object AlbumArtworkCache {
    private val cache = LruCache<String, Bitmap>(24)

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

data class LocalSong(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
    val albumId: Long,
    val uri: Uri
)

class MainActivity : ComponentActivity() {
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController by mutableStateOf<MediaController?>(null)

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        controllerFuture?.addListener({
            runCatching { mediaController = controllerFuture?.get() }
        }, ContextCompat.getMainExecutor(this))
    }

    override fun onStop() {
        mediaController = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    @Deprecated("Use the system back dispatcher; this keeps playback and the app available in the background.")
    override fun onBackPressed() {
        // Back now minimizes the app instead of closing/removing its task.
        // Playback can continue in the foreground media service.
        moveTaskToBack(true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BlackWaveApp(this, mediaController) }
    }
}

@Composable
private fun BlackWaveApp(context: Context, player: Player?) {
    var songs by remember { mutableStateOf(emptyList<LocalSong>()) }
    var permissionGranted by remember { mutableStateOf(hasAudioPermission(context)) }
    var playlists by remember { mutableStateOf(PlaylistStore.load(context)) }
    var page by remember { mutableStateOf(AppUiState.load(context, "page", "Músicas")) }
    var openedPlaylistId by remember { mutableStateOf(AppUiState.load(context, "openedPlaylistId", "").ifBlank { null }) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var songToAdd by remember { mutableStateOf<LocalSong?>(null) }
    var libraryMode by remember { mutableStateOf(AppUiState.load(context, "libraryMode", "Músicas")) }
    var selectedArtist by remember { mutableStateOf(AppUiState.load(context, "selectedArtist", "").ifBlank { null }) }
    var selectedAlbumKey by remember { mutableStateOf(AppUiState.load(context, "selectedAlbumKey", "").ifBlank { null }) }

    LaunchedEffect(page, openedPlaylistId, libraryMode, selectedArtist, selectedAlbumKey) {
        AppUiState.save(context, "page", page)
        AppUiState.save(context, "openedPlaylistId", openedPlaylistId)
        AppUiState.save(context, "libraryMode", libraryMode)
        AppUiState.save(context, "selectedArtist", selectedArtist)
        AppUiState.save(context, "selectedAlbumKey", selectedAlbumKey)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (granted) songs = loadSongs(context)
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) songs = loadSongs(context)
    }

    fun refreshPlaylists() { playlists = PlaylistStore.load(context) }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Black, surface = Panel, primary = Purple,
            onBackground = Color.White, onSurface = Color.White
        )
    ) {
        Column(Modifier.fillMaxSize().background(Black).padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(22.dp))
            Header()
            Spacer(Modifier.height(20.dp))
            if (openedPlaylistId != null) {
                val playlist = playlists.firstOrNull { it.id == openedPlaylistId }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { openedPlaylistId = null }) {
                        Icon(Icons.Default.ArrowBack, "Voltar", tint = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(playlist?.name ?: "Playlist", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                        Text("${playlist?.songIds?.size ?: 0} faixas", color = Muted, fontSize = 12.sp)
                    }
                    IconButton(onClick = {
                        playlist?.let { p ->
                            val selected = songs.filter { p.songIds.contains(it.id) }
                            playSongs(player, selected, 0)
                        }
                    }) { Icon(Icons.Default.PlayCircle, "Reproduzir playlist", tint = Purple, modifier = Modifier.size(30.dp)) }
                }
                val selectedSongs = songs.filter { playlist?.songIds?.contains(it.id) == true }
                if (selectedSongs.isEmpty()) {
                    EmptyMessage("Playlist vazia", "Adicione músicas pela biblioteca.")
                } else {
                    LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(selectedSongs, key = { it.id }) { song ->
                            SongRow(song, onPlay = { playSongs(player, selectedSongs, selectedSongs.indexOf(song)) },
                                onAdd = { }, onRemove = {
                                    playlist?.let { PlaylistStore.removeSong(context, it.id, song.id); refreshPlaylists() }
                                }, showRemove = true)
                        }
                    }
                }
            } else {
                NavigationTabs(page) { page = it }
                Spacer(Modifier.height(14.dp))
                when (page) {
                    "Músicas" -> {
                        val artistGroups = songs.groupBy { artistLabel(it.artist) }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
                        val albumGroups = songs.groupBy { albumKey(it) }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
                        val visibleSongs = when (libraryMode) {
                            "Artistas" -> selectedArtist?.let { artist -> songs.filter { artistLabel(it.artist) == artist } }.orEmpty()
                            "Álbuns" -> selectedAlbumKey?.let { key -> songs.filter { albumKey(it) == key } }.orEmpty()
                            else -> songs
                        }
                        val groupSelected = (libraryMode == "Artistas" && selectedArtist != null) ||
                            (libraryMode == "Álbuns" && selectedAlbumKey != null)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("SUA BIBLIOTECA", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text(songs.size.toString() + " músicas • " + artistGroups.size + " artistas • " + albumGroups.size + " álbuns", color = Muted, fontSize = 12.sp)
                            }
                            if (groupSelected) {
                                TextButton(onClick = { selectedArtist = null; selectedAlbumKey = null }) {
                                    Icon(Icons.Default.ArrowBack, null, tint = Purple)
                                    Text("Voltar", color = Purple)
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("Músicas", "Artistas", "Álbuns").forEach { mode ->
                                FilterChip(
                                    modifier = Modifier.weight(1f),
                                    selected = libraryMode == mode,
                                    onClick = {
                                        libraryMode = mode
                                        selectedArtist = null
                                        selectedAlbumKey = null
                                    },
                                    label = { Text(mode, fontSize = 11.sp) },
                                    leadingIcon = {
                                        Icon(when (mode) {
                                            "Artistas" -> Icons.Default.Person
                                            "Álbuns" -> Icons.Default.Album
                                            else -> Icons.Default.MusicNote
                                        }, null, modifier = Modifier.size(16.dp))
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF29292E),
                                        selectedLabelColor = Color.White,
                                        selectedLeadingIconColor = Purple
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        if (!permissionGranted) {
                            EmptyMessage("Acesse suas músicas", "Permita que o BlackWave leia os áudios do aparelho.") {
                                permissionLauncher.launch(audioPermission())
                            }
                            Spacer(Modifier.weight(1f))
                        } else if (songs.isEmpty()) {
                            EmptyMessage("Nenhuma música encontrada", "Adicione arquivos de áudio ao dispositivo.")
                            Spacer(Modifier.weight(1f))
                        } else if (libraryMode == "Artistas" && selectedArtist == null) {
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                                items(artistGroups.keys.toList(), key = { it }) { artist ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp))
                                            .background(Panel).clickable { selectedArtist = artist }.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(Modifier.size(44.dp).clip(CircleShape).background(Color(0xFF29292E)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Person, null, tint = Purple)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(artist, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text((artistGroups[artist]?.size ?: 0).toString() + " faixas", color = Muted, fontSize = 11.sp)
                                        }
                                        Icon(Icons.Default.ChevronRight, null, tint = Muted)
                                    }
                                }
                            }
                        } else if (libraryMode == "Álbuns" && selectedAlbumKey == null) {
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                                items(albumGroups.keys.toList(), key = { it }) { key ->
                                    val albumSongs = albumGroups[key].orEmpty()
                                    val first = albumSongs.firstOrNull()
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp))
                                            .background(Panel).clickable { selectedAlbumKey = key }.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF29292E)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.Album, null, tint = Purple)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(first?.let { albumLabel(it.album) } ?: "Álbum desconhecido", color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text((first?.let { artistLabel(it.artist) } ?: "Artista desconhecido") + " • " + albumSongs.size + " faixas", color = Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Icon(Icons.Default.ChevronRight, null, tint = Muted)
                                    }
                                }
                            }
                        } else {
                            if (groupSelected) {
                                val groupTitle = selectedArtist ?: visibleSongs.firstOrNull()?.let { albumLabel(it.album) }.orEmpty()
                                Text(groupTitle, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                                    modifier = Modifier.padding(bottom = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(visibleSongs.size.toString() + " faixas", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(bottom = 4.dp))
                            }
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                                itemsIndexed(visibleSongs, key = { _, song -> song.id }) { index, song ->
                                    SongRow(song, onPlay = { playSongs(player, visibleSongs, index) }, onAdd = { songToAdd = song })
                                }
                            }
                        }
                    }
                    "Playlists" -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("SUAS PLAYLISTS", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text("Organize suas faixas do seu jeito", color = Muted, fontSize = 12.sp)
                            }
                            Button(onClick = { showCreatePlaylist = true }, colors = ButtonDefaults.buttonColors(containerColor = Purple), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
                                Icon(Icons.Default.Add, null, tint = Black)
                                Spacer(Modifier.width(4.dp))
                                Text("Criar", color = Black)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        if (playlists.isEmpty()) {
                            EmptyMessage("Nenhuma playlist ainda", "Crie uma playlist e adicione músicas da biblioteca.")
                            Spacer(Modifier.weight(1f))
                        } else {
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                                items(playlists, key = { it.id }) { playlist ->
                                    Row(
                                        Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp))
                                            .background(Panel).clickable { openedPlaylistId = playlist.id }.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF29292E)), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Default.QueueMusic, null, tint = Purple)
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(playlist.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                            Text("${playlist.songIds.size} faixas", color = Muted, fontSize = 11.sp)
                                        }
                                        IconButton(onClick = { PlaylistStore.delete(context, playlist.id); refreshPlaylists() }) {
                                            Icon(Icons.Default.DeleteOutline, "Excluir playlist", tint = Muted)
                                        }
                                        Icon(Icons.Default.ChevronRight, null, tint = Muted)
                                    }
                                }
                            }
                        }
                    }
                    "Equalizador" -> {
                        EqualizerPage(Modifier.weight(1f))
                    }
                    else -> {
                        StemStudioPage(context, songs, player, Modifier.weight(1f))
                    }
                }
            }
            PlayerPanel(player)
            Spacer(Modifier.height(14.dp))
        }

        if (showCreatePlaylist) {
            AlertDialog(
                onDismissRequest = { showCreatePlaylist = false },
                title = { Text("Nova playlist") },
                text = {
                    OutlinedTextField(value = newPlaylistName, onValueChange = { newPlaylistName = it },
                        label = { Text("Nome da playlist") }, singleLine = true)
                },
                confirmButton = {
                    TextButton(onClick = {
                        PlaylistStore.create(context, newPlaylistName)
                        newPlaylistName = ""
                        showCreatePlaylist = false
                        refreshPlaylists()
                    }) { Text("Criar", color = Purple) }
                },
                dismissButton = { TextButton(onClick = { showCreatePlaylist = false }) { Text("Cancelar") } },
                containerColor = Panel, titleContentColor = Color.White, textContentColor = Muted
            )
        }

        songToAdd?.let { song ->
            AlertDialog(
                onDismissRequest = { songToAdd = null },
                title = { Text("Adicionar à playlist") },
                text = {
                    if (playlists.isEmpty()) {
                        Text("Você ainda não criou playlists.", color = Muted)
                    } else {
                        Column {
                            playlists.forEach { playlist ->
                                TextButton(onClick = {
                                    PlaylistStore.addSong(context, playlist.id, song.id)
                                    refreshPlaylists()
                                    songToAdd = null
                                }) {
                                    Icon(Icons.Default.QueueMusic, null, tint = Purple)
                                    Spacer(Modifier.width(8.dp))
                                    Text(playlist.name, color = Color.White)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { songToAdd = null }) { Text("Fechar", color = Purple) }
                },
                dismissButton = {
                    if (playlists.isEmpty()) TextButton(onClick = { songToAdd = null; showCreatePlaylist = true }) {
                        Text("Criar playlist", color = Purple)
                    }
                },
                containerColor = Panel, titleContentColor = Color.White
            )
        }
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(R.drawable.ic_blackwave_launcher),
            contentDescription = "Ícone BlackWave Music",
            modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text("BLACKWAVE", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Text("MUSIC PLAYER", color = Purple, fontSize = 10.sp, letterSpacing = 2.sp)
        }
        Spacer(Modifier.weight(1f))
        Icon(Icons.Default.Headphones, null, tint = Muted)
    }
}

@Composable
private fun NavigationTabs(selected: String, onSelect: (String) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Músicas", "Playlists", "Equalizador", "Stems").forEach { label ->
            val icon = when (label) {
                "Músicas" -> Icons.Default.LibraryMusic
                "Playlists" -> Icons.Default.QueueMusic
                "Equalizador" -> Icons.Default.Tune
                else -> Icons.Default.AutoFixHigh
            }
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(if (selected == label) Color(0xFF29292E) else Panel)
                    .clickable { onSelect(label) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, null, tint = if (selected == label) Purple else Muted, modifier = Modifier.size(19.dp))
                Spacer(Modifier.height(3.dp))
                Text(label, color = if (selected == label) Color.White else Muted, fontSize = 9.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun AlbumArtwork(context: Context, song: LocalSong, modifier: Modifier = Modifier) {
    var artwork by remember(song.uri) { mutableStateOf(AlbumArtworkCache.get(song.uri.toString())) }

    LaunchedEffect(song.uri) {
        if (artwork == null) {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, song.uri)
                        val bytes = retriever.embeddedPicture
                        val embedded = if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size) else null
                        embedded ?: runCatching {
                            if (song.albumId <= 0L) null else {
                                val artUri = Uri.parse("content://media/external/audio/albumart/${song.albumId}")
                                context.contentResolver.openInputStream(artUri)?.use { BitmapFactory.decodeStream(it) }
                            }
                        }.getOrNull()
                    } finally {
                        retriever.release()
                    }
                }.getOrNull()
            }
            if (decoded != null) {
                AlbumArtworkCache.put(song.uri.toString(), decoded)
                artwork = decoded
            }
        }
    }

    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF29292E)),
        contentAlignment = Alignment.Center
    ) {
        if (artwork != null) {
            Image(
                bitmap = artwork!!.asImageBitmap(),
                contentDescription = "Capa do álbum ${song.album}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(Icons.Default.Album, null, tint = Purple, modifier = Modifier.size(25.dp))
        }
    }
}

@Composable
private fun SongRow(
    song: LocalSong,
    onPlay: () -> Unit,
    onAdd: () -> Unit,
    onRemove: () -> Unit = {},
    showRemove: Boolean = false
) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPlay() }.padding(vertical = 9.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArtwork(context, song, Modifier.size(48.dp))

        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium, fontSize = 13.sp)
            Text(song.artist.ifBlank { "Artista desconhecido" }, color = Muted, fontSize = 11.sp, maxLines = 1)
        }
        Text(formatTime(song.duration), color = Muted, fontSize = 10.sp)
        if (showRemove) {
            IconButton(onClick = onRemove) { Icon(Icons.Default.RemoveCircleOutline, "Remover da playlist", tint = Muted) }
        } else {
            IconButton(onClick = onAdd) { Icon(Icons.Default.PlaylistAdd, "Adicionar à playlist", tint = Purple) }
        }
    }
}

@Composable
private fun EmptyMessage(title: String, message: String, action: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().heightIn(min = 190.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(18.dp)) {
            Icon(Icons.Default.MusicOff, null, tint = Muted, modifier = Modifier.size(42.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
            Text(message, color = Muted, fontSize = 12.sp)
            if (action != null) {
                Spacer(Modifier.height(12.dp))
                Button(onClick = action, colors = ButtonDefaults.buttonColors(containerColor = Purple)) {
                    Text("Permitir acesso", color = Black)
                }
            }
        }
    }
}

// The equalizer screen scrolls independently so every control and its description remain reachable.
@Composable
private fun EqualizerPage(modifier: Modifier = Modifier) {
    var available by remember { mutableStateOf(AudioEffects.isAvailable()) }
    var enabled by remember { mutableStateOf(AudioEffects.enabled()) }
    var bandValues by remember { mutableStateOf((0 until AudioEffects.bandCount()).map { AudioEffects.bandLevel(it) }) }
    var presetNames by remember { mutableStateOf(AudioEffects.presetNames()) }
    var selectedPreset by remember { mutableIntStateOf(-1) }
    var bass by remember { mutableFloatStateOf(AudioEffects.bassStrength() / 1000f) }
    var surround by remember { mutableFloatStateOf(AudioEffects.virtualizerStrength() / 1000f) }
    var compensation by remember { mutableFloatStateOf(AudioEffects.outputCompensationMb() / 100f) }
    val range = AudioEffects.bandLevelRange()
    val minLevel = range.first.toFloat()
    val maxLevel = range.second.toFloat()

    LaunchedEffect(Unit) {
        while (true) {
            available = AudioEffects.isAvailable()
            if (available) {
                enabled = AudioEffects.enabled()
                bandValues = (0 until AudioEffects.bandCount()).map { AudioEffects.bandLevel(it) }
                presetNames = AudioEffects.presetNames()
            }
            delay(700)
        }
    }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).clip(RoundedCornerShape(18.dp)).background(Panel).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("EQUALIZADOR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (available) "Ajuste fino do som • sessão ativa" else "Aguardando sessão de reprodução", color = Muted, fontSize = 11.sp)
            }
            Switch(checked = enabled, onCheckedChange = {
                enabled = it
                AudioEffects.setEnabled(it)
            }, enabled = available, colors = SwitchDefaults.colors(checkedThumbColor = Purple, checkedTrackColor = Color(0xFF68686F)))
        }
        if (!available) {
            Text("Inicie uma música para ativar os controles do equalizador.", color = Muted, fontSize = 12.sp)
        } else {
            if (presetNames.isNotEmpty()) {
                Text("PREDEFINIÇÕES", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Normal", "Rock", "Pop", "Jazz").forEach { preferred ->
                        val index = presetNames.indexOfFirst { it.contains(preferred, ignoreCase = true) }
                        if (index >= 0) {
                            FilterChip(
                                selected = selectedPreset == index,
                                onClick = {
                                    selectedPreset = index
                                    AudioEffects.usePreset(index)
                                    bandValues = (0 until AudioEffects.bandCount()).map { AudioEffects.bandLevel(it) }
                                    enabled = true
                                    AudioEffects.setEnabled(true)
                                },
                                label = { Text(preferred, fontSize = 10.sp) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = Color(0xFF3A3A40),
                                    selectedLabelColor = Color.White
                                )
                            )
                        }
                    }
                }
            }
            Text("BANDAS DE FREQUÊNCIA", color = Muted, fontSize = 10.sp,
                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
            bandValues.forEachIndexed { index, level ->
                val frequency = AudioEffects.bandCenterFrequency(index) / 1000f
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (frequency >= 1f) "${"%.1f".format(Locale.US, frequency)} kHz" else "${(frequency * 1000).toInt()} Hz",
                            color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text("${level / 100} dB", color = Purple, fontSize = 10.sp)
                    }
                    Slider(
                        value = level.toFloat().coerceIn(minLevel, maxLevel),
                        onValueChange = { value ->
                            AudioEffects.setBandLevel(index, value.toInt())
                            bandValues = bandValues.toMutableList().also { it[index] = value.toInt() }
                            selectedPreset = -1
                        },
                        valueRange = minLevel..maxLevel,
                        enabled = enabled,
                        colors = SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple,
                            inactiveTrackColor = Color(0xFF45454B))
                    )
                }
            }
            Divider(color = Color(0xFF38383E), modifier = Modifier.padding(vertical = 5.dp))
            Text("COMPENSAÇÃO DE VOLUME", color = Muted, fontSize = 10.sp)
            Text("Ajuste de ganho de saída independente do equalizador (0 a +3 dB).",
                color = Muted, fontSize = 10.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    modifier = Modifier.weight(1f),
                    value = compensation,
                    onValueChange = {
                        compensation = it
                        AudioEffects.setOutputCompensation((it * 100f).toInt())
                    },
                    valueRange = 0f..3f,
                    enabled = AudioEffects.isVolumeCompensationAvailable(),
                    colors = SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple,
                        inactiveTrackColor = Color(0xFF45454B))
                )
                Text("+${"%.1f".format(Locale.US, compensation)} dB", color = Purple, fontSize = 11.sp)
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("GRAVE", color = Muted, fontSize = 10.sp)
                    Text("Reforça as frequências baixas (subgrave e médio-grave).",
                        color = Muted, fontSize = 10.sp)
                }
                Text("${(bass * 100).toInt()}%", color = Purple, fontSize = 10.sp)
            }
            Slider(
                modifier = Modifier.fillMaxWidth(),
                value = bass,
                onValueChange = { value ->
                    bass = value
                    AudioEffects.setBassStrength((value * 1000).toInt())
                },
                valueRange = 0f..1f,
                enabled = available,
                colors = SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple,
                    inactiveTrackColor = Color(0xFF45454B))
            )
            Text("ÁUDIO ESPACIAL", color = Muted, fontSize = 10.sp)
            Slider(value = surround, onValueChange = { surround = it; AudioEffects.setVirtualizerStrength((it * 1000).toInt()) },
                valueRange = 0f..1f, enabled = enabled,
                colors = SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple))
            Text("A compensação ajuda a recuperar o volume percebido. Se notar distorção, reduza-a. A disponibilidade dos efeitos depende do aparelho.",
                color = Muted, fontSize = 10.sp)
        }
    }
}
@Composable
private fun StemStudioPage(context: Context, songs: List<LocalSong>, player: Player?, modifier: Modifier = Modifier) {
    var selectedSong by remember(songs) { mutableStateOf(songs.firstOrNull()) }
    var menuExpanded by remember { mutableStateOf(false) }
    var processing by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var status by remember { mutableStateOf("O modelo será baixado uma vez e ficará salvo no aparelho.") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var resultTracks by remember { mutableStateOf(emptyList<StemTrack>()) }
    var savedSeparations by remember { mutableStateOf(StemLibrary.load(context)) }
    var computeInfo by remember { mutableStateOf("") }
    var fastMode by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()).clip(RoundedCornerShape(18.dp)).background(Panel).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(15.dp)).background(Color(0xFF29292E)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AutoFixHigh, null, tint = Purple, modifier = Modifier.size(29.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("STEM STUDIO", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("Separação de áudio offline por IA", color = Muted, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text("MÚSICA PARA SEPARAR", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Box {
            OutlinedButton(onClick = { menuExpanded = true }, enabled = songs.isNotEmpty() && !processing,
                modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) {
                Text(selectedSong?.title ?: if (songs.isEmpty()) "Nenhuma música na biblioteca" else "Selecionar música",
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.ArrowDropDown, null, tint = Purple)
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                songs.forEach { song ->
                    DropdownMenuItem(text = { Text(song.title, maxLines = 1) }, onClick = {
                        selectedSong = song; menuExpanded = false; resultTracks = emptyList(); errorMessage = null
                    })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("DESEMPENHO", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = fastMode,
                onClick = { fastMode = true },
                label = { Text("Rápido") },
                leadingIcon = { Icon(Icons.Default.Bolt, null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = !fastMode,
                onClick = { fastMode = false },
                label = { Text("Econômico") },
                leadingIcon = { Icon(Icons.Default.Memory, null, modifier = Modifier.size(16.dp)) }
            )
        }
        Text(
            if (fastMode) "Usa mais segmentos em paralelo quando há memória livre suficiente; pode aquecer mais."
            else "Processa um segmento por vez para reduzir o pico de memória e o aquecimento.",
            color = Muted, fontSize = 10.sp
        )
        Spacer(Modifier.height(8.dp))
        Text("SAÍDAS", color = Muted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        listOf(
            "Vocal" to "Voz principal e backing vocals",
            "Bateria" to "Percussão isolada",
            "Baixo" to "Linha de baixo isolada",
            "Guitarra" to "Guitarra isolada pelo modelo de seis fontes",
            "Piano" to "Piano isolado",
            "Outros instrumentos" to "Demais fontes instrumentais",
            "Instrumental" to "Mixagem sem vocal, reconstruída dos stems"
        ).forEach { (name, description) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.GraphicEq, null, tint = Purple, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(9.dp))
                Column {
                    Text(name, color = Color.White, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                    Text(description, color = Muted, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = {
                val song = selectedSong ?: return@Button
                scope.launch {
                    processing = true; progress = 0f; errorMessage = null; resultTracks = emptyList()
                    try {
                        val result = StemProcessor.separate(context, song.uri, fastMode) { fraction, stage ->
                            mainHandler.post { progress = fraction.coerceIn(0f, 1f); status = stage }
                        }
                        status = "Convertendo faixas para MP3 320 kbps…"
                        val exportedTracks = withContext(Dispatchers.IO) {
                            StemProcessor.exportOutputs(context, result.directory, song)
                        }
                        check(exportedTracks.isNotEmpty()) { "A separação terminou, mas nenhum MP3 foi exportado." }
                        val record = StemSeparation(
                            id = java.util.UUID.randomUUID().toString(),
                            title = song.title,
                            artist = song.artist.ifBlank { "Artista desconhecido" },
                            createdAt = System.currentTimeMillis(),
                            tracks = exportedTracks
                        )
                        StemLibrary.add(context, record)
                        resultTracks = exportedTracks
                        savedSeparations = StemLibrary.load(context)
                        computeInfo = result.computeInfo
                        val firstToPlay = exportedTracks.firstOrNull { it.name.equals("vocals", true) }
                            ?: exportedTracks.firstOrNull { it.name.equals("instrumental", true) }
                            ?: exportedTracks.first()
                        playStemTrack(player, firstToPlay, song.title, song.artist)
                        status = "${exportedTracks.size} faixas MP3 (320 kbps) salvas. Reprodução automática: ${stemLabel(firstToPlay.name)}."
                        progress = 1f
                    } catch (error: Throwable) {
                        errorMessage = error.message ?: "Falha durante a separação."
                    } finally { processing = false }
                }
            },
            enabled = selectedSong != null && !processing,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Purple, disabledContainerColor = Color(0xFF55555B))
        ) {
            Icon(Icons.Default.AutoFixHigh, null, tint = Black); Spacer(Modifier.width(8.dp))
            Text(if (processing) "Processando…" else "Separar música", color = Black, fontWeight = FontWeight.Bold)
        }
        if (processing || progress > 0f) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Purple, trackColor = Color(0xFF45454B))
            Text(status, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 5.dp))
        } else Text(status, color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        errorMessage?.let { Text(it, color = Color(0xFFFF8585), fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp)) }
        if (resultTracks.isNotEmpty()) {
            Spacer(Modifier.height(10.dp)); Divider(color = Color(0xFF3B3B41))
            Text("FAIXAS GERADAS", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 10.dp, bottom = 5.dp))
            resultTracks.forEach { track ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stemLabel(track.name), color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { playStemTrack(player, track, selectedSong?.title ?: "Música", selectedSong?.artist.orEmpty()) },
                        enabled = player != null) { Icon(Icons.Default.PlayArrow, "Reproduzir ${stemLabel(track.name)}", tint = Purple) }
                }
            }
            if (computeInfo.isNotBlank()) Text(computeInfo, color = Muted, fontSize = 9.sp)
        }

        Spacer(Modifier.height(12.dp)); Divider(color = Color(0xFF3B3B41))
        Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("MINHAS SEPARAÇÕES", color = Purple, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("Histórico salvo neste aparelho", color = Muted, fontSize = 10.sp)
            }
            TextButton(onClick = { savedSeparations = StemLibrary.load(context) }) {
                Icon(Icons.Default.Refresh, null, tint = Purple)
                Text("Atualizar", color = Purple)
            }
        }
        if (savedSeparations.isEmpty()) {
            Text("Suas separações aparecerão aqui após o primeiro processamento.", color = Muted, fontSize = 11.sp)
        } else {
            savedSeparations.forEach { separation ->
                Column(Modifier.fillMaxWidth().padding(vertical = 7.dp).clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF201D26)).padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(separation.title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(separation.artist + " • " + java.text.DateFormat.getDateTimeInstance(
                                java.text.DateFormat.SHORT, java.text.DateFormat.SHORT
                            ).format(java.util.Date(separation.createdAt)), color = Muted, fontSize = 9.sp)
                        }
                        IconButton(onClick = {
                            StemLibrary.remove(context, separation.id)
                            savedSeparations = StemLibrary.load(context)
                        }) { Icon(Icons.Default.DeleteOutline, "Remover do histórico", tint = Muted) }
                    }
                    separation.tracks.forEach { track ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.GraphicEq, null, tint = Muted, modifier = Modifier.size(16.dp))
                            Text(stemLabel(track.name), color = Color.White, fontSize = 11.sp,
                                modifier = Modifier.weight(1f).padding(start = 8.dp))
                            IconButton(onClick = {
                                playStemTrack(player, track, separation.title, separation.artist)
                            }, enabled = player != null) {
                                Icon(Icons.Default.PlayArrow, "Reproduzir ${stemLabel(track.name)}", tint = Purple)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val treeUri = android.provider.DocumentsContract.buildTreeDocumentUri(
                        "com.android.externalstorage.documents", "primary:Music/BlackWave Stems"
                    )
                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                        putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, treeUri)
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        Toast.makeText(context, "Não foi possível abrir o seletor de pastas.", Toast.LENGTH_LONG).show()
                    }
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Icon(Icons.Default.FolderOpen, null, tint = Purple)
                Spacer(Modifier.width(5.dp))
                Text("Local das separações", fontSize = 11.sp)
            }
            OutlinedButton(
                onClick = {
                    val path = "Armazenamento interno/Music/BlackWave Stems"
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Caminho das separações", path))
                    Toast.makeText(context, "Caminho copiado: $path", Toast.LENGTH_LONG).show()
                },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
            ) {
                Icon(Icons.Default.ContentCopy, null, tint = Purple)
                Spacer(Modifier.width(5.dp))
                Text("Copiar caminho", fontSize = 11.sp)
            }
        }
        Text("Os MP3 são salvos em Music/BlackWave Stems, dentro de uma pasta por música.", color = Muted, fontSize = 10.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "O primeiro uso baixa o modelo verificado (aprox. 55 MB). Depois, a separação é local e não envia a música para servidores. Recomendado: aparelho ARM64 com 6 GB ou mais de RAM; o processamento pode aquecer o celular e consumir bastante memória.",
            color = Muted, fontSize = 10.sp
        )
    }
}


private fun stemLabel(name: String): String = when (name.lowercase()) {
    "vocals", "vocal" -> "Vocal"
    "drums", "bateria" -> "Bateria"
    "bass", "baixo" -> "Baixo"
    "guitar", "guitarra" -> "Guitarra"
    "piano" -> "Piano"
    "other", "outros" -> "Outros instrumentos"
    "instrumental" -> "Instrumental"
    else -> name.replaceFirstChar { it.uppercase() }
}

private fun playStemTrack(player: Player?, track: StemTrack, title: String, artist: String) {
    val metadata = MediaMetadata.Builder()
        .setTitle("${title} • ${stemLabel(track.name)}")
        .setArtist(artist)
        .build()
    player?.setMediaItem(MediaItem.Builder().setUri(track.uri).setMediaMetadata(metadata).build())
    player?.prepare()
    player?.play()
}

@Composable
private fun PlayerPanel(player: Player?) {
    var title by remember { mutableStateOf("Escolha uma música") }
    var artist by remember { mutableStateOf("BlackWave Music") }
    var playing by remember { mutableStateOf(false) }
    var duration by remember { mutableLongStateOf(0L) }
    var position by remember { mutableLongStateOf(0L) }
    var shuffleEnabled by remember { mutableStateOf(false) }
    var repeatMode by remember { mutableIntStateOf(Player.REPEAT_MODE_OFF) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                title = mediaItem?.mediaMetadata?.title?.toString() ?: "Tocando agora"
                artist = mediaItem?.mediaMetadata?.artist?.toString() ?: " "
                duration = player?.duration?.coerceAtLeast(0L) ?: 0L
                position = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
                playing = player?.isPlaying == true
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(playbackState: Int) {
                duration = player?.duration?.coerceAtLeast(0L) ?: 0L
                position = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                shuffleEnabled = shuffleModeEnabled
            }
            override fun onRepeatModeChanged(repeatModeValue: Int) {
                repeatMode = repeatModeValue
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    LaunchedEffect(player, playing) {
        while (playing) {
            position = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
            duration = player?.duration?.coerceAtLeast(0L) ?: 0L
            delay(500)
        }
    }

    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color(0xAE15121B))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(24.dp))
            .padding(horizontal = 15.dp, vertical = 13.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Album, null, tint = Purple, modifier = Modifier.size(27.dp))
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                Text(artist, color = Muted, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Default.GraphicEq, null, tint = Purple, modifier = Modifier.size(22.dp))
        }
        Slider(
            value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
            onValueChange = { position = it.toLong() },
            onValueChangeFinished = { if (duration > 0) player?.seekTo(position) },
            valueRange = 0f..duration.coerceAtLeast(1L).toFloat(),
            colors = SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple,
                inactiveTrackColor = Color.White.copy(alpha = 0.16f))
        )
        Row {
            Text(formatTime(position), color = Muted, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text(formatTime(duration), color = Muted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(3.dp))
        Box(Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.Center) {
            IconButton(
                onClick = {
                    shuffleEnabled = !(player?.shuffleModeEnabled ?: shuffleEnabled)
                    player?.shuffleModeEnabled = shuffleEnabled
                },
                modifier = Modifier.align(Alignment.CenterStart).size(44.dp)
                    .clip(CircleShape).background(Color.White.copy(alpha = 0.06f))
            ) {
                Icon(Icons.Default.Shuffle, "Aleatório",
                    tint = if (shuffleEnabled) Purple else Muted)
            }
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconButton(onClick = { player?.seekToPreviousMediaItem() }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipPrevious, "Faixa anterior", tint = Color.White,
                        modifier = Modifier.size(31.dp))
                }
                IconButton(
                    onClick = { if (player?.isPlaying == true) player.pause() else player?.play() },
                    modifier = Modifier.size(58.dp).clip(CircleShape)
                        .background(Color(0xFFF0F0F2))
                ) {
                    Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        if (playing) "Pausar" else "Reproduzir", tint = Black,
                        modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = { player?.seekToNextMediaItem() }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipNext, "Próxima faixa", tint = Color.White,
                        modifier = Modifier.size(31.dp))
                }
            }
            IconButton(
                onClick = {
                    repeatMode = when (player?.repeatMode ?: repeatMode) {
                        Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                        Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                        else -> Player.REPEAT_MODE_OFF
                    }
                    player?.repeatMode = repeatMode
                },
                modifier = Modifier.align(Alignment.CenterEnd).size(44.dp)
                    .clip(CircleShape).background(Color.White.copy(alpha = 0.06f))
            ) {
                Icon(if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    "Modo de repetição",
                    tint = if (repeatMode == Player.REPEAT_MODE_OFF) Muted else Purple)
            }
        }
    }
}
private fun playSongs(player: Player?, songs: List<LocalSong>, startIndex: Int) {
    if (songs.isEmpty()) return
    val items = songs.map { song ->
        MediaItem.Builder().setUri(song.uri).setMediaMetadata(
            MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist).setAlbumTitle(song.album).build()
        ).build()
    }
    player?.setMediaItems(items, startIndex.coerceIn(items.indices), 0L)
    player?.prepare()
    player?.play()
}

private fun audioPermission(): String =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

private fun hasAudioPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED

private fun loadSongs(context: Context): List<LocalSong> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.ALBUM_ID
    )
    val result = mutableListOf<LocalSong>()
    context.contentResolver.query(
        collection, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null,
        "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
        val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
        val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
        val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            result += LocalSong(id, cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: "Faixa sem título",
                cursor.getString(artistCol).orEmpty().takeUnless { it.equals("<unknown>", true) } ?: "",
                cursor.getString(albumCol).orEmpty().takeUnless { it.equals("<unknown>", true) } ?: "",
                cursor.getLong(durationCol), cursor.getLong(albumIdCol), ContentUris.withAppendedId(collection, id))
        }
    }
    return result
}

private fun artistLabel(value: String): String =
    value.trim().takeIf { it.isNotEmpty() && !it.equals("<unknown>", true) } ?: "Artista desconhecido"

private fun albumLabel(value: String): String =
    value.trim().takeIf { it.isNotEmpty() && !it.equals("<unknown>", true) } ?: "Álbum desconhecido"

private fun albumKey(song: LocalSong): String =
    artistLabel(song.artist).lowercase(Locale.ROOT) + "::" + albumLabel(song.album).lowercase(Locale.ROOT)

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%d:%02d", total / 60, total % 60)
}
