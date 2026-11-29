package com.junkfood.seal.database.objects

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity
data class VideoCollection(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(primaryKeys = ["collectionId", "videoId"])
data class CollectionItem(
    val collectionId: Int,
    val videoId: Int,
    val addedAt: Long = System.currentTimeMillis(),
)

data class CollectionSummary(
    val collectionId: Int,
    val itemCount: Int,
    val coverUrl: String?,
)
