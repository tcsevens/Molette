// SPDX-License-Identifier: MIT
package io.github.tcsevens.molette;

/** Makes a QR code for a short text: versions 1 to 5, low error correction, up to 106 bytes. */
final class Qr {
    private static final int[] DATA = {19, 34, 55, 80, 108}, CHECK = {7, 10, 15, 20, 26};

    private final int size;
    private final boolean[][] dark, fixed;

    static boolean[][] encode(byte[] text) {
        int version = 0;
        while (version < 5 && DATA[version] < text.length + 2) version++;
        if (version == 5) throw new IllegalArgumentException("too long");
        return new Qr(version + 1, codewords(text, DATA[version], CHECK[version])).dark;
    }

    private Qr(int version, int[] words) {
        size = 17 + 4 * version;
        dark = new boolean[size][size];
        fixed = new boolean[size][size];
        for (int i = 0; i < size; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        square(3, 3, 4);
        square(size - 4, 3, 4);
        square(3, size - 4, 4);
        if (version > 1) square(size - 7, size - 7, 2);
        format();
        // Up and down in pairs of columns, from the bottom right.
        int bit = 0;
        for (int right = size - 1; right > 0; right -= 2) {
            if (right == 6) right--;
            boolean up = ((size - 1 - right) / 2) % 2 == 0;
            if (right < 6) up = ((size - 2 - right) / 2) % 2 == 0;
            for (int i = 0; i < size; i++) {
                int y = up ? size - 1 - i : i;
                for (int x = right; x > right - 2; x--) {
                    if (fixed[y][x]) continue;
                    boolean on = bit < words.length * 8 && (words[bit / 8] >> (7 - bit % 8) & 1) == 1;
                    bit++;
                    dark[y][x] = on ^ (x + y) % 2 == 0; // mask 0
                }
            }
        }
    }

    private void set(int x, int y, boolean on) {
        if (x < 0 || y < 0 || x >= size || y >= size) return;
        dark[y][x] = on;
        fixed[y][x] = true;
    }

    /** Rings around a center: a finder with its white edge, or an alignment pattern. */
    private void square(int cx, int cy, int r) {
        for (int dy = -r; dy <= r; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                int ring = Math.max(Math.abs(dx), Math.abs(dy));
                set(cx + dx, cy + dy, r == 4 ? ring != 2 && ring != 4 : ring != 1);
            }
        }
    }

    /** Low correction and mask 0, protected and written twice. */
    private void format() {
        int value = 1 << 3, rest = value;
        for (int i = 0; i < 10; i++) rest = rest << 1 ^ (rest >> 9) * 0x537;
        int bits = (value << 10 | rest) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (bits >> i & 1) == 1;
            if (i < 6) set(8, i, on); else if (i < 8) set(8, i + 1, on); else if (i == 8) set(7, 8, on); else set(14 - i, 8, on);
            if (i < 8) set(size - 1 - i, 8, on); else set(8, size - 15 + i, on);
        }
        set(8, size - 8, true);
    }

    private static int[] codewords(byte[] text, int data, int check) {
        int[] out = new int[data + check];
        int at = put(out, 0, 4, 4); // bytes
        at = put(out, at, text.length, 8);
        for (byte b : text) at = put(out, at, b & 0xFF, 8);
        at = Math.min(data * 8, at + 4);
        for (int i = (at + 7) / 8, k = 0; i < data; i++, k++) out[i] = k % 2 == 0 ? 0xEC : 0x11;
        // Reed-Solomon.
        int[] by = new int[check];
        by[check - 1] = 1;
        int root = 1;
        for (int i = 0; i < check; i++) {
            for (int j = 0; j < check; j++) by[j] = times(by[j], root) ^ (j + 1 < check ? by[j + 1] : 0);
            root = times(root, 2);
        }
        int[] rest = new int[check];
        for (int i = 0; i < data; i++) {
            int factor = out[i] ^ rest[0];
            System.arraycopy(rest, 1, rest, 0, check - 1);
            rest[check - 1] = 0;
            for (int j = 0; j < check; j++) rest[j] ^= times(by[j], factor);
        }
        System.arraycopy(rest, 0, out, data, check);
        return out;
    }

    private static int put(int[] out, int at, int value, int bits) {
        for (int i = bits - 1; i >= 0; i--, at++) out[at / 8] |= (value >> i & 1) << 7 - at % 8;
        return at;
    }

    private static int times(int a, int b) {
        int z = 0;
        for (int i = 7; i >= 0; i--) z = z << 1 ^ (z >> 7) * 0x11D ^ (b >> i & 1) * a;
        return z;
    }
}
