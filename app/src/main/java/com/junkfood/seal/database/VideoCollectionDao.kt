package com.junkfood.seal.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.junkfood.seal.database.objects.CollectionItem
import com.junkfood.seal.database.objects.DownloadedVideoInfo
import com.junkfood.seal.database.objects.VideoCollection
import kotlinx.coroutines.flow.Flow

@Dao
interface VideoCollectionDao {

    @Insert suspend fun insertCollection(collection: VideoCollection): Long

    @Query("DELETE FROM VideoCollection WHERE id = :collectionId")
    suspend fun deleteCollection(collectionId: Int)

    @Query("DELETE FROM CollectionItem WHERE collectionId = :collectionId")
    suspend fun deleteItemsOfCollection(collectionId: Int)

    @Query("SELECT * FROM VideoCollection ORDER BY createdAt DESC")
    fun getCollections(): Flow<List<VideoCollection>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(item: CollectionItem)

    @Query("DELETE FROM CollectionItem WHERE collectionId = :collectionId AND videoId = :videoId")
    suspend fun removeItem(collectionId: Int, videoId: Int)

    @Query(
        "SELECT DownloadedVideoInfo.* FROM DownloadedVideoInfo " +
            "INNER JOIN CollectionItem ON DownloadedVideoInfo.id = CollectionItem.videoId " +
            "WHERE CollectionItem.collectionId = :collectionId ORDER BY CollectionItem.addedAt DESC"
    )
    fun getVideosOfCollection(collectionId: Int): Flow<List<DownloadedVideoInfo>>

    @Query("SELECT COUNT(*) FROM CollectionItem WHERE collectionId = :collectionId")
    fun getItemCount(collectionId: Int): Flow<Int>

    @Query("UPDATE VideoCollection SET name = :name WHERE id = :collectionId")
    suspend fun renameCollection(collectionId: Int, name: String)

    @Query(
        "SELECT ci.collectionId AS collectionId, COUNT(*) AS itemCount, " +
            "(SELECT v.thumbnailUrl FROM CollectionItem ci2 " +
            "INNER JOIN DownloadedVideoInfo v ON v.id = ci2.videoId " +
            "WHERE ci2.collectionId = ci.collectionId ORDER BY ci2.addedAt DESC LIMIT 1) AS coverUrl " +
            "FROM CollectionItem ci GROUP BY ci.collectionId"
    )
    fun getCollectionSummaries(): Flow<List<com.junkfood.seal.database.objects.CollectionSummary>>
}
