package com.example.travelupa

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.example.travelupa.data.TravelDatabase
import com.example.travelupa.data.TravelEntity
import com.example.travelupa.ui.theme.TravelupaTheme
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class TravelDestination(
    val localId: Long = 0,
    val firebaseId: String = "",
    val title: String = "",
    val content: String = "",
    val imageBase64: String = "",
    val isSynced: Boolean = false
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TravelupaTheme {
                val navController = rememberNavController()
                NavHost(
                    navController = navController,
                    startDestination = "welcome"
                ) {
                    composable("welcome") {
                        WelcomeScreen(
                            onNavigateToTravelList = {
                                navController.navigate("travelList") {
                                    popUpTo("welcome") { inclusive = true }
                                }
                            }
                        )
                    }
                    composable("travelList") {
                        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                            TravelListScreen(modifier = Modifier.padding(innerPadding))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TravelListScreen(modifier: Modifier = Modifier) {
    val firestore = remember { FirebaseFirestore.getInstance() }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val database = remember { TravelDatabase.getDatabase(context) }
    val travelDao = remember { database.travelDao() }
    
    var travelDestinations by remember { mutableStateOf<List<TravelDestination>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var isSyncing by remember { mutableStateOf(false) }
    
    // Load data from Room Database
    LaunchedEffect(Unit) {
        travelDao.getAllTravels().collectLatest { entities ->
            travelDestinations = entities.map { entity ->
                TravelDestination(
                    localId = entity.id,
                    firebaseId = entity.firebaseId ?: "",
                    title = entity.title,
                    content = entity.content,
                    imageBase64 = entity.imageBase64,
                    isSynced = entity.isSynced
                )
            }
            isLoading = false
        }
    }
    
    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.Add, contentDescription = "Tambah Wisata")
            }
        }
    ) { paddingValues ->
        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(travelDestinations) { destination ->
                    TravelCard(
                        destination = destination,
                        onDelete = {
                            coroutineScope.launch {
                                try {
                                    // Delete from Room Database
                                    val entity = travelDao.getTravelById(destination.localId)
                                    if (entity != null) {
                                        travelDao.deleteTravel(entity)
                                        
                                        // Also delete from Firebase if synced
                                        if (entity.isSynced && !entity.firebaseId.isNullOrEmpty()) {
                                            firestore.collection("travel")
                                                .document(entity.firebaseId)
                                                .delete()
                                                .await()
                                        }
                                    }
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                        },
                        onSync = if (!destination.isSynced) {
                            {
                                coroutineScope.launch {
                                    try {
                                        // Upload to Firebase
                                        val travel = hashMapOf(
                                            "title" to destination.title,
                                            "content" to destination.content,
                                            "imageBase64" to destination.imageBase64
                                        )
                                        
                                        val docRef = firestore.collection("travel").add(travel).await()
                                        
                                        // Update Room to mark as synced
                                        travelDao.markAsSynced(destination.localId, docRef.id)
                                    } catch (e: Exception) {
                                        e.printStackTrace()
                                    }
                                }
                            }
                        } else null
                    )
                }
            }
        }
    }
    
    if (showAddDialog) {
        AddTravelDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { title, content, imageUri, onSuccess, onError ->
                coroutineScope.launch {
                    try {
                        val imageBase64 = if (imageUri != null) {
                            withContext(Dispatchers.IO) {
                                convertImageToBase64(context, imageUri)
                            }
                        } else {
                            ""
                        }
                        
                        // Save to Room Database only
                        val travelEntity = TravelEntity(
                            title = title,
                            content = content,
                            imageBase64 = imageBase64,
                            isSynced = false
                        )
                        
                        travelDao.insertTravel(travelEntity)
                        onSuccess()
                        showAddDialog = false
                    } catch (e: Exception) {
                        e.printStackTrace()
                        onError(e.message ?: "Gagal menyimpan data")
                    }
                }
            }
        )
    }
}

@Composable
fun TravelCard(
    destination: TravelDestination, 
    onDelete: () -> Unit,
    onSync: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (destination.imageBase64.isNotEmpty()) {
                val bitmap = decodeBase64ToBitmap(destination.imageBase64)
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = destination.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.bromo),
                        contentDescription = destination.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Image(
                    painter = painterResource(id = R.drawable.bromo),
                    contentDescription = destination.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            
            // Top right buttons
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Sync button (only show if not synced)
                onSync?.let { syncAction ->
                    IconButton(
                        onClick = syncAction,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add, // Using Add icon as placeholder for cloud upload
                            contentDescription = "Sync ke Firebase",
                            tint = Color.White
                        )
                    }
                }
                
                // Delete button
                IconButton(
                    onClick = onDelete
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Hapus Wisata",
                        tint = Color.White
                    )
                }
            }
            
            // Bottom left content
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = destination.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    if (destination.isSynced) {
                        Text(
                            text = "✓ Synced",
                            fontSize = 12.sp,
                            color = Color.Green,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = destination.content,
                    fontSize = 14.sp,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun AddTravelDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, Uri?, () -> Unit, (String) -> Unit) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showCamera by remember { mutableStateOf(false) }
    var showImageOptions by remember { mutableStateOf(false) }
    
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        selectedImageUri = uri
    }
    
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            showCamera = true
        } else {
            errorMessage = "Izin kamera diperlukan untuk mengambil foto"
        }
    }
    
    // Show camera if requested
    if (showCamera) {
        CameraCapture(
            onImageCaptured = { uri ->
                selectedImageUri = uri
                showCamera = false
            },
            onDismiss = {
                showCamera = false
            }
        )
        return
    }
    
    Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Tambah Wisata Baru",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Judul Wisata") },
                    modifier = Modifier.fillMaxWidth()
                )
                
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("Deskripsi") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )
                
                // Image selection options
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { imagePickerLauncher.launch("image/*") },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Pilih dari Galeri",
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Galeri")
                    }
                    
                    OutlinedButton(
                        onClick = {
                            val permission = Manifest.permission.CAMERA
                            when (PackageManager.PERMISSION_GRANTED) {
                                ContextCompat.checkSelfPermission(context, permission) -> {
                                    showCamera = true
                                }
                                else -> {
                                    cameraPermissionLauncher.launch(permission)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Ambil Foto",
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Kamera")
                    }
                }
                
                if (selectedImageUri != null) {
                    Text(
                        text = "✓ Gambar dipilih",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                
                // Image preview
                selectedImageUri?.let { uri ->
                    AsyncImage(
                        model = uri,
                        contentDescription = "Preview",
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .clip(RoundedCornerShape(8.dp)),
                        contentScale = ContentScale.Crop
                    )
                }
                
                // Error message
                errorMessage?.let { error ->
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp
                    )
                }
                
                // Loading indicator
                if (isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        enabled = !isLoading
                    ) {
                        Text("Batal")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (title.isNotBlank() && content.isNotBlank()) {
                                isLoading = true
                                errorMessage = null
                                onConfirm(
                                    title,
                                    content,
                                    selectedImageUri,
                                    {
                                        isLoading = false
                                    },
                                    { error ->
                                        isLoading = false
                                        errorMessage = error
                                    }
                                )
                            }
                        },
                        enabled = title.isNotBlank() && content.isNotBlank() && !isLoading
                    ) {
                        Text("Tambah")
                    }
                }
            }
        }
    }
}

@Composable
fun WelcomeScreen(
    onNavigateToTravelList: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Selamat Datang di\nTravelupa!",
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 16.dp)
        )
        
        Text(
            text = "Solusi buat kamu yang lupa kemana-mana",
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = 48.dp)
        )
        
        Button(
            onClick = onNavigateToTravelList,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text(text = "Mulai")
        }
    }
}

// Helper function to convert image URI to Base64
fun convertImageToBase64(context: Context, imageUri: Uri): String {
    return try {
        val inputStream = context.contentResolver.openInputStream(imageUri)
        val bitmap = BitmapFactory.decodeStream(inputStream)
        inputStream?.close()
        
        // Compress and resize image to reduce size
        val resizedBitmap = resizeBitmap(bitmap, 800, 800)
        val byteArrayOutputStream = ByteArrayOutputStream()
        resizedBitmap.compress(Bitmap.CompressFormat.JPEG, 70, byteArrayOutputStream)
        val byteArray = byteArrayOutputStream.toByteArray()
        
        bitmap.recycle()
        if (resizedBitmap != bitmap) {
            resizedBitmap.recycle()
        }
        
        Base64.encodeToString(byteArray, Base64.DEFAULT)
    } catch (e: Exception) {
        e.printStackTrace()
        ""
    }
}

// Helper function to resize bitmap
fun resizeBitmap(bitmap: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
    val width = bitmap.width
    val height = bitmap.height
    
    if (width <= maxWidth && height <= maxHeight) {
        return bitmap
    }
    
    val ratioBitmap = width.toFloat() / height.toFloat()
    val ratioMax = maxWidth.toFloat() / maxHeight.toFloat()
    
    var finalWidth = maxWidth
    var finalHeight = maxHeight
    
    if (ratioMax > ratioBitmap) {
        finalWidth = (maxHeight.toFloat() * ratioBitmap).toInt()
    } else {
        finalHeight = (maxWidth.toFloat() / ratioBitmap).toInt()
    }
    
    return Bitmap.createScaledBitmap(bitmap, finalWidth, finalHeight, true)
}

// Helper function to decode Base64 to Bitmap
fun decodeBase64ToBitmap(base64String: String): Bitmap? {
    return try {
        val decodedBytes = Base64.decode(base64String, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

@Preview(showBackground = true)
@Composable
fun TravelListScreenPreview() {
    TravelupaTheme {
        TravelListScreen()
    }
}

@Preview(showBackground = true)
@Composable
fun WelcomeScreenPreview() {
    TravelupaTheme {
        WelcomeScreen(onNavigateToTravelList = {})
    }
}