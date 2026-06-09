package com.example

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.*
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: DumperViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                Scaffold(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("main_scaffold")
                        .background(DarkBackground),
                    contentWindowInsets = WindowInsets.safeDrawing
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .drawBehind {
                                // Draw high-tech background tech grid lines
                                val gridSize = 60.dp.toPx()
                                val gridColor = BorderGray.copy(alpha = 0.15f)
                                var x = 0f
                                while (x < size.width) {
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(x, 0f),
                                        end = Offset(x, size.height),
                                        strokeWidth = 1f
                                    )
                                    x += gridSize
                                }
                                var y = 0f
                                while (y < size.height) {
                                    drawLine(
                                        color = gridColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = 1f
                                    )
                                    y += gridSize
                                }
                            }
                    ) {
                        DumperScreen(viewModel = viewModel)
                    }
                }
            }
        }
    }
}

@Composable
fun DumperScreen(viewModel: DumperViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // File launcher triggers
    val metadataFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.loadMetadataFile(it) }
    }

    val elfFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.loadElfFile(it) }
    }

    // Collect variables
    val state by viewModel.dumperState.collectAsStateWithLifecycle()
    val metaName by viewModel.metadataFileName.collectAsStateWithLifecycle()
    val metaSize by viewModel.metadataFileSize.collectAsStateWithLifecycle()
    val metaVer by viewModel.metadataVersion.collectAsStateWithLifecycle()

    val elfName by viewModel.elfFileName.collectAsStateWithLifecycle()
    val elfSize by viewModel.elfFileSize.collectAsStateWithLifecycle()
    val elfArch by viewModel.elfArch.collectAsStateWithLifecycle()

    val excludeSys by viewModel.excludeSystemLibs.collectAsStateWithLifecycle()
    val scanRva by viewModel.scanMethodRVAs.collectAsStateWithLifecycle()
    val terminalList by viewModel.terminalLogs.collectAsStateWithLifecycle()

    // Explorer List caching
    val classes by viewModel.classesList.collectAsStateWithLifecycle()
    val query by viewModel.searchQuery.collectAsStateWithLifecycle()
    val activeClass by viewModel.selectedClass.collectAsStateWithLifecycle()
    val classMethods by viewModel.selectedClassMethods.collectAsStateWithLifecycle()
    val classFields by viewModel.selectedClassFields.collectAsStateWithLifecycle()

    // Terminal Scrolling
    val terminalListState = rememberLazyListState()
    LaunchedEffect(terminalList.size) {
        if (terminalList.isNotEmpty()) {
            terminalListState.animateScrollToItem(terminalList.size - 1)
        }
    }

    // Modal Inspect display state
    var showInspector by remember { mutableStateOf(false) }

    // Header Animated Scanner pulse
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. High Density Theme Title Bar
        item {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BorderGray, RoundedCornerShape(16.dp))
                    .background(DarkSurface)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // High density styled terminal logo box
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(CyberTeal)
                        .padding(8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Build,
                        contentDescription = null,
                        tint = CyberBlue,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "IL2CPP Dumper",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.SansSerif
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        // Animated pulse light integrated compactly
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state is DumperState.Dumping) Color(0xFF00F5A0).copy(alpha = pulseAlpha)
                                    else CyberTeal.copy(alpha = pulseAlpha)
                                )
                        )
                    }
                    Text(
                        text = "v2.1.0-stable",
                        color = TextGray,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                
                // Reset/Settings utility icon in High Density style
                IconButton(
                    onClick = { viewModel.clearSelections() },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .testTag("reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset Workspace",
                        tint = TextGray,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 2. Binary registries selected cards
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BorderGray),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Build,
                            contentDescription = null,
                            tint = CyberTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "SOURCE FILES",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextGray,
                            letterSpacing = 1.sp,
                            fontFamily = FontFamily.SansSerif
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Selector metadata
                        FileRegistrySelectorCard(
                            title = "Unity Class Metadata",
                            requiredFileName = "global-metadata.dat",
                            selectedPath = metaName,
                            size = metaSize,
                            metaInfo = metaVer?.let { "Unity Metadata v$it" },
                            icon = Icons.Default.List,
                            tag = "select_metadata_card",
                            onClick = { metadataFileLauncher.launch("*/*") }
                        )

                        // Selector ELF binary
                        FileRegistrySelectorCard(
                            title = "Machine Instruction Code (ELF)",
                            requiredFileName = "libil2cpp.so",
                            selectedPath = elfName,
                            size = elfSize,
                            metaInfo = elfArch?.let { "Arch: $it" },
                            icon = Icons.Default.Build,
                            tag = "select_elf_card",
                            onClick = { elfFileLauncher.launch("*/*") }
                        )
                    }
                }
            }
        }

        // 3. Parser execution options
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BorderGray),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = CyberTeal,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "EXTRACTION SCHEMAS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextGray,
                            letterSpacing = 1.sp,
                            fontFamily = FontFamily.SansSerif
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Exclude System Assemblies",
                                fontSize = 13.sp,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Omit system components (Mono, mscorlib) for a clean file.",
                                fontSize = 11.sp,
                                color = TextGray
                            )
                        }
                        Switch(
                            checked = excludeSys,
                            onCheckedChange = { viewModel.excludeSystemLibs.value = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DarkBackground,
                                checkedTrackColor = CyberTeal,
                                uncheckedThumbColor = TextGray,
                                uncheckedTrackColor = BorderGray
                            ),
                            modifier = Modifier.testTag("exclude_system_switch")
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = BorderGray, thickness = 0.5.dp)
                    Spacer(modifier = Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Map Relative Method Offsets",
                                fontSize = 13.sp,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Attaches simulated RVA offsets based on libil2cpp structures.",
                                fontSize = 11.sp,
                                color = TextGray
                            )
                        }
                        Switch(
                            checked = scanRva,
                            onCheckedChange = { viewModel.scanMethodRVAs.value = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = DarkBackground,
                                checkedTrackColor = CyberTeal,
                                uncheckedThumbColor = TextGray,
                                uncheckedTrackColor = BorderGray
                            ),
                            modifier = Modifier.testTag("scan_rva_switch")
                        )
                    }
                }
            }
        }

        // 4. Log Console emulator terminal view
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                border = BorderStroke(1.dp, BorderGray),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.List,
                                contentDescription = null,
                                tint = CyberTeal,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "DUMP CONSOLE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextGray,
                                letterSpacing = 1.sp,
                                fontFamily = FontFamily.SansSerif
                            )
                        }

                        val isDumping = state is DumperState.Dumping
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (isDumping) CyberBlue else DarkBackground)
                                .border(
                                    1.dp,
                                    if (isDumping) CyberTeal.copy(alpha = 0.3f) else BorderGray,
                                    RoundedCornerShape(100.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = if (isDumping) "RUNNING" else "READY",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDumping) CyberTeal else TextGray,
                                fontFamily = FontFamily.SansSerif
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .border(1.dp, BorderGray.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                            .background(DarkBackground)
                            .padding(10.dp)
                    ) {
                        LazyColumn(
                            state = terminalListState,
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(terminalList) { item ->
                                val color = when {
                                    item.startsWith("[❌]") || item.startsWith("[ERROR]") -> Color(0xFFEF9A9A)
                                    item.startsWith("[+]") || item.startsWith("[SUCCESS]") -> CyberTeal
                                    item.startsWith("[WAIT]") || item.startsWith("[WARN]") -> Color(0xFFFFD54F)
                                    else -> Color(0xFFB6B2B8)
                                }
                                Text(
                                    text = item,
                                    color = color,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        // Floating action controls in console
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val text = terminalList.joinToString("\n")
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("IL2CPP Log", text))
                                    Toast.makeText(context, "Terminal logs copied to clipboard!", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(DarkSurface)
                                    .border(1.dp, BorderGray, RoundedCornerShape(6.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Share,
                                    contentDescription = "Copy text",
                                    tint = CyberTeal,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Active compilation status and Trigger button
        item {
            AnimatedContent(targetState = state, label = "dump_state") { target ->
                when (target) {
                    is DumperState.Dumping -> {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = DarkSurface),
                            border = BorderStroke(1.dp, CyberGreen),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = target.step,
                                        fontSize = 12.sp,
                                        color = CyberGreen,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        text = "${(target.progress * 100).toInt()}%",
                                        fontSize = 12.sp,
                                        color = CyberGreen,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                LinearProgressIndicator(
                                    progress = { target.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = CyberGreen,
                                    trackColor = BorderGray,
                                )
                            }
                        }
                    }

                    is DumperState.Completed -> {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Statistics display
                            Card(
                                colors = CardDefaults.cardColors(containerColor = DarkSurface),
                                border = BorderStroke(1.dp, CyberGreen.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "SUCCESSFULLY DECOMPILED STATISTICS",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CyberGreen,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                        Column {
                                            Text("File Size", fontSize = 11.sp, color = TextGray)
                                            Text(target.stats["Size"] ?: "0 KB", fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                        VerticalDivider(color = BorderGray, modifier = Modifier.height(30.dp))
                                        Column {
                                            Text("Assemblies", fontSize = 11.sp, color = TextGray)
                                            Text(target.stats["Assemblies"] ?: "0", fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                        VerticalDivider(color = BorderGray, modifier = Modifier.height(30.dp))
                                        Column {
                                            Text("Classes", fontSize = 11.sp, color = TextGray)
                                            Text(target.stats["Total Classes"] ?: "0", fontSize = 15.sp, color = Color.White, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }

                            // Share and actions row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = {
                                        // Share file via standard FileProvider
                                        try {
                                            val sharedUri = FileProvider.getUriForFile(
                                                context,
                                                "com.aistudio.il2cppdumper.xzkvpm.fileprovider",
                                                target.dumpFile
                                            )
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_STREAM, sharedUri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(shareIntent, "Share dump.cs Header"))
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Error sharing file: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = CyberBlue),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("share_dump_button")
                                ) {
                                    Icon(imageVector = Icons.Default.Share, contentDescription = "Share")
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("SHARE DUMP.CS", fontWeight = FontWeight.Bold)
                                }

                                Button(
                                    onClick = {
                                        // Copy internal headers to clipboard
                                        try {
                                            scope.launch {
                                                val content = target.dumpFile.readText()
                                                val clip = content.take(100000) // copy first 100K bytes
                                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                clipboard.setPrimaryClip(ClipData.newPlainText("IL2CPP Decompilation", clip))
                                                Toast.makeText(context, "Header dump (first 100KB) copied to clipboard!", Toast.LENGTH_LONG).show()
                                            }
                                        } catch (e: Exception) {
                                            Toast.makeText(context, "Copy failed", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = DarkSurface),
                                    border = BorderStroke(1.dp, BorderGray),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Share, contentDescription = "Copy")
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("COPY FIRST 100K", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    else -> {
                        val isReady = target is DumperState.ReadyToDump || target is DumperState.Completed
                        Button(
                            onClick = { viewModel.startDumping() },
                            enabled = isReady,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isReady) CyberTeal else BorderGray,
                                contentColor = DarkBackground
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .shadow(if (isReady) 8.dp else 0.dp, ambientColor = CyberTeal, spotColor = CyberTeal)
                                .testTag("trigger_extraction_button")
                        ) {
                            Icon(imageVector = Icons.Default.PlayArrow, contentDescription = "Start")
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "INITIALIZE DUMPER PROCESS",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.5.sp
                            )
                        }
                    }
                }
            }
        }

        // 6. Interactive classes browser explorer list (visible if parser cache has files)
        if (classes.isNotEmpty()) {
            item {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "INTERACTIVE C# ASSEMBLIES TYPE BROWSER",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberTeal,
                        letterSpacing = 1.sp
                    )

                    Text(
                        text = "Total classes: ${classes.size}",
                        fontSize = 10.sp,
                        color = TextGray,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                // Search Box
                OutlinedTextField(
                    value = query,
                    onValueChange = { viewModel.updateSearchQuery(it) },
                    placeholder = { Text("Search classes or namespaces... (e.g. GameManager)", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search", tint = TextGray) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = CyberTeal,
                        unfocusedBorderColor = BorderGray,
                        focusedContainerColor = DarkSurface,
                        unfocusedContainerColor = DarkSurface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("class_search_input")
                )
            }

            // List filtered classes
            val filteredClasses = classes.filter {
                it.name.contains(query, ignoreCase = true) || it.namespace.contains(query, ignoreCase = true)
            }.take(30) // Only render top 30 to keep rendering ultra instantaneous and smooth

            if (filteredClasses.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No matching C# types found.", color = TextGray, fontSize = 12.sp)
                    }
                }
            } else {
                items(filteredClasses) { typeDef ->
                    ClassRowItem(
                        typeDef = typeDef,
                        onInspectClick = {
                            viewModel.selectClass(typeDef)
                            showInspector = true
                        }
                    )
                }
                if (classes.size > 30 && query.isEmpty()) {
                    item {
                        Text(
                            text = "...and ${(classes.size - 30)} more types. Use search filter above to narrow down results.",
                            color = TextGray,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
        item {
            Spacer(modifier = Modifier.height(30.dp))
        }
    }

    // 7. Type Inspector detailed bottom sheet / dialog overlay
    if (showInspector && activeClass != null) {
        AlertDialog(
            onDismissRequest = { showInspector = false },
            confirmButton = {
                Button(
                    onClick = {
                        val cls = activeClass!!
                        val fieldsStr = classFields.joinToString("\n") { "    public ${it.typeName} ${it.name};" }
                        val methodsStr = classMethods.joinToString("\n") { "    public ${it.returnTypeName} ${it.name}();" }
                        val fullCode = "namespace ${cls.namespace} {\n  public class ${cls.name} {\n$fieldsStr\n$methodsStr\n  }\n}"
                        
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("C# Member", fullCode))
                        Toast.makeText(context, "Class decompiled code copied!", Toast.LENGTH_SHORT).show()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CyberTeal, contentColor = DarkBackground)
                ) {
                    Icon(imageVector = Icons.Default.Share, contentDescription = "Copy")
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Code")
                }
            },
            dismissButton = {
                TextButton(onClick = { showInspector = false }) {
                    Text("Close", color = TextGray)
                }
            },
            title = {
                Column {
                    Text(
                        text = if (activeClass!!.namespace.isNotEmpty()) "${activeClass!!.namespace}.${activeClass!!.name}" else activeClass!!.name,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = CyberTeal,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Metadata index token: 0x${Integer.toHexString(activeClass!!.index).uppercase()}",
                        fontSize = 10.sp,
                        color = TextGray,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(color = BorderGray, modifier = Modifier.padding(vertical = 8.dp))
                    
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(260.dp)
                            .background(Color.Black)
                            .border(1.dp, BorderGray, RoundedCornerShape(6.dp))
                            .padding(8.dp)
                    ) {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            item {
                                Text(
                                    text = "C# Header Signature Preview:",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CyberGreen,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(bottom = 6.dp)
                                )
                            }
                            
                            // Class declaration
                            item {
                                val typeMod = when {
                                    activeClass!!.isInterface -> "interface"
                                    activeClass!!.isEnum -> "enum"
                                    activeClass!!.isStruct -> "struct"
                                    else -> "class"
                                }
                                Text(
                                    text = "public $typeMod ${activeClass!!.name} {",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }

                            // Render Fields
                            if (classFields.isEmpty() && classMethods.isEmpty()) {
                                item {
                                    Text(
                                        text = "   // No structural members in table record",
                                        color = TextGray,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            } else {
                                if (classFields.isNotEmpty()) {
                                    item {
                                        Text(
                                            text = "    // Fields",
                                            color = Color.Gray,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(top = 4.dp)
                                        )
                                    }
                                    items(classFields) { field ->
                                        Text(
                                            text = "    public ${field.typeName} ${field.name};",
                                            color = CyberBlue,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }

                                if (classMethods.isNotEmpty()) {
                                    item {
                                        Text(
                                            text = "    // Methods (Simulated RVA offset lookup)",
                                            color = Color.Gray,
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(top = 10.dp)
                                        )
                                    }
                                    items(classMethods) { method ->
                                        val paramDummyStr = "..."
                                        val simulatedRva = 0x200000L + (method.index * 64)
                                        Text(
                                            text = "    public ${method.returnTypeName} ${method.name}($paramDummyStr); // RVA: 0x${simulatedRva.toString(16).uppercase()}",
                                            color = Color.White,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                    }
                                }
                            }

                            // Closing brackets
                            item {
                                Text(
                                    text = "}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            },
            containerColor = DarkSurface,
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }
}

@Composable
fun FileRegistrySelectorCard(
    title: String,
    requiredFileName: String,
    selectedPath: String?,
    size: Long,
    metaInfo: String?,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tag: String,
    onClick: () -> Unit
) {
    val isSelected = selectedPath != null
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .border(
                1.dp,
                if (isSelected) CyberTeal.copy(alpha = 0.5f) else BorderGray.copy(alpha = 0.6f),
                RoundedCornerShape(12.dp)
            )
            .testTag(tag),
        colors = CardDefaults.cardColors(
            containerColor = DarkBackground
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) CyberTeal.copy(alpha = 0.15f) else BorderGray.copy(alpha = 0.3f))
                    .padding(6.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isSelected) CyberTeal else TextGray,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (requiredFileName.endsWith(".so")) "Executable (.so)" else "Metadata (.dat)",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = CyberTeal,
                    fontFamily = FontFamily.SansSerif,
                    letterSpacing = 0.5.sp
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (isSelected) selectedPath ?: "" else requiredFileName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isSelected && size > 0) {
                    val sizeFormatted = if (size > 1024L * 1024L) {
                        String.format("%.2f MB", size.toFloat() / (1024L * 1024L))
                    } else {
                        "${size / 1024L} KB"
                    }
                    val details = mutableListOf(sizeFormatted)
                    if (metaInfo != null) details.add(metaInfo)
                    Text(
                        text = details.joinToString(" • "),
                        fontSize = 10.sp,
                        color = TextGray,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.AddCircle,
                contentDescription = null,
                tint = if (isSelected) CyberTeal else TextGray,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun ClassRowItem(
    typeDef: Il2CppTypeDefinition,
    onInspectClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onInspectClick() }
            .border(0.5.dp, BorderGray.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
            .testTag("class_row_${typeDef.index}"),
        colors = CardDefaults.cardColors(containerColor = DarkSurface.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = typeDef.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    text = if (typeDef.namespace.isNotEmpty()) "namespace ${typeDef.namespace}" else "namespace <global>",
                    fontSize = 11.sp,
                    color = TextGray,
                    fontFamily = FontFamily.Monospace
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Member pill counts
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${typeDef.methodCount} methods",
                        fontSize = 10.sp,
                        color = CyberTeal,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "${typeDef.fieldCount} fields",
                        fontSize = 10.sp,
                        color = CyberBlue,
                        fontFamily = FontFamily.Monospace
                    )
                }
                
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Inspect",
                    tint = TextGray,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
