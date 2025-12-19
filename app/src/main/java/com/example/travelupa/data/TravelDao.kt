package com.example.travelupa.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface TravelDao {
    @Query("SELECT * FROM travels ORDER BY id DESC")
    fun getAllTravels(): Flow<List<TravelEntity>>
    
    @Query("SELECT * FROM travels WHERE id = :id")
    suspend fun getTravelById(id: Long): TravelEntity?
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTravel(travel: TravelEntity): Long
    
    @Update
    suspend fun updateTravel(travel: TravelEntity)
    
    @Delete
    suspend fun deleteTravel(travel: TravelEntity)
    
    @Query("SELECT * FROM travels WHERE isSynced = 0")
    suspend fun getUnsyncedTravels(): List<TravelEntity>
    
    @Query("UPDATE travels SET isSynced = 1, firebaseId = :firebaseId WHERE id = :id")
    suspend fun markAsSynced(id: Long, firebaseId: String)
}
