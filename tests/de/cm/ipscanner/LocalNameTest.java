package de.cm.ipscanner;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Rein synthetische DNS-Nachrichten. Kein Netzwerkzugriff. */
public final class LocalNameTest {
    private static final String IP = "192.168.178.42";
    private static final int ID = 0xcafe;
    private static final byte[] QUESTION = LocalName.query(IP, ID);
    private static int checks;

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Prüfung " + (checks + 1));
        checks++;
    }

    private static byte[] labels(String... parts) {
        ByteBuffer data = ByteBuffer.allocate(512);
        for (String part : parts) {
            data.put((byte) part.length());
            data.put(part.getBytes(StandardCharsets.ISO_8859_1));
        }
        data.put((byte) 0);
        return Arrays.copyOf(data.array(), data.position());
    }

    private static byte[] reply(byte[] host) {
        ByteBuffer result = ByteBuffer.allocate(QUESTION.length + 12 + host.length);
        result.put(QUESTION);
        result.putShort(2, (short) 0x8480);
        result.putShort(6, (short) 1);
        result.putShort((short) 0xc00c);
        result.putShort((short) 12);
        result.putShort((short) 1);
        result.putInt(60);
        result.putShort((short) host.length);
        result.put(host);
        return result.array();
    }

    private static String read(byte[] packet) {
        return LocalName.answer(packet, packet.length, IP, ID);
    }

    private static void change(byte[] src, int index, int value) {
        byte[] bad = src.clone();
        bad[index] = (byte) value;
        check(read(bad).isEmpty());
    }

    public static void main(String[] args) {
        check(QUESTION[0] == (byte) 0xca && QUESTION[1] == (byte) 0xfe && QUESTION[2] == 0
                && QUESTION[3] == 0 && QUESTION[5] == 1);
        int q = QUESTION.length;
        check(Arrays.equals(Arrays.copyOfRange(QUESTION, 12, q - 4),
                labels("42", "178", "168", "192", "in-addr", "arpa")));
        check(Arrays.equals(Arrays.copyOfRange(QUESTION, q - 4, q), new byte[]{0, 12, 0, 1}));
        byte[] good = reply(labels("Buero-2", "fritz", "box"));
        check(read(good).equals("Buero-2.fritz.box"));
        check(read(reply(labels("PC"))).equals("PC"));
        check(read(reply(new byte[]{2, 'p', 'c', (byte) 0xc0, 35})).equals("pc.arpa"));
        check(LocalName.answer(Arrays.copyOf(good, 512), good.length, IP, ID).equals("Buero-2.fritz.box"));
        check(LocalName.answer(null, 0, IP, ID).isEmpty());
        check(LocalName.answer(good, good.length + 1, IP, ID).isEmpty());
        check(LocalName.answer(good, good.length, IP, ID - 1).isEmpty());
        check(LocalName.answer(good, good.length, "192.168.178.43", ID).isEmpty());
        for (int n = -1; n < good.length; n++) check(LocalName.answer(good, n, IP, ID).isEmpty());
        for (String invalid : new String[]{null, "router", "10.1", "127.0.0.1", "192.168.01.1", "8.8.8.8"}) {
            check(LocalName.answer(good, good.length, invalid, ID).isEmpty());
            try {
                LocalName.query(invalid, ID);
                throw new AssertionError("Keine private IP");
            } catch (IllegalArgumentException expected) {
                checks++;
            }
        }
        for (int flags : new int[]{0, 0x86, 0x8c}) change(good, 2, flags);
        change(good, 3, 0x83);
        change(good, 5, 2);
        change(good, 7, 0);
        change(good, 11, 1);
        change(good, q - 3, 1);
        change(good, q - 1, 3);
        change(good, q + 1, 15); // Abweichender Eigentümer
        change(good, q + 1, 13); // Kein Labelanfang
        change(good, q + 1, q);  // Verweis auf sich selbst
        change(good, q + 1, 255);
        change(good, q + 3, 1);
        change(good, q + 5, 3);
        change(good, q + 11, 1);
        change(good, q + 11, 200);
        check(read(reply(new byte[]{1, 'a', (byte) 0xc0, (byte) (q + 12)})).isEmpty());
        check(read(Arrays.copyOf(good, good.length + 1)).isEmpty());
        for (String bad : new String[]{"=A1", "+X", "@X", "-X", "X-", "A;B", "A.B", "ä", "A B", "A\nB", "A\tB",
                "a_b", "", "a<b", "a/b"}) check(read(reply(labels(bad))).isEmpty());
        char[] chars = new char[64];
        Arrays.fill(chars, 'z');
        String max = new String(chars, 0, 63);
        check(read(reply(labels(new String(chars)))).isEmpty());
        check(read(reply(labels(max, max, max, max))).isEmpty());
        check(read(reply(labels(max, max, max, max.substring(2)))).length() == 253);
        System.out.println("LocalNameTest OK (" + checks + " Prüfungen)");
    }
}
