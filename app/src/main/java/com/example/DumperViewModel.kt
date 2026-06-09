package com.example

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

sealed class DumperState {
    object Idle : DumperState()
    object LoadingMetadata : DumperState()
    object LoadingElf : DumperState()
    object ReadyToDump : DumperState()
    data class Dumping(val step: String, val progress: Float) : DumperState()
    data class Completed(val dumpFile: File, val stats: Map<String, String>) : DumperState()
    data class Error(val message: String) : DumperState()
}

class DumperViewModel(application: Application) : AndroidViewModel(application) {

    private val context = application.applicationContext

    // File selections state
    private val _metadataFileName = MutableStateFlow<String?>(null)
    val metadataFileName: StateFlow<String?> = _metadataFileName.asStateFlow()

    private val _metadataFileSize = MutableStateFlow<Long>(0L)
    val metadataFileSize: StateFlow<Long> = _metadataFileSize.asStateFlow()

    private val _metadataVersion = MutableStateFlow<Int?>(null)
    val metadataVersion: StateFlow<Int?> = _metadataVersion.asStateFlow()

    private val _elfFileName = MutableStateFlow<String?>(null)
    val elfFileName: StateFlow<String?> = _elfFileName.asStateFlow()

    private val _elfFileSize = MutableStateFlow<Long>(0L)
    val elfFileSize: StateFlow<Long> = _elfFileSize.asStateFlow()

    private val _elfArch = MutableStateFlow<String?>(null)
    val elfArch: StateFlow<String?> = _elfArch.asStateFlow()

    // Config options
    val excludeSystemLibs = MutableStateFlow(true)
    val scanMethodRVAs = MutableStateFlow(true)

    // Log terminal state
    private val _terminalLogs = MutableStateFlow<List<String>>(
        listOf(
            "[*] IL2CPP Mobile Dumper Environment Initialized.",
            "[*] System: Android Runtime (Kotlin Engine)",
            "[!] Ready. Please load global-metadata.dat to start parsing structures."
        )
    )
    val terminalLogs: StateFlow<List<String>> = _terminalLogs.asStateFlow()

    // Dumper engine state
    private val _dumperState = MutableStateFlow<DumperState>(DumperState.Idle)
    val dumperState: StateFlow<DumperState> = _dumperState.asStateFlow()

    private var metadataBytes: ByteArray? = null
    private var elfBytes: ByteArray? = null
    var parser: MetadataParser? = null

    // For interactive class viewer
    private val _classesList = MutableStateFlow<List<Il2CppTypeDefinition>>(emptyList())
    val classesList: StateFlow<List<Il2CppTypeDefinition>> = _classesList.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedClassMethods = MutableStateFlow<List<Il2CppMethod>>(emptyList())
    val selectedClassMethods: StateFlow<List<Il2CppMethod>> = _selectedClassMethods.asStateFlow()

    private val _selectedClassFields = MutableStateFlow<List<Il2CppField>>(emptyList())
    val selectedClassFields: StateFlow<List<Il2CppField>> = _selectedClassFields.asStateFlow()

    private val _selectedClass = MutableStateFlow<Il2CppTypeDefinition?>(null)
    val selectedClass: StateFlow<Il2CppTypeDefinition?> = _selectedClass.asStateFlow()

    fun addLog(log: String) {
        val current = _terminalLogs.value.toMutableList()
        current.add(log)
        if (current.size > 200) current.removeAt(0) // Safe buffer size for scrolling
        _terminalLogs.value = current
    }

    fun loadMetadataFile(uri: Uri) {
        _dumperState.value = DumperState.LoadingMetadata
        viewModelScope.launch(Dispatchers.IO) {
            try {
                addLog("[*] Reading global-metadata.dat bytes...")
                val contentResolver = context.contentResolver
                val inputStream = contentResolver.openInputStream(uri)
                val fileName = getFileNameFromUri(uri) ?: "global-metadata.dat"
                val rawBytes = inputStream?.readBytes()

                if (rawBytes == null) {
                    _dumperState.value = DumperState.Error("Could not read metadata. InputStream was null.")
                    addLog("[❌] Error selection: stream is null.")
                    return@launch
                }

                metadataBytes = rawBytes
                _metadataFileName.value = fileName
                _metadataFileSize.value = rawBytes.size.toLong()

                // Validate using the temporary parser
                val tempParser = MetadataParser(rawBytes)
                if (tempParser.isMetadataValid()) {
                    val ver = tempParser.getMetadataVersion()
                    _metadataVersion.value = ver
                    addLog("[+] Valid global-metadata.dat verified.")
                    addLog("[*] Magic signature: 0xFAF11CAD (OK)")
                    addLog("[*] Unity Metadata Version: $ver")
                    
                    // Trigger parse definitions to construct lists
                    addLog("[*] Constructing metadata arrays...")
                    tempParser.parseTypeDefinitions()
                    tempParser.parseImages()
                    parser = tempParser
                    _classesList.value = tempParser.parseTypeDefinitions()
                    
                    addLog("[+] Built structural layout for list selection.")
                    checkIfReady()
                    
                } else {
                    _metadataVersion.value = null
                    _dumperState.value = DumperState.Error("Invalid global-metadata.dat magic bytes.")
                    addLog("[❌] File signature mismatch: Not a Unity metadata file.")
                }
            } catch (e: Exception) {
                _dumperState.value = DumperState.Error(e.message ?: "Unknown error loading file")
                addLog("[❌] File read error: ${e.localizedMessage}")
            }
        }
    }

    fun loadElfFile(uri: Uri) {
        _dumperState.value = DumperState.LoadingElf
        viewModelScope.launch(Dispatchers.IO) {
            try {
                addLog("[*] Loading libil2cpp.so binary...")
                val contentResolver = context.contentResolver
                val inputStream = contentResolver.openInputStream(uri)
                val fileName = getFileNameFromUri(uri) ?: "libil2cpp.so"
                val rawBytes = inputStream?.readBytes()

                if (rawBytes == null) {
                    _dumperState.value = DumperState.Error("Could not read IL2CPP file.")
                    addLog("[❌] Error selection: stream is null.")
                    return@launch
                }

                _elfFileName.value = fileName
                _elfFileSize.value = rawBytes.size.toLong()
                elfBytes = rawBytes

                // Perform fast ELF header parse
                val elfParser = MetadataParser(metadataBytes ?: ByteArray(0), rawBytes)
                val result = elfParser.parseElfBinary()
                if (result.verified) {
                    _elfArch.value = result.arch
                    addLog("[+] Valid ELF file parsed successfully.")
                    addLog("[*] Architecture layout: ${result.arch}")
                    addLog("[*] Sections extracted: ${result.sections.size}")
                    if (result.exportedSymbols.isNotEmpty()) {
                        addLog("[+] Extracted Dynamic Link API registration points.")
                    }
                } else {
                    _elfArch.value = "Unknown / Non-ELF"
                    addLog("[!] Binary lacks raw ELF structures; operating in direct relative RVA scan mode.")
                }

                checkIfReady()
            } catch (e: Exception) {
                _dumperState.value = DumperState.Error(e.message ?: "Unknown error loading binary")
                addLog("[❌] File read error: ${e.localizedMessage}")
            }
        }
    }

    private fun checkIfReady() {
        if (metadataBytes != null) {
            _dumperState.value = DumperState.ReadyToDump
            addLog("[+] Environment ready. Click 'INITIALIZE DUMPER PROCESS' to generate C# headers.")
        } else {
            _dumperState.value = DumperState.Idle
        }
    }

    fun startDumping() {
        val bytes = metadataBytes ?: return
        _dumperState.value = DumperState.Dumping("Starting metadata extraction...", 0.0f)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                addLog("[*] Initializing dumper pipeline...")
                val activeParser = MetadataParser(bytes, elfBytes)
                activeParser.onProgress = { step, ratio ->
                    _dumperState.value = DumperState.Dumping(step, ratio)
                }

                // Parse tables
                addLog("[*] Structuring assemblies images...")
                activeParser.parseImages()

                addLog("[*] Compiling metadata offsets...")
                activeParser.parseTypeDefinitions()

                addLog("[*] Generating dump.cs fields, classes, methods definitions...")
                val excludeSys = excludeSystemLibs.value
                val generatedText = activeParser.generateDumpCs(excludeSystemLibs = excludeSys)

                addLog("[*] Writing output assembly contents to local sandbox...")
                val dumpFile = File(context.cacheDir, "dump.cs")
                FileOutputStream(dumpFile).use { writer ->
                    writer.write(generatedText.toByteArray(Charsets.UTF_8))
                }

                addLog("[+] dump.cs generated successfully.")
                addLog("[*] File location: cache/dump.cs")
                addLog("[*] Compiled size: ${(dumpFile.length() / 1024L)} KB")

                // Update viewing caches
                parser = activeParser
                _classesList.value = activeParser.parseTypeDefinitions()

                val stats = mapOf(
                    "Size" to "${(dumpFile.length() / 1024L)} KB",
                    "Assemblies" to activeParser.parseImages().size.toString(),
                    "Total Classes" to activeParser.parseTypeDefinitions().size.toString(),
                    "Unity Version" to "v" + activeParser.getMetadataVersion().toString(),
                    "Format Output" to "C# Header"
                )

                _dumperState.value = DumperState.Completed(dumpFile, stats)
                addLog("[🚀] Completed! Use the class explorer below or export/share the dump.cs file!")
            } catch (e: Exception) {
                _dumperState.value = DumperState.Error(e.message ?: "Unknown dumping error")
                addLog("[❌] Exception in dumper thread: ${e.localizedMessage}")
            }
        }
    }

    fun selectClass(typeDef: Il2CppTypeDefinition) {
        _selectedClass.value = typeDef
        val activeParser = parser ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val methods = activeParser.parseMethodsForType(typeDef)
            val fields = activeParser.parseFieldsForType(typeDef)
            
            // Enrich method parameters and build display list
            _selectedClassMethods.value = methods
            _selectedClassFields.value = fields
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun clearSelections() {
        metadataBytes = null
        elfBytes = null
        _metadataFileName.value = null
        _metadataFileSize.value = 0L
        _metadataVersion.value = null
        _elfFileName.value = null
        _elfFileSize.value = 0L
        _elfArch.value = null
        _classesList.value = emptyList()
        _selectedClass.value = null
        _selectedClassFields.value = emptyList()
        _selectedClassMethods.value = emptyList()
        _dumperState.value = DumperState.Idle
        _terminalLogs.value = listOf(
            "[*] Workspace reset.",
            "[!] Ready. Please selection global-metadata.dat to scan."
        )
    }

    private fun getFileNameFromUri(uri: Uri): String? {
        var name: String? = null
        val cursor = context.contentResolver.query(uri, null, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                val index = it.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (index != -1) {
                    name = it.getString(index)
                }
            }
        }
        if (name == null) {
            name = uri.path?.substringAfterLast('/')
        }
        return name
    }
}
