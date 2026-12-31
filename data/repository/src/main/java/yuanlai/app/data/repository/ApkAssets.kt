package yuanlai.app.data.repository

import yuanlai.app.core.model.ReleaseAsset
import yuanlai.app.core.model.RepoFullName
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * APK 直达逻辑层（W2-06）：从官方发布资产识别安装包、架构排序、
 * 校验值解析与文件指纹校验、版本忽略。下载与安装界面下一批接入；
 * 本层只认发布资产，不聚合第三方下载站，不改写下载链接。
 */
enum class ApkArch(
    val rank: Int,
) {
    ARM64(0),
    UNIVERSAL(1),
    ARM32(2),
    X86_64(3),
    X86(4),
    UNKNOWN(5),
}

data class ApkCandidate(
    val asset: ReleaseAsset,
    val arch: ApkArch,
    /** 解析后的 SHA-256 十六进制小写校验值；发布页未公布时为 null，明示未校验。 */
    val sha256: String?,
)

/** 非安装包资产的排除词：源码包、文档包、校验文件等即使带 apk 字样也不算。 */
private val EXCLUDED_MARKERS =
    listOf(
        "sources",
        "source",
        "javadoc",
        "debug",
        "unsigned",
        "checksum",
        "sha256",
        "sha512",
        "md5",
    )

fun isApkAsset(name: String): Boolean {
    val lower = name.lowercase()
    if (!lower.endsWith(".apk")) return false
    return EXCLUDED_MARKERS.none { marker ->
        lower.contains("-$marker") ||
            lower.contains("_$marker") ||
            lower.contains(".$marker")
    }
}

fun detectApkArch(name: String): ApkArch {
    val lower = name.lowercase()
    return when {
        "arm64" in lower || "aarch64" in lower -> ApkArch.ARM64
        "universal" in lower || "all" in lower.split('-', '_', '.') ->
            ApkArch.UNIVERSAL
        "armeabi" in lower || "arm32" in lower || "armv7" in lower ->
            ApkArch.ARM32
        "x86_64" in lower || "x64" in lower -> ApkArch.X86_64
        "x86" in lower -> ApkArch.X86
        else -> ApkArch.UNKNOWN
    }
}

/**
 * 识别并排序安装包：arm64 优先、universal 次之，其余架构随后；
 * 未标注架构的包排在 universal 之后（多数为通用包，但不冒充已确认）。
 * 同架构按文件名排序保证稳定。
 */
fun identifyApks(assets: List<ReleaseAsset>): List<ApkCandidate> =
    assets
        .filter { isApkAsset(it.name) }
        .map { asset ->
            ApkCandidate(
                asset = asset,
                arch = detectApkArch(asset.name),
                sha256 = parseSha256Digest(asset.digest),
            )
        }.sortedWith(
            compareBy<ApkCandidate> { it.arch.rank }
                .thenBy { it.asset.name.lowercase() },
        )

/** 解析 GitHub 资产 digest（形如 sha256:<64 位十六进制>），不合法返回 null。 */
fun parseSha256Digest(digest: String?): String? {
    val value = digest?.trim()?.lowercase() ?: return null
    if (!value.startsWith("sha256:")) return null
    val hex = value.removePrefix("sha256:")
    if (hex.length != 64 || hex.any { it !in '0'..'9' && it !in 'a'..'f' }) {
        return null
    }
    return hex
}

fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).toHex()

fun sha256Hex(input: InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
    }
    return digest.digest().toHex()
}

fun sha256Hex(file: File): String = file.inputStream().use { sha256Hex(it) }

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

/** 校验结果三态：一致放行、不一致拦截、未公布明示未校验。 */
sealed interface ApkVerification {
    data object Verified : ApkVerification

    data class Mismatch(
        val expected: String,
        val actual: String,
    ) : ApkVerification

    data class NotPublished(
        val actual: String,
    ) : ApkVerification
}

fun verifyApkFile(
    file: File,
    expectedSha256: String?,
): ApkVerification {
    val actual = sha256Hex(file)
    return when {
        expectedSha256 == null -> ApkVerification.NotPublished(actual)
        actual.equals(expectedSha256, ignoreCase = true) ->
            ApkVerification.Verified
        else -> ApkVerification.Mismatch(expectedSha256.lowercase(), actual)
    }
}

/** 忽略版本键：同一仓库同一版本忽略后不再反复提醒。 */
fun ignoredVersionKey(
    fullName: RepoFullName,
    tagName: String,
): String = "${fullName.value}@$tagName"

suspend fun Phase2Preferences.isVersionIgnored(
    fullName: RepoFullName,
    tagName: String,
): Boolean = ignoredVersionKey(fullName, tagName) in ignoredVersions()

suspend fun Phase2Preferences.setVersionIgnored(
    fullName: RepoFullName,
    tagName: String,
    ignored: Boolean,
) = setVersionIgnored(ignoredVersionKey(fullName, tagName), ignored)
