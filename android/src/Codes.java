package dev.bloodnative.tour;

import com.google.zxing.*;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.common.BitMatrix;
import java.util.*;

/** QR codes, made on the phone with the ZXing that Plasma already ships. */
final class Codes {
    static boolean[][] encode(String text) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.MARGIN, 0);
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
            BitMatrix m = new QRCodeWriter().encode(text.isEmpty() ? " " : text, BarcodeFormat.QR_CODE, 1, 1, hints);
            boolean[][] bits = new boolean[m.getHeight()][m.getWidth()];
            for (int y = 0; y < bits.length; y++) for (int x = 0; x < bits.length; x++) bits[y][x] = m.get(x, y);
            return bits;
        } catch (WriterException | IllegalArgumentException e) { return new boolean[0][0]; }
    }
}
