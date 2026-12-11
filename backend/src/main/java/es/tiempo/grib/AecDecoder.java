package es.tiempo.grib;

/**
 * Decodificador CCSDS 121.0-B-3 (AEC / Rice adaptativo) en Java puro, compatible con la plantilla
 * de empaquetado GRIB2 5.42 que usa ECMWF en sus datos abiertos. Soporta muestras sin signo con
 * preprocesado (predictor), que es la configuración utilizada por ECMWF.
 */
public final class AecDecoder {

    private static final int SEGMENT_BLOCKS = 64;
    private static final int ROS = 5;

    private AecDecoder() {
    }

    public static int[] decode(byte[] data, int offset, int length, int bitsPerSample, int blockSize, int rsi,
                               boolean preprocess, int nSamples) {
        if (bitsPerSample < 1 || bitsPerSample > 24) {
            throw new IllegalArgumentException("bitsPerSample no soportado: " + bitsPerSample);
        }
        final int idLen = bitsPerSample > 16 ? 5 : bitsPerSample > 8 ? 4 : 3;
        final int uncompressedId = (1 << idLen) - 1;
        final long xmax = (1L << bitsPerSample) - 1;
        final BitReader in = new BitReader(data, offset, length);
        final int[] out = new int[nSamples];
        final int rsiSamples = rsi * blockSize;

        int pos = 0;
        while (pos < nSamples) {
            final int rsiStart = pos;
            final int rsiEnd = Math.min(nSamples, rsiStart + rsiSamples);
            int block = 0;
            while (pos < rsiEnd) {
                final boolean withRef = preprocess && block == 0;
                final int id = in.read(idLen);
                if (id == 0) {
                    final int secondExtension = in.read(1);
                    int ref = 0;
                    if (withRef) {
                        ref = in.read(bitsPerSample);
                    }
                    if (secondExtension == 0) {
                        int zeroBlocks = in.fs() + 1;
                        if (zeroBlocks == ROS) {
                            zeroBlocks = SEGMENT_BLOCKS - (block % SEGMENT_BLOCKS);
                        } else if (zeroBlocks > ROS) {
                            zeroBlocks--;
                        }
                        for (int z = 0; z < zeroBlocks && pos < rsiEnd; z++) {
                            final int n = Math.min(blockSize, rsiEnd - pos);
                            for (int i = 0; i < n; i++) {
                                out[pos + i] = 0;
                            }
                            if (z == 0 && withRef) {
                                out[pos] = ref;
                            }
                            pos += n;
                            block++;
                        }
                        continue;
                    }
                    final int[] tmp = new int[blockSize];
                    int i = withRef ? 1 : 0;
                    while (i < blockSize) {
                        final int gamma = in.fs();
                        int m = (int) ((Math.sqrt(8.0 * gamma + 1) - 1) / 2);
                        while ((long) (m + 1) * (m + 2) / 2 <= gamma) {
                            m++;
                        }
                        while ((long) m * (m + 1) / 2 > gamma) {
                            m--;
                        }
                        final int b = gamma - m * (m + 1) / 2;
                        final int a = m - b;
                        if ((i & 1) == 0) {
                            tmp[i++] = a;
                        }
                        if (i < blockSize) {
                            tmp[i++] = b;
                        }
                    }
                    if (withRef) {
                        tmp[0] = ref;
                    }
                    pos = store(out, pos, rsiEnd, tmp, blockSize);
                    block++;
                    continue;
                }

                final int[] tmp = new int[blockSize];
                if (id == uncompressedId) {
                    for (int i = 0; i < blockSize; i++) {
                        tmp[i] = in.read(bitsPerSample);
                    }
                } else {
                    final int k = id - 1;
                    int start = 0;
                    if (withRef) {
                        tmp[0] = in.read(bitsPerSample);
                        start = 1;
                    }
                    for (int i = start; i < blockSize; i++) {
                        tmp[i] = in.fs() << k;
                    }
                    if (k > 0) {
                        for (int i = start; i < blockSize; i++) {
                            tmp[i] |= in.read(k);
                        }
                    }
                }
                pos = store(out, pos, rsiEnd, tmp, blockSize);
                block++;
            }

            if (preprocess) {
                undoPredictor(out, rsiStart, rsiEnd, xmax);
            }
        }
        return out;
    }

    private static int store(int[] out, int pos, int end, int[] block, int blockSize) {
        final int n = Math.min(blockSize, end - pos);
        System.arraycopy(block, 0, out, pos, n);
        return pos + n;
    }

    private static void undoPredictor(int[] v, int from, int to, long xmax) {
        long prev = v[from];
        for (int i = from + 1; i < to; i++) {
            final long d = v[i];
            final long theta = Math.min(prev, xmax - prev);
            long x;
            if (d <= 2 * theta) {
                x = (d & 1) == 0 ? prev + d / 2 : prev - (d + 1) / 2;
            } else if (theta == prev) {
                x = prev + (d - theta);
            } else {
                x = prev - (d - theta);
            }
            v[i] = (int) x;
            prev = x;
        }
    }

    private static final class BitReader {
        private final byte[] buf;
        private final int end;
        private int bytePos;
        private int bitPos;

        BitReader(byte[] buf, int offset, int length) {
            this.buf = buf;
            this.bytePos = offset;
            this.end = offset + length;
        }

        int read(int n) {
            int result = 0;
            while (n > 0) {
                if (bytePos >= end) {
                    throw new IllegalStateException("Fin de datos AEC inesperado");
                }
                final int avail = 8 - bitPos;
                final int take = Math.min(avail, n);
                final int bits = ((buf[bytePos] & 0xFF) >> (avail - take)) & ((1 << take) - 1);
                result = (result << take) | bits;
                bitPos += take;
                n -= take;
                if (bitPos == 8) {
                    bitPos = 0;
                    bytePos++;
                }
            }
            return result;
        }

        int fs() {
            int zeros = 0;
            while (true) {
                if (bytePos >= end) {
                    throw new IllegalStateException("Fin de datos AEC inesperado");
                }
                final int cur = (buf[bytePos] & 0xFF) & (0xFF >> bitPos);
                if (cur == 0) {
                    zeros += 8 - bitPos;
                    bitPos = 0;
                    bytePos++;
                    continue;
                }
                final int lead = Integer.numberOfLeadingZeros(cur) - 24;
                zeros += lead - bitPos;
                bitPos = lead + 1;
                if (bitPos == 8) {
                    bitPos = 0;
                    bytePos++;
                }
                return zeros;
            }
        }
    }
}
