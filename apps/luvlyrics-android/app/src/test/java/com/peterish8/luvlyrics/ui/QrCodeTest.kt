package com.peterish8.luvlyrics.ui

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.peterish8.luvlyrics.share.Links
import com.peterish8.luvlyrics.share.Target
import org.junit.Assert.assertEquals
import org.junit.Test

class QrCodeTest {
    @Test fun `a friend code scans back to the friend`() {
        val squares = qrSquares(Links.friend("asha.k_9"))
        // Drawn as on screen: every square several pixels wide, with a white border around.
        val cell = 8; val border = 4 * cell; val side = squares.width * cell + border * 2
        val pixels = IntArray(side * side) { i ->
            val x = (i % side - border); val y = (i / side - border)
            if (x >= 0 && y >= 0 && x / cell < squares.width && y / cell < squares.height && squares.get(x / cell, y / cell)) 0xFF6A2FC9.toInt() else 0xFFFFFFFF.toInt()
        }
        val read = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))).text
        assertEquals(Target.Friend("asha.k_9"), Links.parse(read))
    }
}
