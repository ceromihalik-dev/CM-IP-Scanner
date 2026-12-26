package de.cm.ipscanner;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Kleine DNS-PTR-Kodierung für bereits gefundene Geräte im privaten Netz. */
public final class LocalName {
    private static final int PTR = 12, IN = 1;

    private LocalName() {}

    private static String reverse(String ip, int id) {
        if (id < 0 || id > 65535) throw new IllegalArgumentException("Ungültige DNS-ID");
        String[] parts = Ipv4Plan.create(ip, 32).local.split("\\.");
        return parts[3] + "." + parts[2] + "." + parts[1] + "." + parts[0] + ".in-addr.arpa";
    }

    /** Eine einzige Frage, ohne rekursive Weiterleitung anzufordern. */
    public static byte[] query(String ip, int id) {
        String name = reverse(ip, id);
        ByteBuffer out = ByteBuffer.allocate(64);
        out.putShort((short) id);
        out.putShort((short) 0);
        out.putShort((short) 1);
        out.position(12);
        for (String part : name.split("\\.")) {
            out.put((byte) part.length());
            out.put(part.getBytes(StandardCharsets.US_ASCII));
        }
        out.put((byte) 0);
        out.putShort((short) PTR);
        out.putShort((short) IN);
        return Arrays.copyOf(out.array(), out.position());
    }

    /** Bei Fehlern oder fehlendem Treffer bleibt die IP ohne Anzeigenamen. */
    public static String answer(byte[] data, int length, String ip, int id) {
        if (data == null || length < 12 || length > data.length || length > 65535) return "";
        try {
            String wanted = reverse(ip, id);
            ByteBuffer in = ByteBuffer.wrap(data, 0, length);
            // Antwort, Standardabfrage, vollständig, Z=0, kein Fehler.
            if (u16(in) != id || (u16(in) & 0xfa4f) != 0x8000 || u16(in) != 1) return "";
            int answers = u16(in);
            int records = answers + u16(in) + u16(in);
            if (answers == 0 || records > 128) return "";
            boolean[] labels = new boolean[length];
            if (!wanted.equalsIgnoreCase(name(in, labels)) || u16(in) != PTR || u16(in) != IN) return "";
            String result = "";
            for (int i = 0; i < records; i++) {
                String owner = name(in, labels);
                int type = u16(in), cls = u16(in);
                in.getInt(); // TTL
                int end = u16(in) + in.position();
                if (end > length) return "";
                if (type == PTR && cls == IN) {
                    String host = name(in, labels);
                    if (in.position() != end || host.isEmpty()) return "";
                    if (i < answers && wanted.equalsIgnoreCase(owner) && result.isEmpty()) result = host;
                } else {
                    in.position(end);
                }
            }
            return in.hasRemaining() ? "" : result;
        } catch (IllegalArgumentException | BufferUnderflowException malformed) {
            return "";
        }
    }

    private static int u16(ByteBuffer in) {
        return in.getShort() & 65535;
    }

    // Nur bereits gelesene Labelgrenzen sind gültige Sprungziele.
    private static String name(ByteBuffer in, boolean[] labels) {
        StringBuilder text = new StringBuilder();
        ByteBuffer cursor = in;
        int jumps = 0;
        while (true) {
            int offset = cursor.position();
            int size = cursor.get() & 255;
            if ((size & 0xc0) == 0xc0) {
                int target = ((size & 63) << 8) | (cursor.get() & 255);
                if (++jumps > 16 || target >= offset || !labels[target]) throw new IllegalArgumentException();
                if (cursor == in) cursor = in.duplicate();
                cursor.position(target);
                continue;
            }
            labels[offset] = true;
            if (size == 0) return text.toString();
            if (text.length() != 0) text.append('.');
            if (size > 63 || text.length() + size > 253) throw new IllegalArgumentException();
            for (int j = 0; j < size; j++) {
                int c = cursor.get() & 255;
                boolean valid = c >= 'A' && c <= 'Z' || c >= 'a' && c <= 'z'
                        || c >= '0' && c <= '9' || c == '-' && j != 0 && j != size - 1;
                if (!valid) throw new IllegalArgumentException();
                text.append((char) c);
            }
        }
    }
}
