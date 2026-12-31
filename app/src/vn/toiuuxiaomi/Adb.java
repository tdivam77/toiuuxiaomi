package vn.toiuuxiaomi;

import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;

/** Minimal ADB client for this device's own adbd, reached over loopback only. */
final class Adb implements Closeable {
    static final String HOST = "127.0.0.1";
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f,
            WRTE = 0x45545257, CLSE = 0x45534c43, STLS = 0x534c5453;
    private static final int VERSION = 0x01000001, MAX = 256 * 1024;

    private Socket socket;
    private DataInputStream in;
    private OutputStream out;
    private int nextId = 1;
    private int cmd, arg0, arg1;
    private byte[] data;

    // ---------------------------------------------------------------- identity

    static final class Identity {
        final PrivateKey priv;
        final RSAPublicKey pub;
        final X509Certificate cert;

        Identity(PrivateKey p, RSAPublicKey u, X509Certificate c) { priv = p; pub = u; cert = c; }
    }

    /** The key never leaves the app's private storage. */
    static Identity identity(Context c) throws Exception { return identity(c.getNoBackupFilesDir()); }

    static synchronized Identity identity(File dir) throws Exception {
        File kf = new File(dir, "adb.key"), cf = new File(dir, "adb.crt");
        CertificateFactory x509 = CertificateFactory.getInstance("X.509");
        if (kf.isFile() && cf.isFile()) {
            KeyFactory f = KeyFactory.getInstance("RSA");
            RSAPrivateCrtKey p = (RSAPrivateCrtKey) f.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(kf.toPath())));
            RSAPublicKey u = (RSAPublicKey) f.generatePublic(new RSAPublicKeySpec(p.getModulus(), p.getPublicExponent()));
            return new Identity(p, u, (X509Certificate) x509.generateCertificate(new ByteArrayInputStream(Files.readAllBytes(cf.toPath()))));
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        KeyPair kp = g.generateKeyPair();
        byte[] der = selfSigned(kp);
        write(kf, kp.getPrivate().getEncoded());
        write(cf, der);
        return new Identity(kp.getPrivate(), (RSAPublicKey) kp.getPublic(),
                (X509Certificate) x509.generateCertificate(new ByteArrayInputStream(der)));
    }

    private static void write(File f, byte[] b) throws IOException {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); }
    }

    private static byte[] der(int tag, byte[]... parts) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (byte[] p : parts) body.write(p, 0, p.length);
        int n = body.size();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(tag);
        if (n < 128) o.write(n);
        else if (n < 256) { o.write(0x81); o.write(n); }
        else { o.write(0x82); o.write(n >> 8); o.write(n); }
        o.write(body.toByteArray(), 0, n);
        return o.toByteArray();
    }

    private static byte[] selfSigned(KeyPair kp) throws Exception {
        byte[] sha256Rsa = der(0x30, new byte[]{6, 9, 0x2a, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xf7, 0x0d, 1, 1, 0x0b}, new byte[]{5, 0});
        byte[] name = der(0x30, der(0x31, der(0x30, new byte[]{6, 3, 0x55, 4, 3}, der(0x0c, "ToiUuXiaomi".getBytes(StandardCharsets.US_ASCII)))));
        byte[] validity = der(0x30, der(0x17, "200101000000Z".getBytes(StandardCharsets.US_ASCII)),
                der(0x17, "491231235959Z".getBytes(StandardCharsets.US_ASCII)));
        byte[] tbs = der(0x30, der(0xa0, new byte[]{2, 1, 2}), new byte[]{2, 1, 1}, sha256Rsa, name, validity, name,
                kp.getPublic().getEncoded());
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(kp.getPrivate());
        s.update(tbs);
        return der(0x30, tbs, sha256Rsa, der(3, new byte[]{0}, s.sign()));
    }

    /** Android's own RSA public key layout, as stored in adb_keys. */
    static String publicKey(RSAPublicKey k) {
        BigInteger n = k.getModulus(), r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger rr = BigInteger.ONE.shiftLeft(4096).mod(n);
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(64).putInt(r32.subtract(n.mod(r32).modInverse(r32)).intValue());
        b.put(le(n)).put(le(rr)).putInt(k.getPublicExponent().intValue());
        return Base64.encodeToString(b.array(), Base64.NO_WRAP) + " toiuuxiaomi@phone";
    }

    private static byte[] le(BigInteger v) {
        byte[] be = v.toByteArray(), o = new byte[256];
        for (int i = 0; i < 256 && i < be.length; i++) o[i] = be[be.length - 1 - i];
        return o;
    }

    // -------------------------------------------------------------- connection

    /** True when something that speaks TLS-ADB answers on the port. */
    static boolean probe(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(HOST, port), 300);
            s.setSoTimeout(700);
            s.getOutputStream().write(message(CNXN, VERSION, MAX, "host::".getBytes(StandardCharsets.US_ASCII)));
            byte[] h = new byte[4];
            new DataInputStream(s.getInputStream()).readFully(h);
            return ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN).getInt() == STLS;
        } catch (IOException e) {
            return false;
        }
    }

    /** @param authTimeoutMs how long to wait for the user to accept the key on an unencrypted port; 0 allows TLS only. */
    static Adb connect(int port, Identity id, int authTimeoutMs) throws Exception {
        Adb a = new Adb();
        try {
            a.open(port, id, authTimeoutMs);
            return a;
        } catch (Exception e) {
            a.close();
            throw e;
        }
    }

    private void open(int port, Identity id, int authTimeoutMs) throws Exception {
        Socket raw = new Socket();
        socket = raw;
        raw.connect(new InetSocketAddress(HOST, port), 2000);
        raw.setTcpNoDelay(true);
        raw.setSoTimeout(8000);
        in = new DataInputStream(raw.getInputStream());
        out = raw.getOutputStream();
        send(CNXN, VERSION, MAX, "host::features=cmd\0".getBytes(StandardCharsets.US_ASCII));
        read();
        if (cmd == STLS) {
            send(STLS, 0x01000000, 0, new byte[0]);
            SSLSocket s = (SSLSocket) tls(id).getSocketFactory().createSocket(raw, HOST, port, true);
            s.setEnabledProtocols(new String[]{"TLSv1.3"});
            s.startHandshake();
            socket = s;
            in = new DataInputStream(s.getInputStream());
            out = s.getOutputStream();
            read();
        } else if (cmd == AUTH) {
            // Signing a plain challenge for an unknown listener would lend it our key, so only set-up may do it.
            if (authTimeoutMs == 0) throw new IOException("port is not encrypted");
            Signature sig = Signature.getInstance("NONEwithRSA");
            sig.initSign(id.priv);
            // The 20-byte token is signed as if it were already a SHA-1 digest.
            sig.update(new byte[]{0x30, 0x21, 0x30, 9, 6, 5, 0x2b, 0x0e, 3, 2, 0x1a, 5, 0, 4, 0x14});
            sig.update(data);
            send(AUTH, 2, 0, sig.sign());
            read();
            if (cmd == AUTH) {
                send(AUTH, 3, 0, (publicKey(id.pub) + "\0").getBytes(StandardCharsets.US_ASCII));
                raw.setSoTimeout(authTimeoutMs);
                read();
            }
        }
        if (cmd != CNXN) throw new IOException("adbd refused the connection");
        socket.setSoTimeout(0);
    }

    static SSLContext tls(final Identity id) throws Exception {
        KeyManager km = new X509ExtendedKeyManager() {
            @Override public String chooseClientAlias(String[] t, Principal[] i, Socket s) { return "k"; }
            @Override public String chooseEngineClientAlias(String[] t, Principal[] i, SSLEngine e) { return "k"; }
            @Override public X509Certificate[] getCertificateChain(String a) { return new X509Certificate[]{id.cert}; }
            @Override public PrivateKey getPrivateKey(String a) { return id.priv; }
            @Override public String[] getClientAliases(String t, Principal[] i) { return new String[]{"k"}; }
            @Override public String[] getServerAliases(String t, Principal[] i) { return null; }
            @Override public String chooseServerAlias(String t, Principal[] i, Socket s) { return null; }
        };
        // adbd uses a throwaway certificate. Only loopback is ever contacted, and probe() picks the port.
        TrustManager tm = new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] c, String t) { }
            @Override public void checkServerTrusted(X509Certificate[] c, String t) { }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext c = SSLContext.getInstance("TLSv1.3");
        c.init(new KeyManager[]{km}, new TrustManager[]{tm}, null);
        return c;
    }

    // ---------------------------------------------------------------- protocol

    private static byte[] message(int cmd, int a0, int a1, byte[] d) {
        int sum = 0;
        for (byte x : d) sum += x & 0xff;
        return ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(cmd).putInt(a0).putInt(a1).putInt(d.length).putInt(sum).putInt(~cmd).put(d).array();
    }

    private void send(int c, int a0, int a1, byte[] d) throws IOException {
        out.write(message(c, a0, a1, d));
        out.flush();
    }

    private void read() throws IOException {
        byte[] h = new byte[24];
        in.readFully(h);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        cmd = b.getInt(); arg0 = b.getInt(); arg1 = b.getInt();
        int n = b.getInt();
        if (n < 0 || n > 1024 * 1024) throw new IOException("bad ADB packet");
        data = new byte[n];
        in.readFully(data);
    }

    /** Runs one command and returns its combined output. */
    String shell(String command, int timeoutMs) throws IOException {
        int id = nextId++;
        socket.setSoTimeout(timeoutMs);
        send(OPEN, id, 0, ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        while (true) {
            read();
            if (arg1 != id) continue;
            if (cmd == WRTE) { o.write(data, 0, data.length); send(OKAY, id, arg0, new byte[0]); }
            else if (cmd == CLSE) { send(CLSE, id, arg0, new byte[0]); break; }
        }
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    @Override public void close() {
        try { if (socket != null) socket.close(); } catch (IOException ignored) { }
    }
}
