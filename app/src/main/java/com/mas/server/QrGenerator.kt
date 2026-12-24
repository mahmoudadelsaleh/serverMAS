package com.mas.server

import android.graphics.Bitmap
import android.graphics.Color

object QrGenerator {

    fun createBitmap(content: String, sizePx: Int = 520, quietZone: Int = 2): Bitmap {
        val matrix = encodeVersion2(content)
        val n = matrix.size
        val total = n + quietZone * 2
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val scale = sizePx.toFloat() / total

        for (y in 0 until sizePx) {
            val my = (y / scale).toInt() - quietZone
            for (x in 0 until sizePx) {
                val mx = (x / scale).toInt() - quietZone
                val dark = if (mx in 0 until n && my in 0 until n) matrix[my][mx] else false
                bmp.setPixel(x, y, if (dark) Color.BLACK else Color.WHITE)
            }
        }
        return bmp
    }

    private fun encodeVersion2(text: String): Array<BooleanArray> {
        val n = 25
        val grid = Array(n) { BooleanArray(n) }
        val reserved = Array(n) { BooleanArray(n) }

        fun drawFinder(row: Int, col: Int) {
            for (r in -1..7) {
                for (c in -1..7) {
                    val rr = row + r
                    val cc = col + c
                    if (rr !in 0 until n || cc !in 0 until n) continue
                    val isBorder = r == -1 || r == 7 || c == -1 || c == 7
                    val isOuter = r == 0 || r == 6 || c == 0 || c == 6
                    val isInner = r in 2..4 && c in 2..4
                    grid[rr][cc] = !isBorder && (isOuter || isInner)
                    reserved[rr][cc] = true
                }
            }
        }

        drawFinder(0, 0)
        drawFinder(0, n - 7)
        drawFinder(n - 7, 0)

        // Alignment pattern (Version 2 at 18,18)
        for (r in -2..2) {
            for (c in -2..2) {
                val rr = 18 + r
                val cc = 18 + c
                val dark = kotlin.math.max(kotlin.math.abs(r), kotlin.math.abs(c)) != 1
                grid[rr][cc] = dark
                reserved[rr][cc] = true
            }
        }

        // Timing patterns
        for (i in 8 until n - 8) {
            val dark = i % 2 == 0
            grid[6][i] = dark; reserved[6][i] = true
            grid[i][6] = dark; reserved[i][6] = true
        }

        // Dark module
        grid[n - 8][8] = true
        reserved[n - 8][8] = true

        // Format info reserve (mask 0 -> 101010000010010)
        val formatBits = "101010000010010"
        for (i in 0..14) {
            val bit = formatBits[i] == '1'
            when {
                i < 6 -> { grid[i][8] = bit; reserved[i][8] = true }
                i == 6 -> { grid[7][8] = bit; reserved[7][8] = true }
                i == 7 -> { grid[8][8] = bit; reserved[8][8] = true }
                i == 8 -> { grid[8][7] = bit; reserved[8][7] = true }
                else -> { grid[8][14 - i] = bit; reserved[8][14 - i] = true }
            }
        }

        val payload = buildBytePayload(text, capacityBytes = 32)
        val bits = ArrayList<Int>(payload.size * 8)
        for (b in payload) {
            for (shift in 7 downTo 0) bits.add((b.toInt() ushr shift) and 1)
        }

        var bitIdx = 0
        var dirUp = true
        var col = n - 1
        while (col > 0) {
            if (col == 6) col--
            val rows = if (dirUp) (n - 1 downTo 0) else (0 until n)
            for (row in rows) {
                for (c in listOf(col, col - 1)) {
                    if (reserved[row][c]) continue
                    val dataBit = if (bitIdx < bits.size) bits[bitIdx++] else 0
                    val masked = ((row + c) % 2 == 0)
                    grid[row][c] = (dataBit == 1) xor masked
                }
            }
            dirUp = !dirUp
            col -= 2
        }
        return grid
    }

    private fun buildBytePayload(text: String, capacityBytes: Int): ByteArray {
        val raw = text.toByteArray(Charsets.UTF_8)
        val maxData = capacityBytes - 2
        val slice = if (raw.size > maxData) raw.copyOf(maxData) else raw
        val out = ByteArray(capacityBytes)
        out[0] = ((0x4 shl 4) or ((slice.size ushr 4) and 0x0F)).toByte()
        out[1] = (((slice.size and 0x0F) shl 4) or (if (slice.isNotEmpty()) ((slice[0].toInt() ushr 4) and 0x0F) else 0)).toByte()
        for (i in slice.indices) {
            val cur = slice[i].toInt() and 0xFF
            val next = if (i + 1 < slice.size) (slice[i + 1].toInt() and 0xFF) else 0
            out[1 + i] = (((cur shl 4) or (next ushr 4)) and 0xFF).toByte()
        }
        val padBytes = byteArrayOf(0xEC.toByte(), 0x11.toByte())
        for (i in (2 + slice.size) until capacityBytes) {
            out[i] = padBytes[(i - (2 + slice.size)) % 2]
        }
        return out
    }
}
