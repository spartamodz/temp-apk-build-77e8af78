package com.example

import java.nio.ByteBuffer
import java.nio.ByteOrder

// Unity Metadata Header (Versions 24, 27, 29)
class Il2CppGlobalMetadataHeader(val buffer: ByteBuffer) {
    val sanity: Int
    val version: Int
    val stringLiteralOffset: Int
    val stringLiteralCount: Int
    val stringLiteralDataOffset: Int
    val stringLiteralDataCount: Int
    val stringOffset: Int
    val stringCount: Int
    val eventsOffset: Int
    val eventsCount: Int
    val propertiesOffset: Int
    val propertiesCount: Int
    val methodsOffset: Int
    val methodsCount: Int
    val parameterDefaultValuesOffset: Int
    val parameterDefaultValuesCount: Int
    val fieldDefaultValuesOffset: Int
    val fieldDefaultValuesCount: Int
    val fieldAndParameterDefaultValueDataOffset: Int
    val fieldAndParameterDefaultValueDataCount: Int
    val interfacesOffset: Int
    val interfacesCount: Int
    val nestedTypesOffset: Int
    val nestedTypesCount: Int
    val typeDefinitionsOffset: Int
    val typeDefinitionsCount: Int
    val rgctxEntriesOffset: Int
    val rgctxEntriesCount: Int
    val imagesOffset: Int
    val imagesCount: Int
    val assembliesOffset: Int
    val assembliesCount: Int
    val fieldsOffset: Int
    val fieldsCount: Int
    val parametersOffset: Int
    val parametersCount: Int

    init {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(0)
        sanity = buffer.int
        version = buffer.int
        stringLiteralOffset = buffer.int
        stringLiteralCount = buffer.int
        stringLiteralDataOffset = buffer.int
        stringLiteralDataCount = buffer.int
        stringOffset = buffer.int
        stringCount = buffer.int
        eventsOffset = buffer.int
        eventsCount = buffer.int
        propertiesOffset = buffer.int
        propertiesCount = buffer.int
        methodsOffset = buffer.int
        methodsCount = buffer.int
        parameterDefaultValuesOffset = buffer.int
        parameterDefaultValuesCount = buffer.int
        fieldDefaultValuesOffset = buffer.int
        fieldDefaultValuesCount = buffer.int
        fieldAndParameterDefaultValueDataOffset = buffer.int
        fieldAndParameterDefaultValueDataCount = buffer.int
        interfacesOffset = buffer.int
        interfacesCount = buffer.int
        nestedTypesOffset = buffer.int
        nestedTypesCount = buffer.int
        typeDefinitionsOffset = buffer.int
        typeDefinitionsCount = buffer.int
        rgctxEntriesOffset = buffer.int
        rgctxEntriesCount = buffer.int
        imagesOffset = buffer.int
        imagesCount = buffer.int
        assembliesOffset = buffer.int
        assembliesCount = buffer.int
        fieldsOffset = buffer.int
        fieldsCount = buffer.int
        parametersOffset = buffer.int
        parametersCount = buffer.int
    }

    fun isValid(): Boolean {
        return sanity == 0xFAF11CAD.toInt()
    }
}

// C# image/assembly representation (e.g., Assembly-CSharp.dll)
data class Il2CppImage(
    val name: String,
    val typeStart: Int,
    val typeCount: Int,
    val entryPointIndex: Int,
    val token: Int
)

// C# namespace & type (Class/Struct) representation
data class Il2CppTypeDefinition(
    val index: Int,
    val name: String,
    val namespace: String,
    val flags: Int,
    val isStruct: Boolean,
    val isInterface: Boolean,
    val isEnum: Boolean,
    val parentIndex: Int,
    val fieldStart: Int,
    val fieldCount: Int,
    val methodStart: Int,
    val methodCount: Int,
    val propertyStart: Int,
    val propertyCount: Int,
    val nestedTypesStart: Int,
    val nestedTypesCount: Int,
    val interfacesStart: Int,
    val interfacesCount: Int
)

// C# method definition
data class Il2CppMethod(
    val index: Int,
    val name: String,
    val returnTypeIndex: Int,
    val returnTypeName: String,
    val parameterStart: Int,
    val parameterCount: Int,
    val flags: Int,
    val iflags: Int,
    val slot: Int,
    val address: Long = 0L // RVA Offset (if matched with libil2cpp.so)
)

// C# field definition
data class Il2CppField(
    val index: Int,
    val name: String,
    val typeIndex: Int,
    val typeName: String,
    val flags: Int
)

// C# parameter definition
data class Il2CppParameter(
    val index: Int,
    val name: String,
    val typeIndex: Int,
    val typeName: String
)

// Properties definitions
data class Il2CppProperty(
    val name: String,
    val flags: Int,
    val typeIndex: Int
)

// ELF Parse results for libil2cpp.so
data class ElfParseResult(
    val verified: Boolean,
    val arch: String,
    val sections: List<ElfSection> = emptyList(),
    val exportedSymbols: List<ElfSymbol> = emptyList()
)

data class ElfSection(
    val name: String,
    val type: Int,
    val offset: Long,
    val size: Long,
    val addr: Long
)

data class ElfSymbol(
    val name: String,
    val value: Long,
    val size: Long
)
