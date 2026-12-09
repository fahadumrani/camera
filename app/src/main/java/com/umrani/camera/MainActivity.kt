package com.umrani.camera

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.umrani.camera.camera.CameraScreen
import com.umrani.camera.camera.DocumentScreen
import com.umrani.camera.camera.PanoramaScreen
import com.umrani.camera.camera.ProScreen
import com.umrani.camera.ui.AboutScreen
import com.umrani.camera.ui.AlbumDetailScreen
import com.umrani.camera.ui.AlbumsScreen
import com.umrani.camera.ui.GalleryScreen
import com.umrani.camera.ui.HiddenAlbumScreen
import com.umrani.camera.ui.LivePhotoScreen
import com.umrani.camera.ui.MemoriesScreen
import com.umrani.camera.ui.PhotoEditorScreen
import com.umrani.camera.ui.PhotoInfoScreen
import com.umrani.camera.ui.PhotoViewerScreen
import com.umrani.camera.ui.SearchScreen
import com.umrani.camera.ui.SettingsScreen
import com.umrani.camera.ui.TrashScreen
import com.umrani.camera.ui.VideoEditorScreen
import com.umrani.camera.ui.VideoPlayerScreen
import com.umrani.camera.util.VolumeKeyBus

/**
 * Single activity, no splash screen: the first thing the user sees after
 * granting permission is the camera itself.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                CameraAppRoot()
            }
        }
    }

    /** Volume keys act as the shutter while the camera screen is showing. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if ((event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            event.action == KeyEvent.ACTION_DOWN &&
            VolumeKeyBus.onVolumeKey != null
        ) {
            VolumeKeyBus.onVolumeKey?.invoke()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

@Composable
private fun CameraAppRoot() {
    val context = androidx.compose.ui.platform.LocalContext.current

    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var audioGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results[Manifest.permission.CAMERA] == true) cameraGranted = true
        if (results[Manifest.permission.RECORD_AUDIO] == true) audioGranted = true
    }

    if (!cameraGranted) {
        // Graceful denial / first-run state with a re-request button.
        Column(
            Modifier.fillMaxSize().background(Color.Black).padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Camera needs permission to use your camera.",
                color = Color.White, fontSize = 17.sp
            )
            Text(
                "Nothing is uploaded anywhere — this app works fully on your phone.",
                color = Color.Gray, fontSize = 13.sp,
                modifier = Modifier.padding(top = 8.dp, bottom = 20.dp)
            )
            Button(onClick = {
                val perms = mutableListOf(
                    Manifest.permission.CAMERA,
                    Manifest.permission.RECORD_AUDIO
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    perms.add(Manifest.permission.READ_MEDIA_IMAGES)
                    perms.add(Manifest.permission.READ_MEDIA_VIDEO)
                }
                launcher.launch(perms.toTypedArray())
            }) {
                Text("Allow camera")
            }
        }
        return
    }

    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "camera") {
        composable("camera") {
            CameraScreen(
                hasAudioPermission = audioGranted,
                onOpenGallery = { nav.navigate("gallery") },
                onOpenViewer = { id -> nav.navigate("viewer/$id") },
                onOpenPro = { nav.navigate("pro") },
                onOpenSettings = { nav.navigate("settings") },
                onOpenPano = { nav.navigate("pano") },
                onOpenDoc = { nav.navigate("doc") }
            )
        }
        composable("pro") { ProScreen(onBack = { nav.popBackStack() }) }
        composable("pano") { PanoramaScreen(onBack = { nav.popBackStack() }) }
        composable("doc") { DocumentScreen(onBack = { nav.popBackStack() }) }

        composable("gallery") {
            GalleryHub(
                onBack = { nav.popBackStack() },
                onOpenItem = { item ->
                    if (item.isVideo) nav.navigate("videoplayer/${item.id}")
                    else nav.navigate("viewer/${item.id}")
                },
                onNavigate = { route -> nav.navigate(route) }
            )
        }
        composable("albums") {
            AlbumsScreen(
                onBack = { nav.popBackStack() },
                onOpenAlbum = { name -> nav.navigate("album/$name") }
            )
        }
        composable(
            "album/{name}",
            arguments = listOf(navArgument("name") { type = NavType.StringType })
        ) { entry ->
            AlbumDetailScreen(
                album = entry.arguments?.getString("name") ?: "all",
                onBack = { nav.popBackStack() },
                onOpenItem = { item ->
                    if (item.isVideo) nav.navigate("videoplayer/${item.id}")
                    else nav.navigate("viewer/${item.id}")
                }
            )
        }
        composable("search") {
            SearchScreen(
                onBack = { nav.popBackStack() },
                onOpenItem = { item ->
                    if (item.isVideo) nav.navigate("videoplayer/${item.id}")
                    else nav.navigate("viewer/${item.id}")
                }
            )
        }
        composable("memories") {
            MemoriesScreen(
                onBack = { nav.popBackStack() },
                onOpenItem = { item ->
                    if (item.isVideo) nav.navigate("videoplayer/${item.id}")
                    else nav.navigate("viewer/${item.id}")
                }
            )
        }
        composable(
            "viewer/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entry ->
            PhotoViewerScreen(
                startId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() },
                onOpenEditor = { id -> nav.navigate("editor/$id") },
                onOpenInfo = { id -> nav.navigate("info/$id") },
                onOpenVideoPlayer = { id -> nav.navigate("videoplayer/$id") },
                onOpenLivePhoto = { id -> nav.navigate("livephoto/$id") }
            )
        }
        composable(
            "videoplayer/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entry ->
            VideoPlayerScreen(
                itemId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() },
                onOpenEditor = { id -> nav.navigate("videoeditor/$id") }
            )
        }
        composable(
            "livephoto/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entry ->
            LivePhotoScreen(
                itemId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() }
            )
        }
        composable(
            "info/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entry ->
            PhotoInfoScreen(
                itemId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() }
            )
        }
        composable(
            "editor/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entry ->
            PhotoEditorScreen(
                itemId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() }
            )
        }
        composable(
            "videoeditor/{id}",
            arguments = listOf(navArgument("id") { type = NavType.LongType })
        ) { entry ->
            VideoEditorScreen(
                itemId = entry.arguments?.getLong("id") ?: 0L,
                onBack = { nav.popBackStack() }
            )
        }
        composable("hidden") {
            HiddenAlbumScreen(
                onBack = { nav.popBackStack() },
                onOpenItem = { item -> nav.navigate("viewer/${item.id}") }
            )
        }
        composable("trash") { TrashScreen(onBack = { nav.popBackStack() }) }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable("about") { AboutScreen(onBack = { nav.popBackStack() }) }
    }
}

/** Gallery plus quick links to Albums / Search / Memories / Hidden / Trash / About. */
@Composable
private fun GalleryHub(
    onBack: () -> Unit,
    onOpenItem: (com.umrani.camera.data.MediaItem) -> Unit,
    onNavigate: (String) -> Unit
) {
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        Box(Modifier.weight(1f)) {
            GalleryScreen(onBack = onBack, onOpenItem = onOpenItem)
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            TextButton(onClick = { onNavigate("albums") }) {
                Text("Albums", color = Color.White, fontSize = 12.sp)
            }
            TextButton(onClick = { onNavigate("search") }) {
                Text("Search", color = Color.White, fontSize = 12.sp)
            }
            TextButton(onClick = { onNavigate("memories") }) {
                Text("Memories", color = Color.White, fontSize = 12.sp)
            }
            TextButton(onClick = { onNavigate("hidden") }) {
                Text("Hidden", color = Color.White, fontSize = 12.sp)
            }
            TextButton(onClick = { onNavigate("trash") }) {
                Text("Trash", color = Color.White, fontSize = 12.sp)
            }
            TextButton(onClick = { onNavigate("about") }) {
                Text("About", color = Color.White, fontSize = 12.sp)
            }
        }
    }
}
