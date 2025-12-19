package com.example.travelupa.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "travels")
data class TravelEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val content: String,
    val imageBase64: String,
    val isSynced: Boolean = false,
    val firebaseId: String? = null
)
