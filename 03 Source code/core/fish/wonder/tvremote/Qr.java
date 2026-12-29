package fish.wonder.tvremote;

import java.nio.charset.StandardCharsets;

/** A QR code for a short web address: version 3, medium error correction, up to 42 characters. */
final class Qr {
    static final int SIZE = 29;

    static boolean[][] encode(String text) {
        byte[] t = text.getBytes(StandardCharsets.ISO_8859_1);
        if (t.length > 42) throw new IllegalArgumentException("too long");
        int[] all = new int[70];
        StringBuilder bits = new StringBuilder("0100").append(bin(t.length, 8));
        for (byte b : t) bits.append(bin(b & 255, 8));
        bits.append("0000");
        while (bits.length() % 8 != 0) bits.append('0');
        int n = bits.length() / 8;
        for (int i = 0; i < 44; i++) all[i] = i < n ? Integer.parseInt(bits.substring(i * 8, i * 8 + 8), 2) : (i - n) % 2 == 0 ? 0xEC : 0x11;
        // Reed-Solomon: 26 correction bytes
        int[] exp = new int[512], log = new int[256];
        for (int i = 0, x = 1; i < 255; i++) {
            exp[i] = exp[i + 255] = x;
            log[x] = i;
            x <<= 1;
            if (x > 255) x ^= 0x11D;
        }
        int[] gen = {1};
        for (int i = 0; i < 26; i++) {
            int[] g = new int[gen.length + 1];
            for (int j = 0; j < gen.length; j++) {
                g[j] ^= gen[j];
                g[j + 1] ^= exp[log[gen[j]] + i];
            }
            gen = g;
        }
        int[] rem = new int[70];
        System.arraycopy(all, 0, rem, 0, 44);
        for (int i = 0; i < 44; i++) {
            if (rem[i] == 0) continue;
            int f = log[rem[i]];
            for (int j = 0; j < 27; j++) rem[i + j] ^= exp[log[gen[j]] + f];
        }
        System.arraycopy(rem, 44, all, 44, 26);

        boolean[][] m = new boolean[SIZE][SIZE], used = new boolean[SIZE][SIZE];
        finder(m, used, 0, 0);
        finder(m, used, SIZE - 7, 0);
        finder(m, used, 0, SIZE - 7);
        for (int i = 8; i < SIZE - 8; i++) {
            m[6][i] = m[i][6] = i % 2 == 0;
            used[6][i] = used[i][6] = true;
        }
        for (int y = -2; y <= 2; y++)
            for (int x = -2; x <= 2; x++) {
                m[22 + y][22 + x] = Math.max(Math.abs(x), Math.abs(y)) != 1;
                used[22 + y][22 + x] = true;
            }
        int format = 0x5412; // medium correction, mask 0
        for (int i = 0; i < 15; i++) {
            boolean b = (format >> i & 1) == 1;
            int y1 = i < 6 ? i : i < 8 ? i + 1 : SIZE - 15 + i;
            int x2 = i < 8 ? SIZE - 1 - i : i == 8 ? 7 : 14 - i;
            m[y1][8] = b;
            m[8][x2] = b;
            used[y1][8] = used[8][x2] = true;
        }
        m[SIZE - 8][8] = used[SIZE - 8][8] = true;
        int bit = 0;
        boolean up = true;
        for (int x = SIZE - 1; x > 0; x -= 2, up = !up) {
            if (x == 6) x--;
            for (int i = 0; i < SIZE; i++) {
                int y = up ? SIZE - 1 - i : i;
                for (int c = x; c > x - 2; c--) {
                    if (used[y][c]) continue;
                    boolean b = bit < 560 && (all[bit / 8] >> (7 - bit % 8) & 1) == 1;
                    bit++;
                    m[y][c] = b ^ ((y + c) % 2 == 0);
                }
            }
        }
        return m;
    }

    private static String bin(int v, int n) {
        StringBuilder s = new StringBuilder();
        for (int i = n - 1; i >= 0; i--) s.append(v >> i & 1);
        return s.toString();
    }

    private static void finder(boolean[][] m, boolean[][] used, int top, int left) {
        for (int y = -1; y <= 7; y++)
            for (int x = -1; x <= 7; x++) {
                int r = top + y, c = left + x;
                if (r < 0 || c < 0 || r >= SIZE || c >= SIZE) continue;
                int d = Math.max(Math.abs(x - 3), Math.abs(y - 3));
                m[r][c] = d <= 3 && d != 2;
                used[r][c] = true;
            }
    }
}
