package fish.wonder.tvremote;

import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.KeyPairGenerator;
import java.util.Arrays;

/**
 * The key the TV remembers once someone has allowed this app.
 * The numbers are read straight from the key's own bytes, because Android versions disagree about the key classes.
 */
final class Identity {
    final byte[] keyDer;
    private final BigInteger n, e, d;

    Identity(byte[] keyDer) throws Exception {
        this.keyDer = keyDer;
        ByteBuffer outer = part(ByteBuffer.wrap(keyDer), 0x30); // PKCS#8: version, algorithm, then the key itself
        part(outer, 2);
        part(outer, 0x30);
        ByteBuffer k = part(part(outer, 4), 0x30);
        part(k, 2);
        n = number(k);
        e = number(k);
        d = number(k);
        if (n.bitLength() != 2048) throw new IllegalArgumentException("unexpected key size");
    }

    static Identity create() throws Exception {
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        return new Identity(g.generateKeyPair().getPrivate().getEncoded());
    }

    private static ByteBuffer part(ByteBuffer b, int tag) {
        if ((b.get() & 255) != tag) throw new IllegalArgumentException("unexpected key format");
        int len = b.get() & 255;
        if (len > 127) {
            int bytes = len & 127;
            for (len = 0; bytes > 0; bytes--) len = len << 8 | b.get() & 255;
        }
        byte[] v = new byte[len];
        b.get(v);
        return ByteBuffer.wrap(v);
    }

    private static BigInteger number(ByteBuffer b) { return new BigInteger(part(b, 2).array()); }

    /** Signs the debug bridge's challenge, which it treats as a ready-made SHA-1 hash. */
    byte[] sign(byte[] token) {
        byte[] sha1 = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};
        byte[] m = new byte[256];
        Arrays.fill(m, (byte) 0xff);
        m[0] = 0;
        m[1] = 1;
        int at = 256 - token.length - sha1.length;
        m[at - 1] = 0;
        System.arraycopy(sha1, 0, m, at, sha1.length);
        System.arraycopy(token, 0, m, at + sha1.length, token.length);
        byte[] s = new BigInteger(1, m).modPow(d, n).toByteArray(), out = new byte[256];
        for (int i = 0; i < 256 && i < s.length; i++) out[255 - i] = s[s.length - 1 - i];
        return out;
    }

    /** The public key the way the debug bridge writes it down. */
    String adbKey() {
        BigInteger word = BigInteger.ONE.shiftLeft(32);
        ByteBuffer b = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64).putInt(word.subtract(n.mod(word).modInverse(word)).intValue());
        little(b, n);
        little(b, BigInteger.ONE.shiftLeft(4096).mod(n));
        b.putInt(e.intValue());
        return java.util.Base64.getEncoder().encodeToString(b.array());
    }

    private static void little(ByteBuffer b, BigInteger v) {
        byte[] m = v.toByteArray();
        for (int i = 0; i < 256; i++) b.put(i < m.length ? m[m.length - 1 - i] : 0);
    }
}
