package vn.k39.inzy909;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

/** Finds a code in a grey-scale frame. Pure Java, so it can be checked on the computer. */
final class Decoder {
    private final MultiFormatReader reader = new MultiFormatReader();
    private String last;

    Decoder() {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        hints.put(DecodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(DecodeHintType.POSSIBLE_FORMATS, Arrays.asList(BarcodeFormat.QR_CODE, BarcodeFormat.CODE_128,
                BarcodeFormat.CODE_39, BarcodeFormat.CODE_93, BarcodeFormat.EAN_13, BarcodeFormat.EAN_8,
                BarcodeFormat.UPC_A, BarcodeFormat.UPC_E, BarcodeFormat.ITF, BarcodeFormat.DATA_MATRIX,
                BarcodeFormat.PDF_417));
        reader.setHints(hints);
    }

    /**
     * Returns the text once two frames in a row agree (QR codes, which check themselves, at once), else null.
     * A camera frame lies on its side when the phone is upright, so bar codes are also tried turned.
     */
    String read(byte[] light, int w, int h) {
        Result result = attempt(light, w, h);
        if (result == null) {
            byte[] turned = new byte[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) turned[x * h + h - 1 - y] = light[y * w + x];
            }
            result = attempt(turned, h, w);
        }
        if (result == null || result.getText().isEmpty()) return null;
        String text = result.getText();
        if (result.getBarcodeFormat() == BarcodeFormat.QR_CODE || text.equals(last)) return text;
        last = text;
        return null;
    }

    private Result attempt(byte[] light, int w, int h) {
        try {
            return reader.decodeWithState(new BinaryBitmap(new HybridBinarizer(
                    new PlanarYUVLuminanceSource(light, w, h, 0, 0, w, h, false))));
        } catch (ReaderException e) {
            return null;
        }
    }
}
