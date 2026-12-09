package com.blackwave.music

import android.Manifest
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import java.util.Locale

private val Black = Color(0xFF050407)
private val Surface = Color(0xFF15121B)
private val Purple = Color(0xFFB45CFF)
private val Muted = Color(0xFF9A93A5)

data class LocalSong(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val duration: Long,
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { BlackWaveApp(this, mediaController) }
    }
}

@Composable
private fun BlackWaveApp(context: Context, player: Player?) {
    var songs by remember { mutableStateOf(emptyList<LocalSong>()) }
    var permissionGranted by remember { mutableStateOf(hasAudioPermission(context)) }
    var selectedIndex by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionGranted = granted
        if (granted) songs = loadSongs(context)
    }

    LaunchedEffect(permissionGranted) {
        if (permissionGranted) songs = loadSongs(context)
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = Black,
            surface = Surface,
            primary = Purple,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        Column(
            Modifier.fillMaxSize().background(Black).padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(24.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Purple),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.GraphicEq, null, tint = Black, modifier = Modifier.size(27.dp)) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("BLACKWAVE", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                    Text("MUSIC PLAYER", color = Purple, fontSize = 10.sp, letterSpacing = 2.sp)
                }
                Spacer(Modifier.weight(1f))
                Icon(Icons.Default.Headphones, null, tint = Muted)
            }
            Spacer(Modifier.height(28.dp))
            Text("SUA BIBLIOTECA", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text("${songs.size} músicas encontradas", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))

            if (!permissionGranted) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.LibraryMusic, null, tint = Purple, modifier = Modifier.size(56.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Acesse suas músicas", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("Permita que o BlackWave leia os áudios do aparelho.", color = Muted)
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO) },
                            colors = ButtonDefaults.buttonColors(containerColor = Purple)
                        ) { Text("Permitir acesso", color = Black) }
                    }
                }
            } else if (songs.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.MusicOff, null, tint = Muted, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Nenhuma música encontrada", color = Color.White)
                        Text("Adicione arquivos de áudio ao dispositivo.", color = Muted, fontSize = 12.sp)
                    }
                }
            } else {
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp)) {
                    itemsIndexed(songs, key = { _, song -> song.id }) { index, song ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedIndex = index
                                    player?.setMediaItems(songs.map { song ->
                                        MediaItem.Builder().setUri(song.uri).setMediaMetadata(
                                            MediaMetadata.Builder().setTitle(song.title).setArtist(song.artist).setAlbumTitle(song.album).build()
                                        ).build()
                                    }, index, 0L)
                                    player?.prepare()
                                    player?.play()
                                }.padding(vertical = 11.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Surface), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.MusicNote, null, tint = Purple)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(song.title, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                                Text(song.artist.ifBlank { "Artista desconhecido" }, color = Muted, fontSize = 12.sp, maxLines = 1)
                            }
                            Text(formatTime(song.duration), color = Muted, fontSize = 11.sp)
                        }
                    }
                }
            }

            PlayerPanel(player)
            Spacer(Modifier.height(18.dp))
        }
    }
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
                title = mediaItem?.mediaMetadata?.title?.toString() ?: player?.currentMediaItem?.mediaId ?: "Tocando agora"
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
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    LaunchedEffect(player, playing) {
        while (playing) {
            position = player?.currentPosition?.coerceAtLeast(0L) ?: 0L
            duration = player?.duration?.coerceAtLeast(0L) ?: 0L
            kotlinx.coroutines.delay(500)
        }
    }

    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Surface).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2B1738)), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Album, null, tint = Purple, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(artist, color = Muted, fontSize = 12.sp, maxLines = 1)
            }
            Icon(Icons.Default.GraphicEq, null, tint = Purple)
        }
        Slider(
            value = if (duration > 0) position.toFloat().coerceIn(0f, duration.toFloat()) else 0f,
            onValueChange = { position = it.toLong() },
            onValueChangeFinished = { if (duration > 0) player?.seekTo(position) },
            valueRange = 0f..(duration.coerceAtLeast(1L).toFloat()),
            colors = SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple, inactiveTrackColor = Color(0xFF44394D))
        )
        Row {
            Text(formatTime(position), color = Muted, fontSize = 10.sp)
            Spacer(Modifier.weight(1f))
            Text(formatTime(duration), color = Muted, fontSize = 10.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                shuffleEnabled = !(player?.shuffleModeEnabled ?: shuffleEnabled)
                player?.shuffleModeEnabled = shuffleEnabled
            }) { Icon(Icons.Default.Shuffle, null, tint = if (shuffleEnabled) Purple else Muted) }
            IconButton(onClick = {
                repeatMode = when (player?.repeatMode ?: repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    else -> Player.REPEAT_MODE_OFF
                }
                player?.repeatMode = repeatMode
            }) {
                Icon(if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    null, tint = if (repeatMode == Player.REPEAT_MODE_OFF) Muted else Purple)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { player?.seekToPreviousMediaItem() }) { Icon(Icons.Default.SkipPrevious, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
            Spacer(Modifier.width(14.dp))
            IconButton(
                onClick = { if (player?.isPlaying == true) player.pause() else player?.play() },
                modifier = Modifier.size(58.dp).clip(CircleShape).background(Purple)
            ) { Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Black, modifier = Modifier.size(36.dp)) }
            Spacer(Modifier.width(14.dp))
            IconButton(onClick = { player?.seekToNextMediaItem() }) { Icon(Icons.Default.SkipNext, null, tint = Color.White, modifier = Modifier.size(32.dp)) }
        }
    }
}

private fun hasAudioPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED

private fun loadSongs(context: Context): List<LocalSong> {
    val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
    val projection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.TITLE,
        MediaStore.Audio.Media.ARTIST,
        MediaStore.Audio.Media.ALBUM,
        MediaStore.Audio.Media.DURATION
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
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            result += LocalSong(
                id,
                cursor.getString(titleCol) ?: "Faixa sem título",
                cursor.getString(artistCol) ?: "",
                cursor.getString(albumCol) ?: "",
                cursor.getLong(durationCol),
                ContentUris.withAppendedId(collection, id)
            )
        }
    }
    return result
}

private fun formatTime(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    return String.format(Locale.getDefault(), "%d:%02d", total / 60, total % 60)
}
