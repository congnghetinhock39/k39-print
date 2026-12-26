package vn.k39.inzy909;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Asks a network printer what is wrong with it (SNMP, read only). Used for printers driven by Android's print
 * dialog, where a job that waits for paper says nothing.
 */
final class PrinterStatus {
    private static final int[] ERROR_STATE = {1, 3, 6, 1, 2, 1, 25, 3, 5, 1, 2, 1};

    private PrinterStatus() {
    }

    /** What to tell the user, or "" when the printer reports no problem or does not answer. Not on the UI thread. */
    static String problem(String host) {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(2500);
            byte[] ask = request(ERROR_STATE);
            socket.send(new DatagramPacket(ask, ask.length, InetAddress.getByName(host), 161));
            DatagramPacket answer = new DatagramPacket(new byte[2048], 2048);
            socket.receive(answer);
            return describe(value(Arrays.copyOf(answer.getData(), answer.getLength())));
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** The bits of hrPrinterDetectedErrorState (RFC 3805), worst first. */
    static String describe(byte[] state) {
        if (state == null || state.length == 0) return "";
        int bits = state[0] & 0xFF;
        if ((bits & 0x40) != 0) return "Máy in hết giấy.";
        if ((bits & 0x04) != 0) return "Máy in kẹt giấy.";
        if ((bits & 0x10) != 0) return "Máy in hết mực.";
        if ((bits & 0x08) != 0) return "Máy in đang mở nắp.";
        if ((bits & 0x02) != 0) return "Máy in đang ngoại tuyến.";
        if ((bits & 0x01) != 0) return "Máy in đang báo lỗi, xem đèn trên máy.";
        return "";
    }

    /** An SNMPv1 GET for one value. All lengths here are below 128. */
    static byte[] request(int[] oid) {
        byte[] name = new byte[oid.length - 1];
        name[0] = (byte) (oid[0] * 40 + oid[1]);
        for (int i = 2; i < oid.length; i++) name[i - 1] = (byte) oid[i];
        byte[] pair = tlv(0x30, tlv(0x06, name), tlv(0x05));
        byte[] one = tlv(0x02, new byte[]{1}), zero = tlv(0x02, new byte[]{0});
        byte[] pdu = tlv(0xA0, one, zero, zero, tlv(0x30, pair));
        return tlv(0x30, zero, tlv(0x04, "public".getBytes(StandardCharsets.US_ASCII)), pdu);
    }

    private static byte[] tlv(int tag, byte[]... parts) {
        int n = 0;
        for (byte[] p : parts) n += p.length;
        byte[] out = new byte[n + 2];
        out[0] = (byte) tag;
        out[1] = (byte) n;
        int at = 2;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, out, at, p.length);
            at += p.length;
        }
        return out;
    }

    /** The value in a GET response, or null when the printer says there is none. */
    static byte[] value(byte[] message) {
        int[] at = {0};
        enter(message, at);                 // message
        skip(message, at);                  // version
        skip(message, at);                  // community
        enter(message, at);                 // response
        skip(message, at);                  // request id
        int length = enter(message, at);    // error status
        if (length != 1 || message[at[0]++] != 0) return null;
        skip(message, at);                  // error index
        enter(message, at);                 // list
        enter(message, at);                 // pair
        skip(message, at);                  // name
        if (message[at[0]] != 0x04) return null;
        int n = enter(message, at);
        return Arrays.copyOfRange(message, at[0], at[0] + n);
    }

    /** Steps inside the item at at[0] and returns its length. */
    private static int enter(byte[] d, int[] at) {
        at[0]++;
        int n = d[at[0]++] & 0xFF;
        if (n > 127) {
            int bytes = n & 127;
            n = 0;
            for (int i = 0; i < bytes; i++) n = n << 8 | d[at[0]++] & 0xFF;
        }
        return n;
    }

    private static void skip(byte[] d, int[] at) {
        int n = enter(d, at);
        at[0] += n;
    }
}
