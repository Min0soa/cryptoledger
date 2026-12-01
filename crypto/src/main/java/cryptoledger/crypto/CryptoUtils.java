package cryptoledger.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.HexFormat;

/**
 * Module 1 — Primitives cryptographiques de CryptoLedger.
 *
 * <p>Regroupe le hachage SHA-256, le schéma d'engagement, les signatures ECDSA
 * et la construction des adresses. Seule l'API standard de Java (JCA) est
 * utilisée : la courbe P-256 (secp256r1) est fournie par Java 21, Bouncy Castle
 * n'est donc pas nécessaire.</p>
 *
 * <p>Références : Chap. 2 du cours (Bitcoin et cryptographie) et
 * https://docs.oracle.com/en/java/javase/21/security/</p>
 */
public final class CryptoUtils {

    /** Taille d'un condensé SHA-256 en octets (256 bits). */
    public static final int SHA256_BYTES = 32;

    private static final String CURVE = "secp256r1";            // courbe P-256
    private static final String SIGNATURE_ALGO = "SHA256withECDSA";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();

    private CryptoUtils() {
        // Classe utilitaire : pas d'instance.
    }

    // ------------------------------------------------------------------
    // 1.1 Fonctions de hachage
    // ------------------------------------------------------------------

    /** SHA-256 d'un tableau d'octets (enveloppe de java.security.MessageDigest). */
    public static byte[] sha256(byte[] data) {
        try {
            // Un MessageDigest n'est pas thread-safe : on en crée un par appel.
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 indisponible dans la JVM.", e);
        }
    }

    /** SHA-256 d'une chaîne (UTF-8), en hexadécimal lisible (64 caractères). */
    public static String sha256Hex(String input) {
        return toHex(sha256(input.getBytes(StandardCharsets.UTF_8)));
    }

    /** Double SHA-256, comme pour l'en-tête des blocs Bitcoin : SHA-256(SHA-256(data)). */
    public static byte[] doubleSha256(byte[] data) {
        return sha256(sha256(data));
    }

    /** Convertit des octets en hexadécimal minuscule. */
    public static String toHex(byte[] bytes) {
        return HEX.formatHex(bytes);
    }

    /** Convertit une chaîne hexadécimale en octets. */
    public static byte[] fromHex(String hex) {
        return HEX.parseHex(hex);
    }

    // ------------------------------------------------------------------
    // 1.2 Engagement cryptographique
    // ------------------------------------------------------------------

    /** Nonce aléatoire de 256 bits, en hexadécimal (64 caractères). */
    public static String randomNonce() {
        byte[] nonce = new byte[SHA256_BYTES];
        RANDOM.nextBytes(nonce);
        return toHex(nonce);
    }

    /**
     * Engagement : commit = SHA-256(nonce || msg).
     *
     * <p>Le nonce aléatoire assure la dissimulation (on ne peut pas deviner msg
     * à partir de commit) ; la résistance aux collisions assure la liaison
     * (on ne peut pas révéler un autre message plus tard).</p>
     */
    public static String commit(String msg, String nonce) {
        return sha256Hex(nonce + msg);
    }

    /** Vérifie qu'un engagement correspond bien au message et au nonce révélés. */
    public static boolean verify(String commit, String msg, String nonce) {
        return commit(msg, nonce).equals(commit);
    }

    // ------------------------------------------------------------------
    // 1.3 Paires de clés et signatures numériques (ECDSA)
    // ------------------------------------------------------------------

    /** Génère une paire de clés ECDSA (sk, pk) sur la courbe P-256. */
    public static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generateur = KeyPairGenerator.getInstance("EC");
            generateur.initialize(new ECGenParameterSpec(CURVE), RANDOM);
            return generateur.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Impossible de générer une paire de clés EC.", e);
        }
    }

    /** Signe des données avec la clé privée (ECDSA, condensé SHA-256). */
    public static byte[] sign(byte[] data, PrivateKey sk) {
        try {
            Signature signature = Signature.getInstance(SIGNATURE_ALGO);
            signature.initSign(sk);
            signature.update(data);
            return signature.sign();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Échec de la signature ECDSA.", e);
        }
    }

    /** Vérifie une signature ECDSA ; retourne false si elle est invalide ou mal formée. */
    public static boolean verify(byte[] data, byte[] sig, PublicKey pk) {
        if (data == null || sig == null || pk == null) {
            return false;
        }
        try {
            Signature signature = Signature.getInstance(SIGNATURE_ALGO);
            signature.initVerify(pk);
            signature.update(data);
            return signature.verify(sig);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            // Une signature mal formée est simplement refusée.
            return false;
        }
    }

    /** Reconstruit une clé publique à partir de son encodage X.509 (pk.getEncoded()). */
    public static PublicKey publicKeyFromBytes(byte[] encoded) {
        try {
            return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(encoded));
        } catch (GeneralSecurityException e) {
            throw new IllegalArgumentException("Clé publique invalide.", e);
        }
    }

    // ------------------------------------------------------------------
    // Adresses
    // ------------------------------------------------------------------

    /**
     * Condensé de la clé publique utilisé dans les adresses et par OP_HASH160.
     *
     * <p>Simplification de l'énoncé : Bitcoin utilise RIPEMD-160(SHA-256(pk)) ;
     * ici, comme demandé, on utilise SHA-256(pk). Le script P2PKH utilise la
     * même fonction, ce qui garde l'adresse et le script cohérents.</p>
     */
    public static byte[] publicKeyHash(byte[] publicKeyBytes) {
        return sha256(publicKeyBytes);
    }

    /** Adresse = Base58(SHA-256(pk)). */
    public static String publicKeyToAddress(PublicKey pk) {
        return publicKeyToAddress(pk.getEncoded());
    }

    /** Adresse à partir de l'encodage d'une clé publique. */
    public static String publicKeyToAddress(byte[] publicKeyBytes) {
        return Base58.encode(publicKeyHash(publicKeyBytes));
    }

    /** Retrouve le condensé de clé publique contenu dans une adresse. */
    public static byte[] addressToPublicKeyHash(String address) {
        byte[] hash = Base58.decode(address);
        if (hash.length != SHA256_BYTES) {
            throw new IllegalArgumentException("Adresse invalide : " + address);
        }
        return hash;
    }
}
