package moe.chenxy.huaweipods.smartaudio

import android.content.Context
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class PodAnimationPlaylist(
    val opening: File,
    val loop: File?,
    val transparent: Boolean,
    val contentBounds: RectF = RectF(0f, 0f, 1f, 1f),
)

/** 动画与图片共用官方 ZIP 下载；按机型和配色保存，不在每次连接时访问网络。 */
internal object OfficialPodAnimationCache {
    private const val MARKER = "complete-v2"

    fun isReady(context: Context, identity: SmartAudioResourceIdentity): Boolean =
        manifest(directory(context, identity)) != null

    fun load(context: Context, identity: SmartAudioResourceIdentity, dark: Boolean): PodAnimationPlaylist? {
        val directory = directory(context, identity)
        val files = manifest(directory) ?: return null
        val transparent = OfficialPodAnimationPolicy.isTransparent(identity.modelId) ?: return null
        // 普通视频带背景，深色模式缺少配套素材时保留静态图，避免卡片出现白块。
        val opening = if (dark && !transparent) files["opening_dark"] ?: files["loop_dark"]
        else (if (dark) files["opening_dark"] else null)
            ?: files["opening"] ?: (if (dark) files["loop_dark"] else null) ?: files["loop"]
        if (opening == null) return null
        val loop = (if (dark) files["loop_dark"] else null) ?: files["loop"].takeIf { !dark || transparent }
        val bounds = if (transparent) contentBounds(directory, listOf(loop ?: opening))
        else RectF(0f, 0f, 1f, 1f)
        return PodAnimationPlaylist(opening, loop, transparent, bounds)
    }

    fun install(context: Context, identity: SmartAudioResourceIdentity, sources: Map<String, File>) {
        val directory = directory(context, identity)
        check(directory.mkdirs() || directory.isDirectory)
        val installed = sources.mapNotNull { (name, source) ->
            if (name !in OfficialSmartAudioArchive.animationNames) return@mapNotNull null
            val transparent = OfficialPodAnimationPolicy.isTransparent(identity.modelId) ?: return@mapNotNull null
            if (!isPlayableVideo(source, transparent)) return@mapNotNull null
            val target = File(directory, "$name.mp4")
            replaceAtomically(target, source.readBytes())
            "$name:${target.length()}"
        }
        // 有候选视频却解码失败时不缓存“无动画”，下次连接仍可重试。
        check(sources.isEmpty() || OfficialPodAnimationPolicy.isTransparent(identity.modelId) == null || installed.isNotEmpty()) {
            "官方动画校验失败 model=${identity.modelId}/${identity.subModelId}"
        }
        // 空清单表示该官方资源包没有连接动画，避免反复下载同一 ZIP。
        replaceAtomically(File(directory, MARKER), installed.joinToString("\n").toByteArray())
    }

    /** 以循环画面的透明度轨道确定稳定范围，不把入场时画外的物体算成永久留白。 */
    private fun contentBounds(directory: File, videos: List<File>): RectF = runCatching {
        val signature = videos.joinToString(";") { "${it.name}:${it.length()}:${it.lastModified()}" }
        val cache = File(directory, "content-bounds-v2")
        val saved = cache.takeIf { it.isFile && it.length() < 512 }?.readLines()
        if (saved?.firstOrNull() == signature) {
            val values = saved.getOrNull(1)?.split(',')?.map(String::toFloat).orEmpty()
            if (values.size == 4 && values.all { it.isFinite() && it in 0f..1f } &&
                values[0] < values[2] && values[1] < values[3]) {
                return@runCatching RectF(values[0], values[1], values[2], values[3])
            }
        }
        val bounds = RectF(1f, 1f, 0f, 0f)
        videos.forEach { video ->
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(video.absolutePath)
                val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
                for (step in 1..5) {
                    val timeUs = duration * 1000L * step / 6
                    val frame = retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, 320, 320)
                        ?: continue
                    try {
                        val half = frame.width / 2
                        if (half == 0) continue
                        val row = IntArray(half)
                        for (y in 0 until frame.height) {
                            frame.getPixels(row, 0, half, half, y, half, 1)
                            for (x in row.indices) {
                                if (((row[x] shr 16) and 0xFF) <= 16) continue
                                bounds.left = minOf(bounds.left, x.toFloat() / half)
                                bounds.right = maxOf(bounds.right, (x + 1f) / half)
                                bounds.top = minOf(bounds.top, y.toFloat() / frame.height)
                                bounds.bottom = maxOf(bounds.bottom, (y + 1f) / frame.height)
                            }
                        }
                    } finally { frame.recycle() }
                }
            }
        }
        check(!bounds.isEmpty)
        // 给运动边缘留余量；旧缓存本地计算即可，无需重新下载资源包。
        bounds.inset(-bounds.width() * 0.08f, -bounds.height() * 0.08f)
        bounds.intersect(0f, 0f, 1f, 1f)
        replaceAtomically(cache, "$signature\n${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}".toByteArray())
        bounds
    }.onFailure {
        Log.w("HuaweiPods-animation", "Animation bounds unavailable; using full frame", it)
    }.getOrDefault(RectF(0f, 0f, 1f, 1f))

    private fun directory(context: Context, identity: SmartAudioResourceIdentity): File {
        require(identity.modelId.matches(Regex("^[0-9A-F]{6}$")))
        require(identity.subModelId.matches(Regex("^[0-9A-F]{2}$")))
        return File(context.filesDir, "pod_animations/${identity.modelId}_${identity.subModelId}")
    }

    private fun manifest(directory: File): Map<String, File>? = runCatching {
        val marker = File(directory, MARKER).takeIf(File::isFile)
            ?: File(directory, "complete-v1").takeIf { it.isFile && it.length() > 0 }
            ?: return null
        if (!marker.isFile || marker.length() > 1024) return null
        marker.readLines().filter(String::isNotBlank).associate { line ->
            val parts = line.split(':')
            require(parts.size == 2 && parts[0] in OfficialSmartAudioArchive.animationNames)
            val file = File(directory, "${parts[0]}.mp4")
            require(file.isFile && file.length() == parts[1].toLong() && file.length() > 0)
            parts[0] to file
        }
    }.getOrNull()

    private fun isPlayableVideo(file: File, transparent: Boolean): Boolean = runCatching {
        MediaMetadataRetriever().use { retriever ->
            retriever.setDataSource(file.absolutePath)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toInt() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toInt() ?: 0
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0
            // overlap 视频左半为颜色、右半为透明度。
            width in 2..4096 && (!transparent || width % 2 == 0) && height in 1..2048 && duration in 1..30_000
        }
    }.getOrDefault(false)

    private fun replaceAtomically(target: File, bytes: ByteArray) {
        val temporary = Files.createTempFile(target.parentFile!!.toPath(), ".animation-", ".tmp")
        try {
            Files.write(temporary, bytes)
            Files.move(temporary, target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
