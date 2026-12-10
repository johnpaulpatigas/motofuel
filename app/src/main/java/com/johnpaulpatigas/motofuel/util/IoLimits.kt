package com.johnpaulpatigas.motofuel.util

import java.io.InputStream

/** Maximum JSON backup size accepted for staging import (4 MiB). */
const val MAX_BACKUP_IMPORT_BYTES: Int = 4 * 1024 * 1024

sealed class BoundedUtf8Read {
    data class Ok(val text: String) : BoundedUtf8Read()
    data object TooLarge : BoundedUtf8Read()
}

fun readUtf8WithByteLimit(input: InputStream, maxBytes: Int): BoundedUtf8Read {
    val buffer = ByteArray(minOf(8192, maxBytes))
    val bytes = ArrayList<Byte>(minOf(maxBytes, 32_768))
    var total = 0

    while (true) {
        val toRead = minOf(buffer.size, maxBytes - total)
        if (toRead <= 0) {
            return BoundedUtf8Read.TooLarge
        }
        val read = input.read(buffer, 0, toRead)
        if (read <= 0) {
            break
        }
        total += read
        for (i in 0 until read) {
            bytes.add(buffer[i])
        }
        if (total > maxBytes) {
            return BoundedUtf8Read.TooLarge
        }
    }

    val array = ByteArray(bytes.size)
    for (i in bytes.indices) {
        array[i] = bytes[i]
    }
    return BoundedUtf8Read.Ok(array.toString(Charsets.UTF_8))
}