package vn.toiuuxiaomi;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.SSLSocket;

/** Pairs with this phone's own wireless debugging by the six digits it shows, so that no computer is needed. */
final class Pair {
    private Pair() { }

    static final int OK = 0, WRONG_CODE = 1, NOT_HERE = 2;

    /** Ports seen open by the last search; one of them is wireless debugging itself. */
    static final java.util.Set<Integer> open = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** The port is a random one too, and only the real one gets as far as looking at the digits. Silent ones are not waited for. */
    static int pair(String code, Adb.Identity id) {
        open.clear();
        long t = android.os.SystemClock.elapsedRealtime();
        java.util.concurrent.atomic.AtomicInteger left = new java.util.concurrent.atomic.AtomicInteger(1);
        java.util.concurrent.LinkedBlockingQueue<Integer> answers = new java.util.concurrent.LinkedBlockingQueue<>();
        new Thread(() -> {
            Link.scan(p -> {
                open.add(p);
                left.incrementAndGet();
                new Thread(() -> answers.add(pair(p, code, id))).start();
                return false;
            });
            answers.add(NOT_HERE);
        }).start();
        try {
            while (left.getAndDecrement() > 0) {
                Integer r = answers.poll(12, java.util.concurrent.TimeUnit.SECONDS);
                if (r == null) break;
                if (r == NOT_HERE) continue;
                android.util.Log.i("ToiUuXiaomi", "pair " + (r == OK ? "ok" : "wrong code") + " in " + (android.os.SystemClock.elapsedRealtime() - t) + " ms");
                return r;
            }
        } catch (InterruptedException ignored) { }
        return NOT_HERE;
    }
    /** Tries one loopback port. NOT_HERE when something else listens there. */
    static int pair(int port, String code, Adb.Identity id) {
        boolean met = false;
        try (Socket raw = new Socket()) {
            raw.connect(new InetSocketAddress(Adb.HOST, port), 500);
            raw.setSoTimeout(1500);
            SSLSocket s = (SSLSocket) Adb.tls(id).getSocketFactory().createSocket(raw, Adb.HOST, port, true);
            s.setEnabledProtocols(new String[]{"TLSv1.3"});
            s.startHandshake();
            raw.setSoTimeout(8000);
            byte[] pin = code.getBytes(StandardCharsets.US_ASCII), tls = android.net.ssl.SSLSockets.exportKeyingMaterial(s, "adb-label\0", null, 64);
            byte[] password = Arrays.copyOf(pin, pin.length + tls.length);
            System.arraycopy(tls, 0, password, pin.length, tls.length);

            Spake2 k = new Spake2(password);
            DataInputStream in = new DataInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            send(out, 0, k.message);
            byte[] theirs = read(in, 0);
            met = true;
            SecretKeySpec key = new SecretKeySpec(hkdf(k.finish(theirs), "adb pairing_auth aes-128-gcm key"), "AES");

            byte[] me = new byte[8192], pub = Adb.publicKey(id.pub).getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(pub, 0, me, 1, pub.length);
            send(out, 1, gcm(Cipher.ENCRYPT_MODE, key, me));
            // Only the right digits make this readable.
            gcm(Cipher.DECRYPT_MODE, key, read(in, 1));
            return OK;
        } catch (Exception e) {
            android.util.Log.i("ToiUuXiaomi", "pair " + port + " " + e);
            return met ? WRONG_CODE : NOT_HERE;
        }
    }

    private static void send(OutputStream o, int type, byte[] b) throws IOException {
        o.write(ByteBuffer.allocate(6 + b.length).put((byte) 1).put((byte) type).putInt(b.length).put(b).array());
        o.flush();
    }

    private static byte[] read(DataInputStream in, int type) throws IOException {
        int version = in.readUnsignedByte(), t = in.readUnsignedByte(), n = in.readInt();
        if (version != 1 || t != type || n <= 0 || n > 16384) throw new IOException("bad pairing packet");
        byte[] b = new byte[n];
        in.readFully(b);
        return b;
    }

    /** One message each way, so the counter in the nonce is always 0. */
    private static byte[] gcm(int mode, SecretKeySpec key, byte[] b) throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(mode, key, new GCMParameterSpec(128, new byte[12]));
        return c.doFinal(b);
    }

    private static byte[] hkdf(byte[] secret, String info) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(new byte[32], "HmacSHA256"));
        byte[] prk = m.doFinal(secret);
        m.init(new SecretKeySpec(prk, "HmacSHA256"));
        m.update(info.getBytes(StandardCharsets.US_ASCII));
        return Arrays.copyOf(m.doFinal(new byte[]{1}), 16);
    }

    /** SPAKE2 over edwards25519 as BoringSSL does it, in the role of the client. */
    static final class Spake2 {
        private static final BigInteger P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19)),
                L = BigInteger.ONE.shiftLeft(252).add(new BigInteger("27742317777372353535851937790883648493")),
                D = BigInteger.valueOf(-121665).multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P),
                ROOT = BigInteger.TWO.modPow(P.subtract(BigInteger.ONE).shiftRight(2), P);
        private static final BigInteger[] B = point("5866666666666666666666666666666666666666666666666666666666666666"),
                M = point("5ada7e4bf6ddd9adb6626d32131c6b5c51a1e347a3478f53cfcf441b88eed12e"),
                N = point("10e3df0ae37d8e7a99b5fe74b44672103dbddcbd06af680d71329a11693bc778");

        final byte[] message;
        private final BigInteger priv, w;
        private final byte[] hash;

        Spake2(byte[] password) throws Exception {
            hash = MessageDigest.getInstance("SHA-512").digest(password);
            BigInteger s = le(hash).mod(L);
            // Multiples of the order until the scalar is one of 8, like BoringSSL.
            for (int i = 0; i < 3; i++) if (s.testBit(i)) s = s.add(L.shiftLeft(i));
            w = s;
            byte[] r = new byte[64];
            new SecureRandom().nextBytes(r);
            priv = le(r).mod(L).shiftLeft(3);
            message = encode(add(mul(B, priv), mul(M, w)));
        }

        byte[] finish(byte[] theirs) throws Exception {
            if (theirs.length != 32) throw new IOException("bad key share");
            BigInteger[] mask = mul(N, w), q = add(decode(theirs), new BigInteger[]{P.subtract(mask[0]).mod(P), mask[1], mask[2], P.subtract(mask[3]).mod(P)});
            MessageDigest h = MessageDigest.getInstance("SHA-512");
            for (byte[] b : new byte[][]{"adb pair client\0".getBytes(StandardCharsets.US_ASCII), "adb pair server\0".getBytes(StandardCharsets.US_ASCII),
                    message, theirs, encode(mul(q, priv)), hash}) {
                h.update(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(b.length).array());
                h.update(b);
            }
            return h.digest();
        }

        private static BigInteger le(byte[] b) {
            byte[] r = new byte[b.length];
            for (int i = 0; i < b.length; i++) r[i] = b[b.length - 1 - i];
            return new BigInteger(1, r);
        }

        private static BigInteger[] point(String hex) {
            byte[] b = new byte[32];
            for (int i = 0; i < 32; i++) b[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
            return decode(b);
        }

        private static BigInteger[] decode(byte[] b) {
            BigInteger v = le(b), y = v.clearBit(255), yy = y.multiply(y).mod(P);
            BigInteger xx = yy.subtract(BigInteger.ONE).multiply(D.multiply(yy).add(BigInteger.ONE).modInverse(P)).mod(P);
            BigInteger x = xx.modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P);
            if (!x.multiply(x).mod(P).equals(xx)) x = x.multiply(ROOT).mod(P);
            if (!x.multiply(x).mod(P).equals(xx)) throw new IllegalArgumentException("not on the curve");
            if (x.testBit(0) != v.testBit(255)) x = P.subtract(x);
            return new BigInteger[]{x, y, BigInteger.ONE, x.multiply(y).mod(P)};
        }

        private static byte[] encode(BigInteger[] p) {
            BigInteger z = p[2].modInverse(P), x = p[0].multiply(z).mod(P), y = p[1].multiply(z).mod(P);
            if (x.testBit(0)) y = y.setBit(255);
            byte[] o = new byte[32];
            for (int i = 0; i < 32; i++) o[i] = y.shiftRight(8 * i).byteValue();
            return o;
        }

        /** Extended coordinates; also right for doubling. */
        private static BigInteger[] add(BigInteger[] p, BigInteger[] q) {
            BigInteger a = p[1].subtract(p[0]).multiply(q[1].subtract(q[0])).mod(P), b = p[1].add(p[0]).multiply(q[1].add(q[0])).mod(P);
            BigInteger c = p[3].multiply(q[3]).mod(P).multiply(D).shiftLeft(1).mod(P), d = p[2].multiply(q[2]).shiftLeft(1).mod(P);
            BigInteger e = b.subtract(a), f = d.subtract(c), g = d.add(c), h = b.add(a);
            return new BigInteger[]{e.multiply(f).mod(P), g.multiply(h).mod(P), f.multiply(g).mod(P), e.multiply(h).mod(P)};
        }

        private static BigInteger[] mul(BigInteger[] p, BigInteger k) {
            BigInteger[] r = {BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO};
            for (int i = k.bitLength() - 1; i >= 0; i--) {
                r = add(r, r);
                if (k.testBit(i)) r = add(r, p);
            }
            return r;
        }
    }
}
