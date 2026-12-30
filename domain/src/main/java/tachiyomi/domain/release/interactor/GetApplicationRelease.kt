package tachiyomi.domain.release.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

@Inject
class GetApplicationRelease(
    private val service: ReleaseService,
) {
    suspend fun await(arguments: Arguments): Result {
        val release = service.latest(arguments) ?: return Result.NoNewUpdate

        // Check if latest version is different from current version
        val isNewVersion = isNewVersion(
            arguments.isNightly,
            arguments.commitCount,
            arguments.versionName,
            release.version,
        )
        return when {
            isNewVersion -> Result.NewUpdate(release)
            else -> Result.NoNewUpdate
        }
    }

    private fun isNewVersion(
        isNightly: Boolean,
        commitCount: Int,
        versionName: String,
        versionTag: String,
    ): Boolean {
        if (isNightly) {
            val revision = versionTag.removePrefix("r").toIntOrNull() ?: return false
            return revision > commitCount
        }

        fun parse(value: String): List<Int>? {
            val parts = value.removePrefix("v").split('.')
            if (parts.size != 3 || parts.any { !it.all(Char::isDigit) }) return null
            return parts.map { it.toIntOrNull() ?: return null }
        }

        val installed = parse(versionName) ?: return false
        val candidate = parse(versionTag) ?: return false
        for (i in installed.indices) {
            if (candidate[i] != installed[i]) return candidate[i] > installed[i]
        }
        return false
    }

    data class Arguments(
        val isFoss: Boolean,
        val isNightly: Boolean,
        val commitCount: Int,
        val versionName: String,
        val repository: String,
        val forceCheck: Boolean = false,
    )

    sealed interface Result {
        data class NewUpdate(val release: Release) : Result
        data object NoNewUpdate : Result
        data object OsTooOld : Result
    }
}
