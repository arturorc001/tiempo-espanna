package es.tiempo.grib;

import java.nio.ByteBuffer;

/** Lector mínimo de un mensaje GRIB2 (rejilla lat/lon regular, empaquetado simple 5.0 o CCSDS 5.42). */
public final class Grib2Reader {

    private Grib2Reader() {
    }

    public static Grib2Field read(byte[] msg) {
        if (msg.length < 16 || msg[0] != 'G' || msg[1] != 'R' || msg[2] != 'I' || msg[3] != 'B') {
            throw new IllegalArgumentException("No es un mensaje GRIB");
        }
        if (msg[7] != 2) {
            throw new IllegalArgumentException("Solo se soporta GRIB edición 2");
        }
        final ByteBuffer bb = ByteBuffer.wrap(msg);
        int ni = 0, nj = 0, scan = 0;
        double lat1 = 0, lon1 = 0, lat2 = 0, lon2 = 0, di = 0, dj = 0;
        int nValues = 0, template = -1, bits = 0, ccsdsFlags = 0, blockSize = 0, rsi = 0;
        float ref = 0;
        int e = 0, d = 0;
        int dataOffset = -1, dataLength = 0;
        boolean bitmap = false;

        int p = 16;
        while (p + 5 <= msg.length) {
            if (msg[p] == '7' && msg[p + 1] == '7' && msg[p + 2] == '7' && msg[p + 3] == '7') {
                break;
            }
            final int len = bb.getInt(p);
            final int sec = msg[p + 4] & 0xFF;
            switch (sec) {
                case 3 -> {
                    final int tmpl = bb.getShort(p + 12) & 0xFFFF;
                    if (tmpl != 0) {
                        throw new IllegalArgumentException("Plantilla de rejilla no soportada: " + tmpl);
                    }
                    ni = bb.getInt(p + 30);
                    nj = bb.getInt(p + 34);
                    lat1 = signed(bb.getInt(p + 46)) / 1e6;
                    lon1 = signed(bb.getInt(p + 50)) / 1e6;
                    lat2 = signed(bb.getInt(p + 55)) / 1e6;
                    lon2 = signed(bb.getInt(p + 59)) / 1e6;
                    di = bb.getInt(p + 63) / 1e6;
                    dj = bb.getInt(p + 67) / 1e6;
                    scan = msg[p + 71] & 0xFF;
                }
                case 5 -> {
                    nValues = bb.getInt(p + 5);
                    template = bb.getShort(p + 9) & 0xFFFF;
                    ref = bb.getFloat(p + 11);
                    e = signedShort(bb.getShort(p + 15));
                    d = signedShort(bb.getShort(p + 17));
                    bits = msg[p + 19] & 0xFF;
                    if (template == 42) {
                        ccsdsFlags = msg[p + 21] & 0xFF;
                        blockSize = msg[p + 22] & 0xFF;
                        rsi = bb.getShort(p + 23) & 0xFFFF;
                    }
                }
                case 6 -> bitmap = (msg[p + 5] & 0xFF) != 255;
                case 7 -> {
                    dataOffset = p + 5;
                    dataLength = len - 5;
                }
                default -> {
                }
            }
            p += len;
        }

        if (bitmap) {
            throw new IllegalArgumentException("Mensajes con bitmap no soportados");
        }
        if (dataOffset < 0 || ni * nj != nValues) {
            throw new IllegalArgumentException("Mensaje GRIB inconsistente");
        }

        final float[] values = new float[nValues];
        final double scale = Math.pow(2, e);
        final double dec = Math.pow(10, -d);
        if (bits == 0) {
            java.util.Arrays.fill(values, (float) (ref * dec));
        } else if (template == 42) {
            final boolean preprocess = (ccsdsFlags & 8) != 0;
            if ((ccsdsFlags & 1) != 0) {
                throw new IllegalArgumentException("CCSDS con signo no soportado");
            }
            final int[] x = AecDecoder.decode(msg, dataOffset, dataLength, bits, blockSize, rsi, preprocess, nValues);
            for (int i = 0; i < nValues; i++) {
                values[i] = (float) ((ref + x[i] * scale) * dec);
            }
        } else if (template == 0) {
            long acc = 0;
            int accBits = 0, idx = dataOffset;
            for (int i = 0; i < nValues; i++) {
                while (accBits < bits) {
                    acc = (acc << 8) | (msg[idx++] & 0xFF);
                    accBits += 8;
                }
                final long x = (acc >> (accBits - bits)) & ((1L << bits) - 1);
                accBits -= bits;
                acc &= (1L << accBits) - 1;
                values[i] = (float) ((ref + x * scale) * dec);
            }
        } else {
            throw new IllegalArgumentException("Plantilla de datos no soportada: " + template);
        }
        return new Grib2Field(ni, nj, lat1, lon1, lat2, lon2, di, dj, scan, values);
    }

    // GRIB2 usa signo-magnitud
    private static int signed(int v) {
        return (v & 0x80000000) != 0 ? -(v & 0x7FFFFFFF) : v;
    }

    private static int signedShort(short v) {
        return (v & 0x8000) != 0 ? -(v & 0x7FFF) : v;
    }
}
