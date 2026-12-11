package dev.local.sunwindowdemo.core.ui

import android.app.WallpaperManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import java.io.File

/**
 * 模块界面壁纸背景：优先用自定义图片，否则用当前系统桌面壁纸。
 * 上层由调用方叠一层 scrim 保证文字可读。传入 revision 以便在壁纸/图片变更后强制刷新。
 */
@Composable
fun WallpaperBackdrop(
    enabled: Boolean,
    useCustom: Boolean,
    customFile: File,
    revision: Int,
    dark: Boolean,
    blurRadius: Int = 0,
) {
    val context = LocalContext.current
    val bitmap: Bitmap? = remember(enabled, useCustom, revision) {
        if (!enabled) return@remember null
        runCatching {
            if (useCustom && customFile.exists()) {
                BitmapFactory.decodeFile(customFile.absolutePath)
            } else {
                // 系统壁纸：WallpaperManager 在 Android 14+ 需要 READ_MEDIA_IMAGES，
                // 这里用 root 直接读当前用户的壁纸文件（模块本就有 root 授权）。
                val cached = java.io.File(context.filesDir, "sys_wallpaper.img")
                val copied = runCatching {
                    dev.local.sunwindowdemo.core.RootCommand.run(
                        context,
                        "cp /data/system/users/0/wallpaper '${cached.absolutePath}' && chmod 644 '${cached.absolutePath}' && echo ok",
                        10,
                    ).contains("ok") && cached.exists()
                }.getOrDefault(false)
                if (copied) BitmapFactory.decodeFile(cached.absolutePath)
                else {
                    // 兜底：尝试 WallpaperManager（部分设备/权限配置可用）
                    val drawable = WallpaperManager.getInstance(context).drawable
                    (drawable as? BitmapDrawable)?.bitmap?.copy(Bitmap.Config.ARGB_8888, false)
                        ?: drawable?.toBitmap()
                }
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.fillMaxSize().then(if (blurRadius > 0) Modifier.blur(blurRadius.dp, BlurredEdgeTreatment.Unbounded) else Modifier),
            contentScale = ContentScale.Crop,
        )
        // 半透明遮罩：深色主题压暗、浅色主题提亮，保证前景文字对比度。
        Box(Modifier.fillMaxSize().background(
            if (dark) Color.Black.copy(alpha = 0.52f) else Color.White.copy(alpha = 0.42f)
        ))
    }
}
