package eu.kanade.tachiyomi.data.backup.models

import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoNumber

@Serializable
data class BackupDiscoverFeedback(
    @ProtoNumber(1) val seriesId: Long,
    @ProtoNumber(2) val feedback: String,
)
