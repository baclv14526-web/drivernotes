package com.driver.notes

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import java.io.File

/** Kích thước video (byte) của một uri vừa chọn; null nếu hệ thống không cho biết. */
fun videoSize(ctx: Context, uri: Uri): Long? {
    runCatching {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.SIZE)
                if (i >= 0 && !c.isNull(i)) return c.getLong(i)
            }
        }
    }
    return runCatching { ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull()?.takeIf { it >= 0 }
}

/** Đường dẫn file (đã lưu) hoặc content:// (vừa chọn, chưa lưu). */
private fun mediaModel(s: String): Any = if (s.startsWith("content://")) Uri.parse(s) else File(s)

private object VideoLoader {
    @Volatile private var inst: ImageLoader? = null
    fun get(ctx: Context): ImageLoader = inst ?: synchronized(this) {
        inst ?: ImageLoader.Builder(ctx.applicationContext).components { add(VideoFrameDecoder.Factory()) }.build().also { inst = it }
    }
}

/** Ảnh thu nhỏ của video (khung hình đầu) kèm biểu tượng phát. */
@Composable
fun VideoThumb(path: String, size: Dp, onClick: () -> Unit) {
    val loader = VideoLoader.get(LocalContext.current)
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(Color.Black).clickable(onClick = onClick), Alignment.Center) {
        AsyncImage(model = mediaModel(path), contentDescription = null, imageLoader = loader, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Icon(Icons.Default.PlayCircle, "Phát video", Modifier.size(size / 2), tint = Color.White.copy(alpha = 0.9f))
    }
}

/** Phát video toàn màn hình, có thanh điều khiển (chạm vào màn hình để hiện). */
@Composable
fun VideoPlayerDialog(path: String, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        val vv = VideoView(ctx)
                        vv.layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER)
                        addView(vv)
                        val mc = MediaController(ctx)
                        mc.setAnchorView(vv)
                        vv.setMediaController(mc)
                        vv.setVideoURI(if (path.startsWith("content://")) Uri.parse(path) else Uri.fromFile(File(path)))
                        vv.setOnPreparedListener { it.start() }
                        vv.setOnErrorListener { _, _, _ ->
                            Toast.makeText(ctx, "Không phát được video này", Toast.LENGTH_SHORT).show(); true
                        }
                    }
                },
                onRelease = { (it.getChildAt(0) as? VideoView)?.stopPlayback() },
                modifier = Modifier.fillMaxSize()
            )
            IconButton(onClose, Modifier.align(Alignment.TopEnd).padding(8.dp)) { Icon(Icons.Default.Close, "Đóng", tint = Color.White) }
        }
    }
}
