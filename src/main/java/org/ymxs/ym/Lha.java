package org.ymxs.ym;

import java.io.ByteArrayOutputStream;

/**
 * Unpacks an LHA archive in memory, since most {@code .ym} files are packed
 * (doc/ym.md 2.5).
 *
 * <p>This is a port of the LZH depacker of the ST-Sound library by Arnaud
 * Carré. That is based on LZH code by Haruhiko Okumura (1991) and Kerwin F.
 * Medina (1996).
 *
 * <p>It reads a header of level 0 and checks its checksum. It supports the
 * methods {@code -lh5-}, and {@code -lh0-} for a file that is not compressed.
 * Only the first file in the archive is unpacked.
 */
public final class Lha {

    private static final int BUFSIZE = 4096;
    private static final int BITBUFSIZ = 16;
    private static final int DICBIT = 13;               // -lh5-
    private static final int DICSIZ = 1 << DICBIT;
    private static final int MAXMATCH = 256;
    private static final int THRESHOLD = 3;
    private static final int NC = 255 + MAXMATCH + 2 - THRESHOLD;
    private static final int CBIT = 9;
    private static final int NP = DICBIT + 1;
    private static final int NT = 16 + 3;
    private static final int PBIT = 4;
    private static final int TBIT = 5;
    private static final int NPT = Math.max(NT, NP);

    private final byte[] source;
    private int sourceAt;
    private int sourceLeft;

    private int bitbuf;
    private int subbitbuf;
    private int bitcount;
    private int pending;
    private int pendingAt;
    private int dry;                        // the bytes read past the end
    private final byte[] window = new byte[BUFSIZE];

    private final int[] left = new int[2 * NC - 1];
    private final int[] right = new int[2 * NC - 1];
    private final byte[] cLen = new byte[NC];
    private final byte[] ptLen = new byte[NPT];
    private int blocksize;
    private final int[] cTable = new int[4096];
    private final int[] ptTable = new int[256];

    private int matchLeft;
    private int matchAt;

    /** The most bytes of an unpacked dump (ym.md 2.5). */
    private static final int MOST_BYTES = 1 << 26;

    private Lha(byte[] source, int from, int size) {
        this.source = source;
        this.sourceAt = from;
        this.sourceLeft = size;
    }

    /** Whether this is an LHA archive, of any method.
     *
     *  <p>It is public because YMXR also reads packed dumps (doc/tools.md of
     *  YMXR). */
    public static boolean isArchive(byte[] data) {
        return data.length >= 22 && (data[0] & 0xFF) != 0
                && data[2] == '-' && data[3] == 'l' && data[4] == 'h'
                && data[6] == '-';
    }

    /**
     * Unpacks the first file of the archive. YMXR uses this too.
     *
     * @throws IllegalArgumentException where the archive is damaged or has
     *     another method, with the reason
     */
    public static byte[] unpack(byte[] archive) {
        if (!isArchive(archive)) {
            throw new IllegalArgumentException("not an LHA archive");
        }
        int headerSize = archive[0] & 0xFF;
        int dataAt = headerSize + 2;
        if (dataAt > archive.length) {
            throw new IllegalArgumentException("LHA header extends beyond the file");
        }
        int level = archive[20] & 0xFF;
        if (level != 0) {
            throw new IllegalArgumentException("LHA header level " + level
                    + "; YM archives use level 0");
        }
        int sum = 0;
        for (int i = 2; i < dataAt; i++) {
            sum += archive[i] & 0xFF;
        }
        if ((sum & 0xFF) != (archive[1] & 0xFF)) {
            throw new IllegalArgumentException("LHA header checksum mismatch");
        }

        int compressedSize = little32(archive, 7);
        int originalSize = little32(archive, 11);
        if (compressedSize < 0 || compressedSize > archive.length - dataAt) {
            throw truncated();
        }
        if (originalSize < 0) {
            throw new IllegalArgumentException("LHA member claims a negative size");
        }
        if (originalSize > MOST_BYTES) {
            throw new IllegalArgumentException("LHA member unpacks to " + originalSize
                    + " bytes, and a dump has at most " + MOST_BYTES);
        }

        String method = new String(archive, 2, 5,
                java.nio.charset.StandardCharsets.US_ASCII);
        byte[] data;
        if (method.equals("-lh0-")) {               // not compressed
            // the bytes are copied, so a size above the rest of the archive
            // means that a part is missing (ym.md 2.5)
            if (originalSize > archive.length - dataAt) {
                throw truncated();
            }
            data = new byte[originalSize];
            System.arraycopy(archive, dataAt, data, 0, originalSize);
        } else if (method.equals("-lh5-")) {
            data = new Lha(archive, dataAt, compressedSize).inflate(originalSize);
        } else {
            throw new IllegalArgumentException("unsupported LHA method " + method);
        }
        // the CRC comes after the name, and a header can end before it
        int crcAt = 22 + (archive[21] & 0xFF);
        if (crcAt <= headerSize && crc16(data)
                != ((archive[crcAt] & 0xFF) | (archive[crcAt + 1] & 0xFF) << 8)) {
            throw new IllegalArgumentException("LHA member has a wrong CRC");
        }
        return data;
    }

    /** The CRC-16 of {@code data}, with the polynomial 0xA001 and the start
     *  value 0. */
    private static int crc16(byte[] data) {
        int crc = 0;
        for (byte one : data) {
            crc ^= one & 0xFF;
            for (int bit = 0; bit < 8; bit++) {
                crc = crc >> 1 ^ (crc & 1) * 0xA001;
            }
        }
        return crc;
    }

    private static int little32(byte[] data, int at) {
        return (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8)
                | ((data[at + 2] & 0xFF) << 16) | ((data[at + 3] & 0xFF) << 24);
    }

    // ------------------------------------------------------------- inflate

    /** The error of a file that ends before its unpacked size (ym.md 3.1). */
    private static IllegalArgumentException truncated() {
        return new IllegalArgumentException("LHA member is truncated");
    }

    /** The error of a code table that is not valid. Past the end of the file
     *  every bit reads as 0, so there the file is too short (ym.md 3.1). */
    private IllegalArgumentException damaged() {
        return dry > BITBUFSIZ / 8 ? truncated()
                : new IllegalArgumentException("LHA code table is damaged");
    }

    /** Unpacks the file. The result grows in steps, since the size is a field
     *  of the archive, and in a damaged one it can be 64 MB. */
    private byte[] inflate(int originalSize) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] slice = new byte[DICSIZ];
        pending = 0;
        initGetbits();
        blocksize = 0;
        matchLeft = 0;

        while (result.size() < originalSize) {
            int n = Math.min(originalSize - result.size(), DICSIZ);
            decode(n, slice);
            // The bit buffer reads two bytes ahead, so only a third byte past
            // the end is a byte that a code needed.
            if (dry > BITBUFSIZ / 8) {
                throw truncated();
            }
            result.write(slice, 0, n);
        }
        return result.toByteArray();
    }

    // ------------------------------------------------------------- bit I/O

    private void fillbuf(int n) {
        bitbuf = (bitbuf << n) & 0xFFFF;
        while (n > bitcount) {
            bitbuf |= (subbitbuf << (n -= bitcount)) & 0xFFFF;
            if (pending == 0) {
                pendingAt = 0;
                pending = Math.min(BUFSIZE - 32, sourceLeft);
                if (pending > 0) {
                    System.arraycopy(source, sourceAt, window, 0, pending);
                    sourceAt += pending;
                    sourceLeft -= pending;
                }
            }
            if (pending > 0) {
                pending--;
                subbitbuf = window[pendingAt++] & 0xFF;
            } else {
                subbitbuf = 0;              // inflate checks this
                dry++;
            }
            bitcount = 8;
        }
        bitbuf |= (subbitbuf >> (bitcount -= n)) & 0xFFFF;
        bitbuf &= 0xFFFF;
    }

    private int getbits(int n) {
        int bits = (bitbuf >> (BITBUFSIZ - n)) & 0xFFFF;
        fillbuf(n);
        return bits;
    }

    private void initGetbits() {
        bitbuf = 0;
        subbitbuf = 0;
        bitcount = 0;
        fillbuf(BITBUFSIZ);
    }

    // ------------------------------------------------- Huffman table build

    /** Builds the table for a code from the lengths of its symbols. In a
     *  valid archive the codes fill the 16-bit code space exactly, or all
     *  lengths are 0. Any other lengths are an error, as they would write
     *  outside the table. */
    private void makeTable(int nchar, byte[] bitlen, int tablebits, int[] table) {
        int[] count = new int[17];
        int[] weight = new int[17];
        int[] start = new int[18];

        for (int i = 0; i < nchar; i++) {
            count[bitlen[i] & 0xFF]++;
        }
        start[1] = 0;
        for (int i = 1; i <= 16; i++) {
            start[i + 1] = start[i] + (count[i] << (16 - i));
        }
        if (start[17] != 0 && start[17] != 1 << 16) {
            throw damaged();
        }

        int jutbits = 16 - tablebits;
        for (int i = 1; i <= tablebits; i++) {
            start[i] >>= jutbits;
            weight[i] = 1 << (tablebits - i);
        }
        for (int i = tablebits + 1; i <= 16; i++) {
            weight[i] = 1 << (16 - i);
        }

        int at = (start[tablebits + 1] >> jutbits) & 0xFFFF;
        int end = 1 << tablebits;
        while (at < end) {
            table[at++] = 0;
        }

        int avail = nchar;
        int mask = 1 << (15 - tablebits);
        for (int ch = 0; ch < nchar; ch++) {
            int len = bitlen[ch] & 0xFF;
            if (len == 0) {
                continue;
            }
            int nextcode = start[len] + weight[len];
            if (len <= tablebits) {
                for (int i = start[len]; i < nextcode; i++) {
                    table[i] = ch;
                }
            } else {
                // A code longer than the index of the table continues in a
                // tree, in left[] and right[]. {@code array} is the array of
                // the current node.
                int code = start[len];
                int array = 0;                      // 0 table, 1 left, 2 right
                int index = code >> jutbits;
                for (int bits = len - tablebits; bits != 0; bits--) {
                    int node = array == 0 ? table[index]
                            : array == 1 ? left[index] : right[index];
                    if (node == 0) {
                        left[avail] = 0;
                        right[avail] = 0;
                        node = avail++;
                        if (array == 0) {
                            table[index] = node;
                        } else if (array == 1) {
                            left[index] = node;
                        } else {
                            right[index] = node;
                        }
                    }
                    array = (code & mask) != 0 ? 2 : 1;
                    index = node;
                    code <<= 1;
                }
                if (array == 0) {
                    table[index] = ch;
                } else if (array == 1) {
                    left[index] = ch;
                } else {
                    right[index] = ch;
                }
            }
            start[len] = nextcode;
        }
    }

    // --------------------------------------------------- Huffman decoding

    private void readPtLen(int nn, int nbit, int special) {
        int n = getbits(nbit);
        if (n > nn) {
            throw damaged();
        }
        if (n == 0) {
            int c = getbits(nbit);
            if (c >= nn) {
                throw damaged();
            }
            for (int i = 0; i < nn; i++) {
                ptLen[i] = 0;
            }
            for (int i = 0; i < 256; i++) {
                ptTable[i] = c;
            }
        } else {
            int i = 0;
            while (i < n) {
                int c = bitbuf >> (BITBUFSIZ - 3);
                if (c == 7) {
                    int mask = 1 << (BITBUFSIZ - 4);
                    while ((mask & bitbuf) != 0) {
                        mask >>= 1;
                        c++;
                    }
                }
                if (c > 16) {
                    throw damaged();
                }
                fillbuf(c < 7 ? 3 : c - 3);
                ptLen[i++] = (byte) c;
                if (i == special) {
                    int skip = getbits(2);
                    while (--skip >= 0) {
                        ptLen[i++] = 0;
                    }
                }
            }
            while (i < nn) {
                ptLen[i++] = 0;
            }
            makeTable(nn, ptLen, 8, ptTable);
        }
    }

    private void readCLen() {
        int n = getbits(CBIT);
        if (n > NC) {
            throw damaged();
        }
        if (n == 0) {
            int c = getbits(CBIT);
            if (c >= NC) {
                throw damaged();
            }
            for (int i = 0; i < NC; i++) {
                cLen[i] = 0;
            }
            for (int i = 0; i < 4096; i++) {
                cTable[i] = c;
            }
        } else {
            int i = 0;
            while (i < n) {
                int c = ptTable[(bitbuf >> (BITBUFSIZ - 8)) & 0xFF];
                if (c >= NT) {
                    int mask = 1 << (BITBUFSIZ - 9);
                    do {
                        c = (bitbuf & mask) != 0 ? right[c] : left[c];
                        mask >>= 1;
                    } while (c >= NT);
                }
                fillbuf(ptLen[c] & 0xFF);
                if (c <= 2) {
                    if (c == 0) {
                        c = 1;
                    } else if (c == 1) {
                        c = getbits(4) + 3;
                    } else {
                        c = getbits(CBIT) + 20;
                    }
                    if (c > NC - i) {
                        throw damaged();
                    }
                    while (--c >= 0) {
                        cLen[i++] = 0;
                    }
                } else {
                    cLen[i++] = (byte) (c - 2);
                }
            }
            while (i < NC) {
                cLen[i++] = 0;
            }
            makeTable(NC, cLen, 12, cTable);
        }
    }

    private int decodeC() {
        if (blocksize == 0) {
            blocksize = getbits(16);
            if (blocksize == 0) {
                throw damaged();
            }
            readPtLen(NT, TBIT, 3);
            readCLen();
            readPtLen(NP, PBIT, -1);
        }
        blocksize--;
        int j = cTable[(bitbuf >> (BITBUFSIZ - 12)) & 0xFFF];
        if (j >= NC) {
            int mask = 1 << (BITBUFSIZ - 13);
            do {
                j = (bitbuf & mask) != 0 ? right[j] : left[j];
                mask >>= 1;
            } while (j >= NC);
        }
        fillbuf(cLen[j] & 0xFF);
        return j;
    }

    private int decodeP() {
        int j = ptTable[(bitbuf >> (BITBUFSIZ - 8)) & 0xFF];
        if (j >= NP) {
            int mask = 1 << (BITBUFSIZ - 9);
            do {
                j = (bitbuf & mask) != 0 ? right[j] : left[j];
                mask >>= 1;
            } while (j >= NP);
        }
        fillbuf(ptLen[j] & 0xFF);
        if (j != 0) {
            j = (1 << (j - 1)) + getbits(j - 1);
        }
        return j;
    }

    /** Unpacks at most one dictionary of bytes. A match can continue in the
     *  next call. */
    private void decode(int count, byte[] buffer) {
        int at = 0;
        while (--matchLeft >= 0) {
            buffer[at] = buffer[matchAt];
            matchAt = (matchAt + 1) & (DICSIZ - 1);
            if (++at == count) {
                return;
            }
        }
        for (;;) {
            int c = decodeC();
            if (c <= 255) {
                buffer[at] = (byte) c;
                if (++at == count) {
                    return;
                }
            } else {
                matchLeft = c - (255 + 1 - THRESHOLD);
                matchAt = (at - decodeP() - 1) & (DICSIZ - 1);
                while (--matchLeft >= 0) {
                    buffer[at] = buffer[matchAt];
                    matchAt = (matchAt + 1) & (DICSIZ - 1);
                    if (++at == count) {
                        return;
                    }
                }
            }
        }
    }
}
