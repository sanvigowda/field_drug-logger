package com.fielddruglogger.records;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The Ed25519 key that signs every entry's hash.
 *
 * Why signing on top of hashing: someone with full DATABASE access could edit
 * an entry and recompute every hash after it. They can't make valid
 * signatures without the PRIVATE key, which lives in a file on the server,
 * never in the database. Anyone can check a signature with the PUBLIC key
 * (published at GET /api/keys).
 *
 * Files in the key directory (git-ignored; Step 8 moves it to a protected
 * place on the server):
 *    signing-key.pem          private key (PKCS#8). Never shared, never committed.
 *    signing-key.pub.pem      its public key (X.509)
 *    retired/*.pub.pem        public keys of old keys, so old entries still verify
 * If neither file exists on startup, a new key pair is generated (decision).
 *
 * key_id = "ed25519-" + first 16 hex chars of SHA-256(public key). Every entry
 * stores the key_id it was signed with.
 */
@Component
public class SigningKeys {

    private static final Logger log = LoggerFactory.getLogger(SigningKeys.class);
    private static final String PRIVATE_FILE = "signing-key.pem";
    private static final String PUBLIC_FILE = "signing-key.pub.pem";

    private final PrivateKey privateKey;
    private final String activeKeyId;
    private final Map<String, PublicKey> publicKeys = new LinkedHashMap<>();

    public SigningKeys(@Value("${app.signing.key-dir}") String keyDir) throws IOException, GeneralSecurityException {
        Path dir = Path.of(keyDir).toAbsolutePath().normalize();
        Path priv = dir.resolve(PRIVATE_FILE);
        Path pub = dir.resolve(PUBLIC_FILE);

        if (!Files.exists(priv) && !Files.exists(pub)) {
            generate(dir, priv, pub);
        } else if (!Files.exists(priv) || !Files.exists(pub)) {
            throw new IllegalStateException("Signing key folder " + dir + " has only one of "
                    + PRIVATE_FILE + " / " + PUBLIC_FILE + ". Restore the missing file from backup; "
                    + "never generate a new key over an old one.");
        }

        KeyFactory kf = KeyFactory.getInstance("Ed25519");
        this.privateKey = kf.generatePrivate(new PKCS8EncodedKeySpec(readPem(priv)));
        PublicKey active = kf.generatePublic(new X509EncodedKeySpec(readPem(pub)));
        this.activeKeyId = keyId(active);
        publicKeys.put(activeKeyId, active);

        Path retired = dir.resolve("retired");
        if (Files.isDirectory(retired)) {
            try (Stream<Path> files = Files.list(retired)) {
                for (Path p : files.filter(f -> f.toString().endsWith(".pub.pem")).sorted().toList()) {
                    PublicKey k = kf.generatePublic(new X509EncodedKeySpec(readPem(p)));
                    publicKeys.putIfAbsent(keyId(k), k);
                }
            }
        }
        log.info("Signing key {} loaded from {} ({} public key(s) for verifying)", activeKeyId, dir, publicKeys.size());
    }

    public String activeKeyId() {
        return activeKeyId;
    }

    /** Signs the 32 bytes of a record hash; returns the signature in base64. */
    public String sign(String recordHashHex) {
        try {
            Signature s = Signature.getInstance("Ed25519");
            s.initSign(privateKey);
            s.update(HexFormat.of().parseHex(recordHashHex));
            return Base64.getEncoder().encodeToString(s.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Signing failed", e);
        }
    }

    /** False for a wrong signature, a malformed one, or a key_id we don't know. */
    public boolean verify(String keyId, String recordHashHex, String signatureB64) {
        PublicKey key = publicKeys.get(keyId);
        if (key == null) {
            return false;
        }
        try {
            Signature s = Signature.getInstance("Ed25519");
            s.initVerify(key);
            s.update(HexFormat.of().parseHex(recordHashHex));
            return s.verify(Base64.getDecoder().decode(signatureB64));
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            return false;
        }
    }

    /** key_id -> public key in PEM, for GET /api/keys. */
    public Map<String, String> publicKeysPem() {
        Map<String, String> out = new LinkedHashMap<>();
        publicKeys.forEach((id, k) -> out.put(id, pem("PUBLIC KEY", k.getEncoded())));
        return out;
    }

    // ------------------------------------------------------------ helpers

    private static void generate(Path dir, Path priv, Path pub) throws IOException, GeneralSecurityException {
        Files.createDirectories(dir);
        KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Files.writeString(priv, pem("PRIVATE KEY", pair.getPrivate().getEncoded()));
        Files.writeString(pub, pem("PUBLIC KEY", pair.getPublic().getEncoded()));
        try {
            // Owner-only on Linux (the production server). Windows has no POSIX permissions.
            Files.setPosixFilePermissions(priv, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException ignored) {
            // Windows (development): the folder is git-ignored instead.
        }
        log.warn("Generated a NEW signing key {} in {}. Back up this folder: without it, "
                + "new entries can't be signed with the same key.", keyId(pair.getPublic()), dir);
    }

    static String keyId(PublicKey k) {
        return "ed25519-" + Canonical.sha256Hex(k.getEncoded()).substring(0, 16);
    }

    private static String pem(String type, byte[] der) {
        String b64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + b64 + "\n-----END " + type + "-----\n";
    }

    private static byte[] readPem(Path p) throws IOException {
        String body = Files.readString(p).replaceAll("-----[A-Z ]+-----", "").replaceAll("\\s", "");
        return Base64.getDecoder().decode(body);
    }
}
