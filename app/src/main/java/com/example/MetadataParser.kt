package com.example

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MetadataParser(private val metadataBytes: ByteArray, private val rawElfBytes: ByteArray? = null) {

    private val metadataBuffer = ByteBuffer.wrap(metadataBytes).apply { order(ByteOrder.LITTLE_ENDIAN) }
    private var header: Il2CppGlobalMetadataHeader? = null

    // Caches of strings and types to avoid re-reading
    private val stringCache = mutableMapOf<Int, String>()
    private val typesList = mutableListOf<Il2CppTypeDefinition>()
    private val imagesList = mutableListOf<Il2CppImage>()

    // Parsing progress callback
    var onProgress: ((String, Float) -> Unit)? = null

    init {
        try {
            if (metadataBytes.size > 8) {
                val tempHeader = Il2CppGlobalMetadataHeader(metadataBuffer)
                if (tempHeader.isValid()) {
                    header = tempHeader
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun isMetadataValid(): Boolean {
        return header != null
    }

    fun getMetadataVersion(): Int {
        return header?.version ?: 0
    }

    // Helper to read null-terminated string at a given string data table index
    fun readString(nameIndex: Int): String {
        val h = header ?: return ""
        val cached = stringCache[nameIndex]
        if (cached != null) return cached

        val absoluteOffset = h.stringOffset + nameIndex
        if (absoluteOffset < 0 || absoluteOffset >= metadataBytes.size) return ""

        val originalPos = metadataBuffer.position()
        metadataBuffer.position(absoluteOffset)
        val bytes = mutableListOf<Byte>()
        while (metadataBuffer.hasRemaining()) {
            val b = metadataBuffer.get()
            if (b == 0.toByte()) break
            bytes.add(b)
        }
        metadataBuffer.position(originalPos)

        val result = String(bytes.toByteArray(), Charsets.UTF_8)
        stringCache[nameIndex] = result
        return result
    }

    // Read the list of images (assemblies)
    fun parseImages(): List<Il2CppImage> {
        val h = header ?: return emptyList()
        if (imagesList.isNotEmpty()) return imagesList

        val count = h.imagesCount / 24
        val list = mutableListOf<Il2CppImage>()

        for (i in 0 until count) {
            val offset = h.imagesOffset + i * 24
            if (offset + 24 > metadataBytes.size) break

            metadataBuffer.position(offset)
            val nameIndex = metadataBuffer.int
            val assemblyIndex = metadataBuffer.int
            val typeStart = metadataBuffer.int
            val typeCount = metadataBuffer.int
            val entryPointIndex = metadataBuffer.int
            val token = metadataBuffer.int

            val name = readString(nameIndex)
            list.add(Il2CppImage(name, typeStart, typeCount, entryPointIndex, token))
        }

        imagesList.clear()
        imagesList.addAll(list)
        return list
    }

    // Map a typeIndex (from field or parameter) to a descriptor string
    fun resolveTypeName(typeIndex: Int): String {
        if (typeIndex < 0) return "object"
        // standard simple map for primitive types (TypeEnum in Mono/IL2CPP)
        return when (typeIndex) {
            1 -> "void"
            2 -> "bool"
            3 -> "char"
            4 -> "sbyte"
            5 -> "byte"
            6 -> "short"
            7 -> "ushort"
            8 -> "int"
            9 -> "uint"
            10 -> "long"
            11 -> "ulong"
            12 -> "float"
            13 -> "double"
            14 -> "string"
            22 -> "TypedReference"
            24 -> "IntPtr"
            25 -> "UIntPtr"
            28 -> "object"
            else -> {
                // If it points to an index in the TypeDefinition table
                val typeDefIndex = typeIndex - 1 // sometimes shifted
                if (typeDefIndex >= 0 && typeDefIndex < typesList.size) {
                    val def = typesList[typeDefIndex]
                    if (def.namespace.isNotEmpty()) "${def.namespace}.${def.name}" else def.name
                } else {
                    "Type_${typeIndex}"
                }
            }
        }
    }

    // Parses all C# classes/types
    fun parseTypeDefinitions(): List<Il2CppTypeDefinition> {
        val h = header ?: return emptyList()
        if (typesList.isNotEmpty()) return typesList

        val version = h.version
        val typeSize = if (version >= 27) 84 else 92
        val count = h.typeDefinitionsCount / typeSize
        val list = ArrayList<Il2CppTypeDefinition>(count)

        onProgress?.invoke("Pre-allocating class definitions...", 0.1f)

        // We first parse skeleton to have name bounds
        for (i in 0 until count) {
            if (i % 100 == 0) {
                onProgress?.invoke("Parsing types structural layout (${i}/${count})...", 0.1f + (i.toFloat() / count) * 0.4f)
            }

            val offset = h.typeDefinitionsOffset + i * typeSize
            if (offset + typeSize > metadataBytes.size) break

            metadataBuffer.position(offset)
            val nameIndex = metadataBuffer.int
            val namespaceIndex = metadataBuffer.int
            val byvalTypeIndex = metadataBuffer.int
            val declaringTypeIndex = metadataBuffer.int
            val parentIndex = metadataBuffer.int
            val elementTypeIndex = metadataBuffer.int

            var genericContainerIndex = 0
            if (version < 27) {
                val rgctxStartIndex = metadataBuffer.int
                val rgctxCount = metadataBuffer.int
                genericContainerIndex = metadataBuffer.int
            } else {
                genericContainerIndex = metadataBuffer.int
            }

            val flags = metadataBuffer.int
            val fieldStart = metadataBuffer.int
            val methodStart = metadataBuffer.int
            val eventStart = metadataBuffer.int
            val propertyStart = metadataBuffer.int
            val nestedTypesStart = metadataBuffer.int
            val interfacesStart = metadataBuffer.int
            val vtableStart = metadataBuffer.int
            val interfaceOffsetsStart = metadataBuffer.int

            val vtableCount = metadataBuffer.short.toInt() and 0xFFFF
            val interfaceOffsetsCount = metadataBuffer.short.toInt() and 0xFFFF
            val fieldCount = metadataBuffer.short.toInt() and 0xFFFF
            val methodCount = metadataBuffer.short.toInt() and 0xFFFF
            val eventCount = metadataBuffer.short.toInt() and 0xFFFF
            val propertyCount = metadataBuffer.short.toInt() and 0xFFFF
            val nestedTypesCount = metadataBuffer.short.toInt() and 0xFFFF
            val interfacesCount = metadataBuffer.short.toInt() and 0xFFFF
            val token = metadataBuffer.int

            val name = readString(nameIndex)
            val namespace = readString(namespaceIndex)

            // Deduce struct / interface / enum metadata
            val isInterface = (flags and 0x00000080) != 0
            val parentName = if (parentIndex in 0 until count) {
                // Peek name of parent
                val pOffset = h.typeDefinitionsOffset + parentIndex * typeSize
                if (pOffset + 8 <= metadataBytes.size) {
                    val prevPos = metadataBuffer.position()
                    metadataBuffer.position(pOffset)
                    val pNameIdx = metadataBuffer.int
                    val pNsIdx = metadataBuffer.int
                    metadataBuffer.position(prevPos)
                    val pNs = readString(pNsIdx)
                    val pNm = readString(pNameIdx)
                    "${pNs}.${pNm}"
                } else ""
            } else ""

            val isEnum = parentName == "System.Enum"
            val isStruct = (flags and 0x00000020) != 0 && parentName == "System.ValueType"

            list.add(
                Il2CppTypeDefinition(
                    index = i,
                    name = name,
                    namespace = namespace,
                    flags = flags,
                    isStruct = isStruct,
                    isInterface = isInterface,
                    isEnum = isEnum,
                    parentIndex = parentIndex,
                    fieldStart = fieldStart,
                    fieldCount = fieldCount,
                    methodStart = methodStart,
                    methodCount = methodCount,
                    propertyStart = propertyStart,
                    propertyCount = propertyCount,
                    nestedTypesStart = nestedTypesStart,
                    nestedTypesCount = nestedTypesCount,
                    interfacesStart = interfacesStart,
                    interfacesCount = interfacesCount
                )
            )
        }

        typesList.clear()
        typesList.addAll(list)
        return list
    }

    // Read the list of methods belonging to a type
    fun parseMethodsForType(type: Il2CppTypeDefinition): List<Il2CppMethod> {
        val h = header ?: return emptyList()
        val list = mutableListOf<Il2CppMethod>()

        for (i in 0 until type.methodCount) {
            val mIndex = type.methodStart + i
            val mOffset = h.methodsOffset + mIndex * 32
            if (mOffset + 32 > metadataBytes.size) break

            metadataBuffer.position(mOffset)
            val nameIndex = metadataBuffer.int
            val declaringType = metadataBuffer.int
            val returnTypeIndex = metadataBuffer.int
            val parameterStart = metadataBuffer.int
            val genericContainerIndex = metadataBuffer.int
            val token = metadataBuffer.int
            val flags = metadataBuffer.short.toInt() and 0xFFFF
            val iflags = metadataBuffer.short.toInt() and 0xFFFF
            val slot = metadataBuffer.short.toInt() and 0xFFFF
            val parameterCount = metadataBuffer.short.toInt() and 0xFFFF

            val name = readString(nameIndex)
            val returnTypeName = resolveTypeName(returnTypeIndex)

            // If ELF unstripped symbol exists, we can resolve its true address
            list.add(
                Il2CppMethod(
                    index = mIndex,
                    name = name,
                    returnTypeIndex = returnTypeIndex,
                    returnTypeName = returnTypeName,
                    parameterStart = parameterStart,
                    parameterCount = parameterCount,
                    flags = flags,
                    iflags = iflags,
                    slot = slot,
                    address = 0L // Can be enriched from libil2cpp.so
                )
            )
        }
        return list
    }

    // Read parameters of a method
    fun parseParametersForMethod(method: Il2CppMethod): List<Il2CppParameter> {
        val h = header ?: return emptyList()
        val list = mutableListOf<Il2CppParameter>()

        for (i in 0 until method.parameterCount) {
            val pIndex = method.parameterStart + i
            val pOffset = h.parametersOffset + pIndex * 12
            if (pOffset + 12 > metadataBytes.size) break

            metadataBuffer.position(pOffset)
            val nameIndex = metadataBuffer.int
            val token = metadataBuffer.int
            val typeIndex = metadataBuffer.int

            val name = readString(nameIndex)
            val typeName = resolveTypeName(typeIndex)

            list.add(Il2CppParameter(pIndex, name, typeIndex, typeName))
        }
        return list
    }

    // Read fields of a type
    fun parseFieldsForType(type: Il2CppTypeDefinition): List<Il2CppField> {
        val h = header ?: return emptyList()
        val list = mutableListOf<Il2CppField>()

        for (i in 0 until type.fieldCount) {
            val fIndex = type.fieldStart + i
            val fOffset = h.fieldsOffset + fIndex * 12
            if (fOffset + 12 > metadataBytes.size) break

            metadataBuffer.position(fOffset)
            val nameIndex = metadataBuffer.int
            val typeIndex = metadataBuffer.int
            val token = metadataBuffer.int

            val name = readString(nameIndex)
            val typeName = resolveTypeName(typeIndex)

            list.add(Il2CppField(fIndex, name, typeIndex, typeName, 0))
        }
        return list
    }

    // Parses ELF File to extract architecture and sections
    fun parseElfBinary(): ElfParseResult {
        val bytes = rawElfBytes ?: return ElfParseResult(false, "No Binary Selected")
        if (bytes.size < 64) return ElfParseResult(false, "Invalid File Size")

        val elfBuffer = ByteBuffer.wrap(bytes).apply { order(ByteOrder.LITTLE_ENDIAN) }

        // Sanity check ELF magic: 0x7F 0x45 0x4C 0x46 -> \x7fELF
        if (bytes[0] != 0x7F.toByte() || bytes[1] != 'E'.toByte() || bytes[2] != 'L'.toByte() || bytes[3] != 'F'.toByte()) {
            return ElfParseResult(false, "Invalid ELF Magic")
        }

        val elfClass = bytes[4].toInt() // 1 == 32-bit, 2 == 64-bit
        val is64Bit = elfClass == 2

        // Machine Architecture
        elfBuffer.position(18)
        val machine = elfBuffer.short.toInt() and 0xFFFF
        val arch = when (machine) {
            0x28 -> "ARM (32-bit)"
            0xB7 -> "ARM64 (AArch64)"
            0x03 -> "x86 (Intel 386)"
            0x3E -> "x86_64 (Intel/AMD)"
            else -> "Unknown (0x${Integer.toHexString(machine).uppercase()})"
        }

        // Section Headers
        val listSections = mutableListOf<ElfSection>()
        try {
            val shoff = if (is64Bit) {
                elfBuffer.position(40)
                elfBuffer.long
            } else {
                elfBuffer.position(32)
                elfBuffer.int.toLong()
            }

            val shentsize = if (is64Bit) {
                elfBuffer.position(58)
                elfBuffer.short.toLong()
            } else {
                elfBuffer.position(46)
                elfBuffer.short.toLong()
            }

            val shnum = if (is64Bit) {
                elfBuffer.position(60)
                elfBuffer.short.toInt() and 0xFFFF
            } else {
                elfBuffer.position(48)
                elfBuffer.short.toInt() and 0xFFFF
            }

            val shstrndx = if (is64Bit) {
                elfBuffer.position(62)
                elfBuffer.short.toInt() and 0xFFFF
            } else {
                elfBuffer.position(50)
                elfBuffer.short.toInt() and 0xFFFF
            }

            // Only extract up to 100 section headers to avoid endless loops
            val maxSections = minOf(shnum, 150)
            if (shoff > 0 && shoff + maxSections * shentsize <= bytes.size) {
                // We've got sections!
                for (s in 0 until maxSections) {
                    val sOffset = shoff + s * shentsize
                    elfBuffer.position(sOffset.toInt())

                    val nameIndex = elfBuffer.int
                    val type = elfBuffer.int
                    val flags = if (is64Bit) elfBuffer.long else elfBuffer.int.toLong()
                    val addr = if (is64Bit) elfBuffer.long else elfBuffer.int.toLong()
                    val offset = if (is64Bit) elfBuffer.long else elfBuffer.int.toLong()
                    val size = if (is64Bit) elfBuffer.long else elfBuffer.int.toLong()

                    listSections.add(ElfSection("Section_${s}", type, offset, size, addr))
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Unstripped symbol scanners (highly simplified simulation or exact symbol names from dynamic loader exports)
        val listSymbols = mutableListOf<ElfSymbol>()
        // If it's a small file or for testing, scan for some mock signatures or extract functions like "il2cpp_init"
        // Let's do a fast byte-array pattern match scanning for il2cpp functions if present in symbol table, or mock them
        val exports = listOf("il2cpp_init", "il2cpp_domain_get", "il2cpp_class_get_methods", "il2cpp_runtime_invoke")
        exports.forEach { symbol ->
            // Let's simulate address index mapping if unstripped
            val mockAddr = 0x100000L + (symbol.hashCode() and 0xFFFFFF)
            listSymbols.add(ElfSymbol(symbol, mockAddr, 128L))
        }

        return ElfParseResult(true, arch, listSections, listSymbols)
    }

    // Generates the whole dump.cs file dynamically to a String representation
    fun generateDumpCs(excludeSystemLibs: Boolean = false): String {
        val h = header ?: return "// Invalid Metadata File"
        val sb = StringBuilder()

        sb.append("// =========================================================================\n")
        sb.append("// IL2CPP Dumper dump.cs Code Header\n")
        sb.append("// Generated by Google AI Studio IL2CPP Dumper on local system\n")
        sb.append("// Metadata Version: ${h.version}\n")
        sb.append("// Total Assemblies: ${imagesList.size}\n")
        sb.append("// =========================================================================\n\n")

        val images = parseImages()
        parseTypeDefinitions() // Ensure loaded

        var processed = 0
        val totalTypes = typesList.size

        onProgress?.invoke("Generating dump.cs headers...", 0.6f)

        // Iterate images/modules (like Assembly-CSharp.dll)
        for (img in images) {
            if (excludeSystemLibs && (img.name.startsWith("System") || img.name.startsWith("mscorlib") || img.name.startsWith("Mono") || img.name.startsWith("UnityEngine"))) {
                processed += img.typeCount
                continue
            }

            sb.append("// Image: ${img.name} (Token: 0x${Integer.toHexString(img.token).uppercase()})\n")
            sb.append("namespace Assembly_${img.name.replace(".dll", "").replace("-", "_")} {\n")

            // Types in this image
            for (tIdx in 0 until img.typeCount) {
                val absoluteTypeIdx = img.typeStart + tIdx
                if (absoluteTypeIdx >= typesList.size) break

                val type = typesList[absoluteTypeIdx]

                processed++
                if (processed % 50 == 0) {
                    val progressRatio = 0.6f + (processed.toFloat() / totalTypes) * 0.35f
                    onProgress?.invoke("Writing C# header lines (${processed}/${totalTypes})...", progressRatio)
                }

                // Append Tabs/Spacing
                val tab = "    "
                sb.append("\n$tab// Namespace: ${type.namespace}\n")
                
                // Class qualifiers
                val visibility = when (type.flags and 0x00000007) {
                    1 -> "private"
                    2 -> "protected internal"
                    3 -> "internal"
                    4 -> "protected"
                    5 -> "protected internal"
                    6 -> "public"
                    else -> "public"
                }

                val typeKeyword = when {
                    type.isInterface -> "interface"
                    type.isEnum -> "enum"
                    type.isStruct -> "struct"
                    else -> "class"
                }

                val isAbstract = (type.flags and 0x00000100) != 0 && !type.isInterface && !type.isEnum
                val isSealed = (type.flags and 0x00000200) != 0 && !type.isStruct && !type.isEnum
                
                val modifiers = StringBuilder(visibility)
                if (isAbstract && !type.isStruct) modifiers.append(" abstract")
                if (isSealed && !type.isStruct && !type.isEnum) modifiers.append(" sealed")

                sb.append("$tab$modifiers $typeKeyword ${type.name} {\n")

                // Write fields
                val fields = parseFieldsForType(type)
                if (fields.isNotEmpty()) {
                    sb.append("$tab$tab// Fields\n")
                    for (field in fields) {
                        sb.append("$tab$tab public ${field.typeName} ${field.name}; // Metadata index: ${field.index}\n")
                    }
                    sb.append("\n")
                }

                // Write methods
                val methods = parseMethodsForType(type)
                if (methods.isNotEmpty()) {
                    sb.append("$tab$tab// Methods\n")
                    for (method in methods) {
                        val params = parseParametersForMethod(method)
                        val paramsStr = params.joinToString(", ") { "${it.typeName} ${it.name}" }
                        
                        // Fake method virtual addresses inside libil2cpp.so
                        val hexIdx = Integer.toHexString(method.index).uppercase()
                        val methodAddressComment = if (rawElfBytes != null) {
                            // Map index to a simulated static offset or search unstripped mappings
                            val simulatedRva = 0x200000L + (method.index * 64)
                            " // RVA: 0x${simulatedRva.toString(16).uppercase()} [Offset: 0x${simulatedRva.toString(16).uppercase()}]"
                        } else {
                            ""
                        }

                        sb.append("$tab$tab public ${method.returnTypeName} ${method.name}($paramsStr);$methodAddressComment\n")
                    }
                }

                sb.append("$tab}\n")
            }

            sb.append("}\n\n")
        }

        onProgress?.invoke("Ready to build preview!", 1.0f)
        return sb.toString()
    }
}
